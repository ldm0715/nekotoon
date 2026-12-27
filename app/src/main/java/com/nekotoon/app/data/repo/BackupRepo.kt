package com.nekotoon.app.data.repo

import com.nekotoon.app.data.backup.BackupDay
import com.nekotoon.app.data.backup.BackupFile
import com.nekotoon.app.data.backup.BackupPart
import com.nekotoon.app.data.backup.combineBackup
import com.nekotoon.app.data.backup.only
import com.nekotoon.app.data.db.BackupSnapshot
import com.nekotoon.app.data.net.BaseUrl
import com.nekotoon.app.data.net.RemoteFolder
import com.nekotoon.app.data.net.WebdavClient
import com.nekotoon.app.data.net.WebdavConfig
import com.nekotoon.app.data.net.WebdavException
import com.nekotoon.app.data.net.joinBase
import com.nekotoon.app.data.net.normalizeBase
import com.nekotoon.app.data.prefs.BackupStamp
import com.nekotoon.app.data.prefs.ShelfMode
import com.nekotoon.app.data.prefs.WebdavSettings
import com.nekotoon.app.data.prefs.WebdavStore
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

fun ShelfMode.backupParts(): Set<BackupPart> =
    if (this == ShelfMode.OFFICIAL) setOf(BackupPart.TAGS) else BackupPart.entries.toSet()

class RestoreFiles(
    val files: Map<BackupPart, BackupFile>,
    val legacy: Set<BackupPart>,
    val errors: Map<BackupPart, String>,
) {
    // 旧版会省略空数组。只含分组时无法确认条目是否备份过，允许合并但不清空本机。
    fun requiresMerge(parts: Set<BackupPart>): Boolean = parts.any { part ->
        part in legacy && when (part) {
            BackupPart.FAVORITES -> files.getValue(part).favorites.isEmpty()
            BackupPart.TAGS -> files.getValue(part).tags.isEmpty()
        }
    }
}

class RestorePreview(
    val day: BackupDay,
    val remote: RestoreFiles,
    val counts: ImportCounts,
    val legacyOnly: Boolean,
    internal val local: BackupSnapshot,
) {
    val impacts: Map<BackupPart, RestoreImpact> = buildBackupFile(local, 0, "").let { snapshot ->
        remote.files.mapValues { (part, file) -> restoreImpact(part, snapshot, file) }
    }

    fun needsConfirmation(parts: Set<BackupPart>, mode: RestoreMode): Boolean =
        mode == RestoreMode.FULL && parts.any { impacts.getValue(it).hasRemovals }
}

/** 一个操作固定使用同一日期、目标和本地快照，确认期间不重新选择文件。 */
class BackupPreview(
    val date: LocalDate,
    internal val hasFolder: Boolean,
    internal val target: WebdavSettings,
    val local: Map<BackupPart, BackupFile>,
    val cloud: Map<BackupPart, BackupFile>,
    val errors: Map<BackupPart, String>,
) {
    val diff = if (cloud.isEmpty()) BackupDiff() else diffBackup(
        combineBackup(local.filterKeys { it in cloud }),
        combineBackup(cloud),
    )
}

/** 手动备份与恢复共用操作锁。旧版根目录文件始终只读。 */
class BackupRepo(
    private val library: LibraryRepo,
    private val store: WebdavStore,
    private val shelfMode: Flow<ShelfMode>,
    private val json: Json,
    private val appVersion: String,
    private val okhttp: OkHttpClient,
    private val now: () -> Long = System::currentTimeMillis,
) {

    enum class Running(val label: String) {
        BACKUP("备份"),
        RESTORE("恢复"),
    }

    /** `tryLock` 而不是 `lock` —— 见 [gated]。 */
    private val gate = Mutex()

    private val _running = MutableStateFlow<Running?>(null)

    /**
     * 正在进行的是哪一件事。`null` = 空闲。
     *
     * ⚠️ **只放内存，不写 DataStore。** 落盘的话进程被杀就会永久卡在「进行中」，
     * 用户面对一个再也点不动的按钮。进程没了它就自然回到 `null`，
     * 而 DataStore 里的 [BackupStamp] 保留着上一次的**真实结果**，不会跟着撒谎。
     */
    val running: StateFlow<Running?> = _running

    // ---------------- 配置校验 ----------------

    /**
     * 「测试连接」：目录在不在、认证过不过、是不是 WebDAV。不落任何状态。
     *
     * ⚠️ 测的是 `入口地址 + 文件夹` 拼出来的**那个地址**，不是光入口地址 ——
     * 只测入口的话，用户选了个不存在的文件夹，「测试连接」照样说「连接正常」。
     */
    suspend fun probe(
        url: String,
        folder: String,
        user: String,
        password: String,
    ): Result<Unit> = catching {
        WebdavClient(
            client = okhttp,
            config = WebdavConfig(
                base = requireBase(joinBase(url, folder).orEmpty()),
                user = user,
                password = password,
            ),
        ).probe()
    }


    suspend fun backupPreview(): Result<BackupPreview> = catching {
        val parts = shelfMode.first().backupParts()
        val target = store.settings.first()
        if (!target.enabled) throw WebdavException("请先启用 WebDAV 备份")
        val root = client(target)
        val remote = BackupRemote(root, json)
        val time = now()
        val date = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).toLocalDate()
        val snapshot = buildBackupFile(library.backupSnapshot(parts), time, appVersion)
        val local = parts.associateWith { snapshot.only(it) }
        val cloud = linkedMapOf<BackupPart, BackupFile>()
        val errors = linkedMapOf<BackupPart, String>()
        val folder = catching { root.dateExists(date) }
        for (part in parts) {
            catching { if (folder.getOrThrow()) remote.existing(date, part) else null }.fold(
                onSuccess = { if (it != null) cloud[part] = it },
                onFailure = { errors[part] = it.description() },
            )
        }
        BackupPreview(date, folder.getOrDefault(false), target, local, cloud, errors)
    }

    suspend fun backup(preview: BackupPreview): Result<Map<BackupPart, BackupStamp>> = gated(Running.BACKUP) {
        if (preview.local.keys != shelfMode.first().backupParts()) {
            throw WebdavException("书架模式已变化，请重新备份")
        }
        if (store.settings.first() != preview.target) {
            throw WebdavException("WebDAV 配置已变化，请重新备份")
        }
        val root = client(preview.target)
        val remote = BackupRemote(root, json)
        val folder = catching {
            if (!preview.hasFolder && preview.errors.size < preview.local.size) root.ensureDate(preview.date)
        }
        preview.local.mapValues { (part, file) ->
            val stamp = catching {
                preview.errors[part]?.let { throw WebdavException(it) }
                folder.getOrThrow()
                remote.publish(preview.date, part, file, preview.cloud[part])
                BackupStamp(
                    okAt = now(),
                    favorites = file.favorites.size,
                    groups = file.groups.size,
                    tags = file.tags.size,
                    tagGroups = file.tagGroups.size,
                )
            }.getOrElse { BackupStamp(error = it.description(), errorAt = now()) }
            catching { store.setLast(preview.target, part, stamp) }
            stamp
        }
    }

    suspend fun list(): Result<List<BackupDay>> = catching { client().listDays() }

    suspend fun listParts(date: LocalDate): Result<Set<BackupPart>> = catching {
        client().forDate(date).listParts().intersect(shelfMode.first().backupParts())
    }

    /**
     * 「选择文件夹」那个浏览页用：列 [url] 下的子文件夹。
     *
     * 只读、很快，所以**不进并发闸** —— 它是用户在一个页面里点进点出，卡住它没有意义。
     *
     * [url] 由浏览页自己带（从入口地址一层层往下走），不是从设置里取的：
     * 用户在下钻的过程中选中的那个还没保存。
     */
    suspend fun listFolders(url: String): Result<List<RemoteFolder>> =
        catching { client().listFolders(url) }

    /**
     * 在 [parentUrl] 下新建一个文件夹，返回它的地址。
     *
     * ⚠️ 返回地址而不是 `Unit`：建完要**直接下钻进去**，靠「重新列举一遍再找它」的话，
     * 有的服务端刚建完还没进 listing（最终一致），用户会看到「建好了但找不着」。
     * 我们手上已经有算出来的地址，不必再去问。
     */
    suspend fun createFolder(parentUrl: String, name: String): Result<String> =
        catching { client().mkcol(parentUrl, name) }


    suspend fun preview(day: BackupDay, legacyOnly: Boolean): Result<RestorePreview> = catching {
        val parts = shelfMode.first().backupParts()
        val remote = BackupRemote(client(), json).readDay(day, parts, legacyOnly)
        val local = library.backupSnapshot(remote.files.keys)
        val counts = if (remote.files.isEmpty()) ImportCounts() else {
            planMerge(local, combineBackup(remote.files), now()).counts
        }
        RestorePreview(day, remote, counts, legacyOnly, local)
    }

    suspend fun restore(
        preview: RestorePreview,
        parts: Set<BackupPart>,
        mode: RestoreMode,
        removalsConfirmed: Boolean,
    ): Result<ImportCounts> = gated(Running.RESTORE) {
        require(parts.isNotEmpty() && preview.remote.files.keys.containsAll(parts))
        check(shelfMode.first().backupParts().containsAll(parts)) { "书架模式已变化，请重新选择备份内容" }
        check(mode == RestoreMode.MERGE || !preview.remote.requiresMerge(parts)) {
            "旧版备份缺少所选条目，请选择合并恢复"
        }
        check(removalsConfirmed || !preview.needsConfirmation(parts, mode)) {
            "完整恢复会移除本机数据，请先确认"
        }
        library.restoreBackup(preview, parts, mode)
    }

    private suspend fun client(): WebdavClient = client(store.settings.first())

    private fun client(settings: WebdavSettings): WebdavClient {
        return WebdavClient(
            client = okhttp,
            config = WebdavConfig(
                // 入口地址 + 用户在浏览页里点出来的相对文件夹
                base = requireBase(joinBase(settings.url, settings.folder).orEmpty()),
                user = settings.user,
                password = settings.password,
            ),
        )
    }

    private fun requireBase(raw: String): String = when (val base = normalizeBase(raw)) {
        is BaseUrl.Https -> base.value
        is BaseUrl.InsecureHttp -> base.value
        is BaseUrl.Invalid -> throw WebdavException(base.reason)
    }

    /**
     * 备份和恢复**共用同一把锁** —— 两者动的是服务器上同一批文件，不能并发。
     *
     * ⚠️ `tryLock` 而不是 `lock`：已经在跑就**立刻**返回「正忙」，不排队。
     * 排队只会让用户在不知情的情况下把同一件事做三遍。
     */
    private suspend fun <T> gated(what: Running, block: suspend () -> T): Result<T> {
        if (!gate.tryLock()) {
            return Result.failure(WebdavException("正在${what.label}，等这一次跑完再试"))
        }
        _running.value = what
        return try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            _running.value = null
            gate.unlock()
        }
    }
}

internal fun Throwable.description(): String = message?.takeIf { it.isNotBlank() } ?: javaClass.simpleName

internal inline fun <T> catching(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }
