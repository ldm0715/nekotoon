package com.nekotoon.app.data.repo

import com.nekotoon.app.data.backup.BackupFile
import com.nekotoon.app.data.backup.BackupParse
import com.nekotoon.app.data.backup.backupFileName
import com.nekotoon.app.data.backup.decodeBackup
import com.nekotoon.app.data.backup.encodeBackup
import com.nekotoon.app.data.net.BaseUrl
import com.nekotoon.app.data.net.Fetched
import com.nekotoon.app.data.net.RemoteBackup
import com.nekotoon.app.data.net.RemoteFolder
import com.nekotoon.app.data.net.WebdavClient
import com.nekotoon.app.data.net.WebdavConfig
import com.nekotoon.app.data.net.WebdavException
import com.nekotoon.app.data.net.isMoveUnsupported
import com.nekotoon.app.data.net.joinBase
import com.nekotoon.app.data.net.normalizeBase
import com.nekotoon.app.data.net.writeNotVerifiedMessage
import com.nekotoon.app.data.prefs.BackupStamp
import com.nekotoon.app.data.prefs.WebdavStore
import java.security.MessageDigest
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

/**
 * 一份备份拉下来、**解出来、算好影响**之后的结果 —— 恢复确认框要看的就是它。
 *
 * [file] 一起带上是**有意的**：用户在确认框里看到的数字来自这份真实内容，
 * 按下确认之后写进去的也是**同一份**，不会出现「弹框说 128 本、实际写了别的」。
 */
class RestorePreview(
    val name: String,
    val sizeBytes: Long,
    val file: BackupFile,
    /** 本机现在的内容（与 [file] 同一套导出规则），确认框里的两侧对比用它。 */
    val local: BackupFile,
    val counts: ImportCounts,
    /** 两个方向的差值：`cloudOnly*` = 会新增到本机，`localOnly*` = 本机独有（恢复保留）。 */
    val diff: BackupDiff,
)

/**
 * 备份**之前**的一次检查：今天那份在不在服务器上、本地这次要写上去的是什么。
 *
 * [local] 一起带上是**有意的**：确认框里那两行数字来自这次真实算出来的内容，
 * 而不是另算一遍 —— 但真正落盘时 [BackupRepo.backup] **会重新取一次快照**（理由见
 * [BackupRepo.restore] 的同名说明）。
 */
class BackupPreview(
    val name: String,
    /** 本次要写上去的内容（按点下去这一刻的本地状态算）。 */
    val local: BackupFile,
    /** 服务器上今天那份。`null` = 今天还没备份过，这次是**新增**，不会覆盖任何东西。 */
    val cloud: BackupFile?,
    /** [cloud] 有而 [local] 没有的部分。 */
    val diff: BackupDiff,
)

/**
 * 收藏备份的编排层。
 *
 * ## 只有手动
 *
 * 没有自动备份、没有双向同步，也没有定时任务。理由见 `docs/changes/webdav-backup.md`：
 * 自动备份要额外处理「后台跑失败没人看见」「在移动数据上偷偷上传」「和下载抢带宽」
 * 三件事，而它换来的只是「用户忘了按按钮」。状态行会提醒他。
 *
 * ## 不做任何删除
 *
 * 整条链路上对用户服务器目录**只有一次删除语义**：`MOVE` 的 `Overwrite: T` 覆盖
 * 当天那份（名字必然是我们按日期生成的）。旧备份一份都不清理 —— 用户选了「只写不删」。
 * 临时文件也不主动清理（同一个日期只有一个临时名，下次备份会覆盖它）。
 */
class BackupRepo(
    private val library: LibraryRepo,
    private val store: WebdavStore,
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

    // ---------------- 备份 ----------------

    /**
     * 备份前的检查：读今天那份（如有）、解出来、和本地现状比一比。
     *
     * **一个字节都不写。** 界面据此决定要不要弹覆盖确认框 —— 今天那份不存在时
     * 弹它是白拦一道（新增一份不丢任何东西）。
     *
     * ⚠️ 这里**不进并发闸**：它什么都没写，卡住它没有意义。真正的写入在 [backup] 里，
     * 那把锁在那边把着。
     */
    suspend fun backupPreview(): Result<BackupPreview> = catching {
        val snapshot = library.backupSnapshot()
        val local = buildBackupFile(snapshot, exportedAt = now(), appVersion = appVersion)
        val name = backupFileName(LocalDate.now())
        val cloud = fetchExisting(client(), name)?.file
        BackupPreview(
            name = name,
            local = local,
            cloud = cloud,
            diff = cloud?.let { diffBackup(local, it) } ?: BackupDiff(),
        )
    }

    /**
     * 把当前的收藏 / 分组 / 元数据推到服务器上今天那个文件。
     *
     * ## 流程（每一步都有理由，别省）
     *
     * ```
     * 1. 服务器上已有今天那份？
     *      没有   → old = null
     *      有     → 读回来留底；**解不出本应用的结构就拒绝，一个字节都不写**
     * 2. PUT 到 2026-09-20.json.tmp
     * 3. GET tmp 校验  ← 不过就停在这里，正式名那份还没被动过
     * 4. MOVE tmp → 正式名（Overwrite: T）
     *      405/501 → 这台服务器不支持 MOVE，走 [publishByOverwrite] 回滚路径
     * 5. GET 正式名 再校验一次  ← **这一步不是冗余，见下**
     * ```
     *
     * ⚠️ 第 5 步是整套流程的支点。只信 MOVE 的返回码，遇到「返回 201 但没真搬」的服务器
     * 就会报成功、而服务器上还是**旧那份** —— 这正是 SAF 那次 `renameDocument`
     * 返回一个看着完全正常的 docId、却把文件改名成 `page_00000 (1).img` 的同一类坏法。
     *
     * 代价是正常路径 5 次请求。这是一天一次的手动动作，多一两秒换「服务器上要么是旧的好的、
     * 要么是新的好的，不存在中间态」，值。
     *
     * ⚠️ **覆盖今天那份之前，界面要先弹确认框**（[backupPreview] 给出两边的数字）。
     * 这一层不自己拦：它只负责写，拦在那一步会把「今天还没有那份」也一起拦掉。
     */
    suspend fun backup(): Result<Unit> = gated(Running.BACKUP) {
        val client = client()
        val snapshot = library.backupSnapshot()
        val file = buildBackupFile(snapshot, exportedAt = now(), appVersion = appVersion)
        val payload = encodeBackup(file, json).toByteArray(Charsets.UTF_8)
        val digest = sha256(payload)

        val name = backupFileName(LocalDate.now())
        val temporary = "$name.tmp"

        val previous = fetchExisting(client, name)?.bytes

        client.put(temporary, payload)
        verify(client.get(temporary), digest, file)

        val moved = runCatching { client.move(temporary, name) }
        val moveError = moved.exceptionOrNull()
        if (moveError != null && isMoveUnsupported((moveError as? WebdavException)?.status)) {
            publishByOverwrite(client, name, payload, digest, file, previous)
        } else {
            moveError?.let { throw it }
            verify(client.get(name), digest, file)
        }

        markSuccess(file)
    }

    /**
     * 服务器不支持 `MOVE` 时的回落：直接覆盖正式名，**失败就把原来那份写回去**。
     *
     * 这条路径残留一个窗口：PUT 返 2xx 但内容坏、**而且**回滚也失败。那一条显式报出来，
     * 不藏 —— 用户唯一该做的事就是立刻重新备份一次。
     */
    private suspend fun publishByOverwrite(
        client: WebdavClient,
        name: String,
        payload: ByteArray,
        digest: ByteArray,
        file: BackupFile,
        previous: ByteArray?,
    ) {
        client.put(name, payload)
        val problem = runCatching { verify(client.get(name), digest, file) }.exceptionOrNull()
        if (problem == null) return

        if (previous == null) throw problem

        val rolledBack = runCatching {
            client.put(name, previous)
            val fetched = client.get(name)
            val decoded = decodeBackup(fetched.text(), json)
            if (!fetched.bytes.contentEquals(previous) || decoded !is BackupParse.Ok) {
                throw WebdavException("回滚之后读回来的内容对不上")
            }
        }.isSuccess

        throw WebdavException(
            if (rolledBack) {
                "写入没有被服务器保存，已把服务器上原来那份恢复回去"
            } else {
                "写入没有被服务器保存，而且没能把原来那份恢复回去 —— " +
                    "服务器上现在那一份是坏的，请立刻重新备份一次"
            },
        )
    }

    /**
     * 回读校验的三道门，全过才算写入成功。
     *
     * ⚠️ 比的是 **SHA-256 而不是字节数**。OkHttp 默认发 `Accept-Encoding: gzip` 并对
     * gzip / deflate 透明解压，所以拿到的本来就是原文；但服务器用了别的编码、
     * 或者中间有反向代理动手脚时，长度对不上的原因会很难查 —— 哈希一次就对不上，
     * 而且 [writeNotVerifiedMessage] 会把 `Content-Encoding` 一并说出来。
     */
    private fun verify(fetched: Fetched, digest: ByteArray, expected: BackupFile) {
        if (!sha256(fetched.bytes).contentEquals(digest)) {
            throw WebdavException(writeNotVerifiedMessage(fetched.contentEncoding))
        }
        val decoded = decodeBackup(fetched.text(), json)
        val parsed = when (decoded) {
            is BackupParse.Ok -> decoded.file
            is BackupParse.Bad -> throw WebdavException(decoded.reason)
        }
        if (parsed.favorites.size != expected.favorites.size ||
            parsed.groups.size != expected.groups.size ||
            parsed.tags.size != expected.tags.size ||
            parsed.tagGroups.size != expected.tagGroups.size
        ) {
            throw WebdavException(writeNotVerifiedMessage(fetched.contentEncoding))
        }
    }

    private suspend fun markSuccess(file: BackupFile) {
        val previous = store.last.first() ?: BackupStamp()
        runCatching {
            store.setLast(
                previous.copy(
                    okAt = now(),
                    favorites = file.favorites.size,
                    groups = file.groups.size,
                    tags = file.tags.size,
                    // 这次成功了，上一次那条失败提示就该消失 —— 留着它界面会一直红着
                    error = null,
                    errorAt = 0,
                ),
            )
        }
    }

    private suspend fun markFailure(message: String) {
        val previous = store.last.first() ?: BackupStamp()
        runCatching { store.setLast(previous.copy(error = message, errorAt = now())) }
    }

    // ---------------- 恢复 ----------------

    /** 服务器上有哪些备份。**倒序**（最新的在最上面）。 */
    suspend fun list(): Result<List<RemoteBackup>> = catching {
        client().list().sortedByDescending { it.name }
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

    /**
     * 把某一份拉下来、解出来、算好它会造成什么影响。
     *
     * ⚠️ 界面**必须**先走这一步、**才**弹确认框。这样确认框里那几行数字来自
     * **这份文件的真实内容**，而不是靠文件名猜。文件坏了也在这一步就停下，
     * 本地收藏一个字节都没动。
     */
    suspend fun preview(name: String): Result<RestorePreview> = catching {
        val fetched = client().get(name)
        val file = decodeOrThrow(fetched.text())
        val snapshot = library.backupSnapshot()
        // 本机现在的内容按导出那套规则造一份，用来算两侧对比（恢复只增不删，见 `planMerge`）
        val local = buildBackupFile(snapshot, exportedAt = now(), appVersion = appVersion)
        RestorePreview(
            name = name,
            sizeBytes = fetched.bytes.size.toLong(),
            file = file,
            local = local,
            counts = planMerge(snapshot, file, now()).counts,
            diff = diffBackup(local, file),
        )
    }

    /**
     * 把 [preview] 里那份写进本地。**只增不删**，所以重复点是幂等的。
     *
     * ⚠️ **用的是 [preview] 里那份 [BackupFile]，不再去服务器拉一次** —— 用户在确认框里
     * 看到的和写进去的必须是同一份。但**本地快照要重新取、计划要重新算**：
     * 从他点中这份到按下确认之间，本地可能已经变了，重算才能让计数说实话。
     */
    suspend fun restore(preview: RestorePreview): Result<ImportCounts> =
        gated(Running.RESTORE) {
            val plan = planMerge(library.backupSnapshot(), preview.file, now())
            library.mergeBackup(plan)
        }

    // ---------------- 内部 ----------------

    /**
     * 服务器上今天那份：**原始字节 + 解出来的内容**。`null` = 还没有。
     *
     * 字节要留着 —— [publishByOverwrite] 的失败回滚靠它把原来那份写回去。
     *
     * ⚠️ 只把 **404** 当成「今天还没有旧的那份」。别的错都得冒出去 ——
     * 尤其不能把 401 / 403 当成「不存在」，那样用户会在密码错的情况下
     * 一路走到底、最后得到一句莫名其妙的失败。
     *
     * ⚠️ **解不出本应用的结构就拒绝**（[WebdavException] 的 `status` 不是 404，
     * 所以上面那个 catch 不会把它吞掉）。那是别人放在同名文件里的东西，
     * 一个字节都不该覆盖上去。
     */
    private suspend fun fetchExisting(client: WebdavClient, name: String): ExistingBackup? {
        val fetched = try {
            client.get(name)
        } catch (e: WebdavException) {
            if (e.status == 404) return null else throw e
        }
        val file = when (val parsed = decodeBackup(fetched.text(), json)) {
            is BackupParse.Ok -> parsed.file
            is BackupParse.Bad -> throw WebdavException(
                "服务器上 $name 已经存在，但不是本应用的备份，没有覆盖它",
            )
        }
        return ExistingBackup(bytes = fetched.bytes, file = file)
    }

    private fun decodeOrThrow(text: String): BackupFile =
        when (val parsed = decodeBackup(text, json)) {
            is BackupParse.Ok -> parsed.file
            is BackupParse.Bad -> throw WebdavException(parsed.reason)
        }

    private suspend fun client(): WebdavClient {
        val settings = store.settings.first()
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
            // 只有备份要把失败落到状态里 —— 恢复是用户在场按的，结果当场弹框给他了。
            // ⚠️ 空串也算没有 message：横幅上「上次备份失败：」后面不能一片空白。
            val message = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
            if (what == Running.BACKUP) markFailure(message)
            Result.failure(e)
        } finally {
            _running.value = null
            gate.unlock()
        }
    }
}

private fun Fetched.text(): String = bytes.toString(Charsets.UTF_8)

/** 服务器上今天那份。见 [BackupRepo.fetchExisting]（它需要字节，不只是解出来的内容）。 */
private class ExistingBackup(val bytes: ByteArray, val file: BackupFile)

private fun sha256(bytes: ByteArray): ByteArray =
    MessageDigest.getInstance("SHA-256").digest(bytes)

/**
 * 同 `runCatching`，但**让协程取消穿过去**。
 *
 * ⚠️ 取消不是失败。列目录 / 拉备份跑在页面的 `rememberCoroutineScope()` 上，用户中途
 * 退出就会取消 —— 当成失败的话，人已经离开了才弹一个失败提示，而取消异常通常没有
 * message，于是那句提示后面是空的。同 [BackupRepo.gated]。
 */
private inline fun <T> catching(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Result.failure(e)
    }
