package com.wnacgreader.app.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.wnacgreader.app.data.download.DownloadMigrationWorker
import com.wnacgreader.app.data.download.DownloadScheduler
import com.wnacgreader.app.data.net.DohDns
import com.wnacgreader.app.data.net.RemoteBackup
import com.wnacgreader.app.data.net.RemoteFolder
import com.wnacgreader.app.data.net.normalizeDohEndpoint
import com.wnacgreader.app.data.net.LinesUiState
import com.wnacgreader.app.data.prefs.AppLockState
import com.wnacgreader.app.data.prefs.BackupStamp
import com.wnacgreader.app.data.prefs.DEFAULT_CACHE_LIMIT_MB
import com.wnacgreader.app.data.prefs.LockMethod
import com.wnacgreader.app.data.prefs.SettingsStore
import com.wnacgreader.app.data.prefs.ThemeMode
import com.wnacgreader.app.data.prefs.WebdavSettings
import com.wnacgreader.app.data.prefs.WorkMode
import com.wnacgreader.app.data.prefs.createCredential
import com.wnacgreader.app.data.repo.BackupRepo
import com.wnacgreader.app.data.repo.RestorePreview
import com.wnacgreader.app.di.AppContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SettingsViewModel(private val container: AppContainer) : ViewModel() {

    val lines: StateFlow<LinesUiState> = container.lineManager.state

    /** 配色模式，默认跟随系统。 */
    val themeMode: StateFlow<ThemeMode> = container.settings.themeMode
        .stateIn(viewModelScope, SharingStarted.Eagerly, ThemeMode.SYSTEM)

    /** 工作场合模式。默认 MOSAIC（安全那一侧）。 */
    val workMode: StateFlow<WorkMode> = container.settings.workMode
        .stateIn(viewModelScope, SharingStarted.Eagerly, WorkMode.MOSAIC)

    /** 在「最近任务」里隐藏内容。默认 `true`（安全那一侧），仅 Android 13+ 生效。 */
    val hideRecents: StateFlow<Boolean> = container.settings.hideRecents
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    /**
     * 启动时检查代理。
     *
     * ⚠️ 初值 `false` —— 和 [hideRecents] / [workMode] 的「安全侧」规矩**相反**。
     * 这个功能是用户显式打开的 opt-in（理由见 `SettingsStore.proxyGuard` 的注释），
     * 设置页当然要如实显示「已关闭」，不能先假装打开。
     */
    val proxyGuard: StateFlow<Boolean> = container.settings.proxyGuard
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /**
     * 图片磁盘缓存的上限（MB）。
     *
     * ⚠️ 初值取 [DEFAULT_CACHE_LIMIT_MB]。这里**不用**「安全侧」那一套 ——
     * 它不是安全设置，读回来之前显示默认档位就行。
     */
    val cacheLimitMb: StateFlow<Int> = container.settings.cacheLimitMb
        .stateIn(viewModelScope, SharingStarted.Eagerly, DEFAULT_CACHE_LIMIT_MB)

    /**
     * 启动密码的凭据。
     *
     * ⚠️ 初值取 [AppLockState.Unknown] 而不是 `Off` —— 这里"安全侧"的取法和
     * [hideRecents] **刚好相反**：那个是宁可先藏起来，这个是宁可先别下结论。
     * 把"还没读回来"当成"没设锁"，设置页就会先显示成「未设置」再跳成「数字密码」。
     *
     * 真正要紧的那一处（别让内容先渲染出来）由 `AppLockGate` 把关，那里同样用 Unknown。
     */
    val lockState: StateFlow<AppLockState> = container.lockStore.state
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppLockState.Unknown)

    /** 指纹快捷解锁的开关。 */
    val lockBiometric: StateFlow<Boolean> = container.lockStore.biometricEnabled
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** DoH 端点。系统 DNS 优先，全部失败才用它们。 */
    val dohEndpoints: StateFlow<List<String>> = container.settings.dohEndpoints
        .stateIn(viewModelScope, SharingStarted.Eagerly, DohDns.DEFAULT_ENDPOINTS)

    init {
        // 只恢复持久化状态，**不探测**。
        //
        // ⚠️ 这里以前是无条件 `refresh()`，那是**探测全部线路**的请求（一次 8~10 个），
        // 每次进设置页都打一遍。而且出口 IP 被限速时会变成
        // 「重试 → 更被限速 → 再重试」的自锁，等多久都出不来。
        //
        // 现在全 App **没有任何自动探测点**：冷启动用持久化的那条线路，
        // 想测速就点顶栏的 ↻（测完自动切到最快的那条）。
        viewModelScope.launch {
            container.lineManager.bootstrapIfNeeded()
        }
    }

    /**
     * ## ⚠️ 三个探测方法都是 `suspend`，**刻意不在 `viewModelScope` 里 launch**
     *
     * 这个 ViewModel 是 Activity 作用域、还和 pager 第 4 页共用 —— 在它里面起协程的话，
     * 用户退出线路页之后测速会**继续在后台跑**（串行一轮可能几十秒）。
     * 需求是「离开页面就停」，所以改由 `LinesSection` 用 `rememberCoroutineScope()` 起，
     * 组合一销毁就取消。
     *
     * `select*` / `reset*` 那几个**保持** `viewModelScope.launch` —— 它们只是快的
     * DataStore 写入，不是探测，不该跟着页面生命周期走。
     */
    suspend fun refreshLines() = container.lineManager.refresh()

    suspend fun probeOne(base: String) = container.lineManager.probeOne(base)

    /** 手动固定。固定之后 `refresh()` 不会再抢走它，只有探测不可达才会解除。 */
    fun selectLine(base: String) {
        viewModelScope.launch { container.lineManager.select(base) }
    }

    fun resetLines() {
        viewModelScope.launch { container.lineManager.reset() }
    }

    suspend fun probeImgDomains() = container.lineManager.probeImgDomains()

    suspend fun probeImgDomain(domain: String) = container.lineManager.probeImgDomain(domain)

    fun selectImgDomain(domain: String) {
        viewModelScope.launch { container.lineManager.selectImgDomain(domain) }
    }

    fun resetImgDomain() {
        viewModelScope.launch { container.lineManager.resetImgDomain() }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { container.settings.setThemeMode(mode) }
    }

    fun setWorkMode(mode: WorkMode) {
        viewModelScope.launch { container.settings.setWorkMode(mode) }
    }

    /**
     * 改「最近任务隐藏内容」。
     *
     * ⚠️ 这里**不用**像 [setDohEndpoints] 那样显式回灌 —— 那个是因为 `AppContainer.init`
     * 只读一次 DataStore。这个设置在 `MainActivity` 里是**订阅**的
     * （`collectAsStateWithLifecycle`），写完下一帧自己就生效了。
     */
    fun setHideRecents(enabled: Boolean) {
        viewModelScope.launch { container.settings.setHideRecents(enabled) }
    }

    /**
     * 改「启动时检查代理」。
     *
     * 同 [setHideRecents]，**不用**显式回灌 —— `ProxyGate` 是订阅这个 Flow 的，
     * 写完下次冷启动就按新值走（当次进程不重测，那是 `ProxyGateViewModel` 的语义）。
     */
    fun setProxyGuard(enabled: Boolean) {
        viewModelScope.launch { container.settings.setProxyGuard(enabled) }
    }

    /**
     * 改图片缓存上限。
     *
     * ⚠️ **改了下次启动才生效** —— Coil 的 `DiskCache.maxSize` 是 `val`，
     * 运行时改不了（见 `AppContainer.cacheLimitMb`）。界面必须写明这一点。
     */
    fun setCacheLimitMb(mb: Int) {
        viewModelScope.launch { container.settings.setCacheLimitMb(mb) }
    }

    /**
     * 清空图片磁盘缓存。**唯一会动 Coil 磁盘缓存的地方。**
     *
     * - 走 `suspending` 而不是 `viewModelScope.launch`：调用方（存储页）要等它真的清完
     *   才好重新量一遍占用，否则会量到一个正在被删的目录。
     * - **只清磁盘，不碰内存缓存**：内存缓存不是磁盘占用，清了只会让当前屏幕上的图
     *   全部重新解码、看起来闪一下。
     * - 不碰 `ImageRequest` 那条链（`diskCacheKey` 由 `WorkSafe.kt` 统一设），
     *   否则会踩到 `WorkSafeGuardTest` 那条源码守卫。
     */
    suspend fun clearImageCache() {
        withContext(Dispatchers.IO) {
            runCatching { container.imageLoader.diskCache?.clear() }
        }
    }

    // ---- 下载位置 ----

    /**
     * 当前下载位置 + 有没有一次迁移挂着。
     *
     * ⚠️ **两个值必须从同一个 Flow 出**（`SettingsStore.downloadLocation`）——
     * 分成两条流的话界面会先显示「已切换」再显示「迁移中」，中间那一帧是在撒谎。
     */
    val downloadLocation: StateFlow<SettingsStore.DownloadLocationState> = container.settings.downloadLocation
        .stateIn(viewModelScope, SharingStarted.Eagerly, SettingsStore.DownloadLocationState())

    /** 当前位置的显示名。私有目录是固定文案，SAF 下是「内部存储 / Documents / wnacg」。 */
    val downloadLocationLabel: StateFlow<String> = container.settings.downloadLocation
        .map { container.downloadLocation.storeFor(it.treeUri).label }
        .stateIn(viewModelScope, SharingStarted.Eagerly, container.downloadLocation.privateDirectory.label)

    /**
     * 迁移任务的实时状态。`null` = 没有迁移在排队/在跑。
     *
     * ⚠️ 进度走 `WorkInfo.progress`，**没有通知、没有前台服务** —— 迁移是可中断续跑的
     * （判据全在磁盘上），被系统停掉不是数据事故。见 `docs/changes/download-location-saf.md`。
     */
    val migration: StateFlow<WorkInfo?> = WorkManager.getInstance(container.appContext)
        .getWorkInfosForUniqueWorkFlow(DownloadMigrationWorker.UNIQUE_NAME)
        .map { list -> list.firstOrNull { !it.state.isFinished } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /**
     * 用户在系统文件选择器里选完了。
     *
     * ## ⚠️ 授权必须自己拿
     *
     * `ActivityResultContracts.OpenDocumentTree` 的 `createIntent` **不设任何 flag**，
     * 而 `parseResult` **只回 `Uri`、把 Intent 的 flags 丢了**。所以我们拿不到
     * "到底授了哪些位"，只能：先试 `READ or WRITE`，失败退 `READ`，再用
     * `persistedUriPermissions` 反查究竟有没有**写**权限。
     *
     * ⚠️ **没有写权限整件事就不成立** —— 要往这个目录里写几百个文件。
     * 不反查的话，用户会得到一个"设置成功了"但每次下载都失败的应用。
     *
     * @param onRejected 拿到 uri 但没拿到写权限时的回调（界面弹提示）。
     */
    fun chooseDownloadTree(uri: Uri, onRejected: () -> Unit) {
        viewModelScope.launch {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            val taken = runCatching {
                container.appContext.contentResolver.takePersistableUriPermission(uri, flags)
            }.isSuccess ||
                runCatching {
                    container.appContext.contentResolver
                        .takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }.isSuccess

            val writable = taken && container.appContext.contentResolver.persistedUriPermissions
                .any { it.uri == uri && it.isWritePermission }
            if (!writable) {
                onRejected()
                return@launch
            }

            val from = container.settings.downloadLocation.first().treeUri
            beginMigration(from = from, to = uri.toString())
        }
    }

    /** 恢复默认（应用私有目录）。走**同一条迁移**，源可能是 SAF 目录。 */
    fun resetDownloadTree() {
        viewModelScope.launch {
            val from = container.settings.downloadLocation.first().treeUri ?: return@launch
            beginMigration(from = from, to = null)
        }
    }

    /**
     * 记下这次迁移并交给 WorkManager。
     *
     * ⚠️ **`DOWNLOAD_TREE_URI` 在这里一个字都不改** —— 它必须一直是"当前实际在用的
     * 那个目录"。提前改掉的话，迁移中途一旦出问题，数据就在两个地方各一半，
     * 而应用以为自己只该看新的那个。切换发生在 Worker 收尾。
     */
    private suspend fun beginMigration(from: String?, to: String?) {
        container.settings.setPendingMigration(
            SettingsStore.PendingMigration(fromTreeUri = from, toTreeUri = to),
        )
        // ⚠️ 立刻关闸，堵住「设完 pending、Worker 还没被 WorkManager 调度起来」
        // 那个窗口里 `pump` 把下载放进去
        DownloadScheduler.closeGate()
        DownloadMigrationWorker.enqueue(container.appContext)
    }

    fun retryMigration() {
        DownloadScheduler.closeGate()
        DownloadMigrationWorker.enqueue(container.appContext)
    }

    /** 存储页量「已下载作品」用。迁移中**源和目标都算** —— 只报一侧就是撒谎。 */
    suspend fun downloadsBytes(): Long = container.downloadLocation.measuredBytes()

    /** 迁移中 = 源和目标同时有数据，存储页据此多写一句。 */
    val migrationSpansTwoLocations: StateFlow<Boolean> = container.settings.downloadLocation
        .map { it.migration != null }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /**
     * 放弃迁移：清掉 pending 并删掉目标里已经建出来的 `{aid}` 目录。
     *
     * ⚠️ **只删我们自己建的 `{aid}`**，用户自己放在目标根里的文件一个不动。
     */
    fun abandonMigration() {
        viewModelScope.launch {
            val pending = container.settings.downloadLocation.first().migration ?: return@launch
            WorkManager.getInstance(container.appContext)
                .cancelUniqueWork(DownloadMigrationWorker.UNIQUE_NAME)

            runCatching {
                val target = container.downloadLocation.storeFor(pending.toTreeUri)
                target.albumIds().forEach { runCatching { target.deleteAlbum(it) } }
            }
            container.settings.clearPendingMigration()
            // ⚠️ 目标那个 grant 是用户选文件夹时拿到的，放弃之后不再需要 ——
            // 不释放就是永久泄漏一个（上限 512，无害，但没必要攒）。
            // ⚠️ from 的 grant **不能**在这里释放：那是当前正在用的那个。
            pending.toTreeUri?.let { uri ->
                runCatching {
                    container.appContext.contentResolver.releasePersistableUriPermission(
                        Uri.parse(uri),
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                    )
                }
            }
            // ⚠️ 取消是异步的，Worker 的 `finally` 也会开闸；这里先开一次，
            // 避免「取消了但下载队列一直停着」这个中间态让用户以为坏了。
            DownloadScheduler.openGate()
        }
    }

    // ---- 启动密码 ----

    /**
     * 设一个新凭据。
     *
     * ⚠️ **哈希在这里同步算**（PBKDF2 十万次迭代，几百毫秒）。先把它丢到
     * `Dispatchers.Default` 上 —— 直接在 `viewModelScope.launch` 里算会阻塞主线程。
     */
    fun setAppLock(method: LockMethod, secret: String) {
        viewModelScope.launch {
            val credential = withContext(Dispatchers.Default) { createCredential(method, secret) }
            container.lockStore.setCredential(credential)
        }
    }

    /** 关掉启动密码。指纹开关会一起清（见 `LockStore.setCredential`）。 */
    fun clearAppLock() {
        viewModelScope.launch { container.lockStore.setCredential(null) }
    }

    fun setLockBiometric(enabled: Boolean) {
        viewModelScope.launch { container.lockStore.setBiometricEnabled(enabled) }
    }

    /**
     * 改 DoH 端点。
     *
     * ⚠️ `AppContainer.init` 只在启动时读一次 DataStore，所以写完必须**显式灌回**
     * `DohDns` 实例；否则要重启应用才生效。
     */
    fun setDohEndpoints(list: List<String>) {
        val cleaned = list.map(String::trim).filter(String::isNotBlank)
        if (cleaned.isEmpty()) return
        viewModelScope.launch {
            container.settings.setDohEndpoints(cleaned)
            container.dohDns.updateEndpoints(cleaned)
            // 换了端点就该立刻按新端点重新解析，而不是再等缓存过 TTL
            container.dohDns.clearCache()
        }
    }

    fun resetDohEndpoints() = setDohEndpoints(DohDns.DEFAULT_ENDPOINTS)

    /**
     * 加一条 DoH 端点。
     *
     * 三件事都在这里挡掉，界面上就不用各写一遍：
     * - 空串 / 整理不出东西 → 什么都不做（[normalizeDohEndpoint] 返回 null）
     * - **已经有一条一样的**（忽略大小写）→ 什么都不做，不制造重复项
     * - 没写协议 → 自动补 `https://`
     */
    fun addDohEndpoint(raw: String) {
        val value = normalizeDohEndpoint(raw) ?: return
        val current = dohEndpoints.value
        if (current.any { it.equals(value, ignoreCase = true) }) return
        setDohEndpoints(current + value)
    }

    /**
     * 删一条。
     *
     * ⚠️ **最后一条删不掉。** `SettingsStore.dohEndpoints` 的语义是「空 = 用内置默认」，
     * 所以删掉最后一条不会变成一个空列表，而是**静默回落到内置那四个** ——
     * 用户以为删干净了，实际却换回了默认值。宁可让他删不动。
     * （界面上那条也会因为 `size <= 1` 而长按无反应。）
     */
    fun removeDohEndpoint(value: String) {
        if (dohEndpoints.value.size <= 1) return
        setDohEndpoints(dohEndpoints.value - value)
    }

    // ---- WebDAV 备份 ----

    val webdavSettings: StateFlow<WebdavSettings> = container.webdavStore.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, WebdavSettings())

    /** 上一次备份的结果。**成功和失败各有自己的时间戳**，见 `BackupStamp`。 */
    val lastBackup: StateFlow<BackupStamp?> = container.webdavStore.last
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /**
     * 有没有一次备份 / 恢复正在跑。
     *
     * ⚠️ 它是**内存态**，不落盘（见 `BackupRepo.running`）—— 落盘的话进程被杀会永久
     * 卡在「进行中」，用户面对一个再也点不动的按钮。
     */
    val webdavRunning: StateFlow<BackupRepo.Running?> = container.backupRepo.running

    /** 一次操作的结果 / 失败原因，界面弹一次框之后就 [consumeWebdavNotice] 掉。 */
    private val _webdavNotice = MutableStateFlow<String?>(null)
    val webdavNotice: StateFlow<String?> = _webdavNotice

    fun consumeWebdavNotice() {
        _webdavNotice.value = null
    }

    /** 恢复确认框要的那份预览。`null` = 没有待确认的恢复。 */
    private val _restorePreview = MutableStateFlow<RestorePreview?>(null)
    val restorePreview: StateFlow<RestorePreview?> = _restorePreview

    fun dismissRestorePreview() {
        _restorePreview.value = null
    }

    fun setWebdavEnabled(enabled: Boolean) {
        viewModelScope.launch { container.webdavStore.setEnabled(enabled) }
    }

    fun setWebdavUrl(url: String) {
        viewModelScope.launch {
            container.webdavStore.setUrl(url)
            // 换了服务器，「上次备份」那个时间戳说的是**另一个地方**的一份备份 —— 清掉。
            // 同 [setWebdavFolder]。
            container.webdavStore.setLast(BackupStamp())
        }
    }

    fun setWebdavUser(user: String) {
        viewModelScope.launch { container.webdavStore.setUser(user) }
    }

    /**
     * 浏览页选中的文件夹（相对入口地址的路径）。空串 = 直接用入口地址。
     *
     * ⚠️ 改了文件夹就**不保留**「上次备份」那行状态了 —— 换了个目录之后，
     * 那个时间戳说的是**另一个地方**的一份备份，留着它会撒谎。
     */
    fun setWebdavFolder(folder: String) {
        viewModelScope.launch {
            container.webdavStore.setFolder(folder)
            container.webdavStore.setLast(BackupStamp())
        }
    }

    fun setWebdavPassword(password: String) {
        viewModelScope.launch { container.webdavStore.setPassword(password) }
    }

    /**
     * 「测试连接」。**不落任何状态** —— 它是一次性的诊断，不是「上次备份」那种要留痕的东西。
     *
     * ⚠️ 用的是**已保存的**配置（三个输入框都在确认时就落盘了），而不是界面上正在编辑的值：
     * 要测的是「真正会被用的那个地址」，而它是 `入口地址 + 选中的文件夹` 拼出来的。
     * 只测入口地址的话，用户选了个不存在的文件夹，「测试连接」照样说「连接正常」。
     */
    suspend fun testWebdav() {
        val settings = webdavSettings.value
        val result = container.backupRepo.probe(
            url = settings.url,
            folder = settings.folder,
            user = settings.user,
            password = settings.password,
        )
        _webdavNotice.value = result.fold(
            onSuccess = { "连接正常" },
            // ⚠️ **不要在这里套「连不上」之类的总前缀。** 失败的文案本身已经是一句
            // 完整的话，而且各不相同（401 / 403 / 404 / 405 / 301 / 超时…）——
            // 加个前缀就等于把真正的原因藏到第二行，用户只会看到「连不上」。
            onFailure = { it.message ?: it.javaClass.simpleName },
        )
    }

    fun startBackup() {
        // ⚠️ 跑在 appScope 而不是 viewModelScope：用户可能中途离开设置页，取消会留下
        // 「不知道成没成」的状态。结果本来就落在 DataStore 上，页面只订阅它。
        container.appScope.launch {
            val result = container.backupRepo.backup()
            _webdavNotice.value = result.fold(
                onSuccess = {
                    val stamp = container.webdavStore.last.first()
                    "备份完成：收藏 ${stamp?.favorites ?: 0} 本 · 分组 ${stamp?.groups ?: 0} 个"
                },
                onFailure = { "备份失败：${it.message ?: it.javaClass.simpleName}" },
            )
        }
    }

    /** 服务器上有哪些备份。**只读的一次列举**，所以跟着页面生命周期走就行。 */
    suspend fun listBackups(): Result<List<RemoteBackup>> = container.backupRepo.list()

    /**
     * 「选择文件夹」浏览页用：列某个地址下的子文件夹。
     *
     * 跟页面生命周期走（`rememberCoroutineScope`）—— 它只读、很快，离开页面就该停。
     */
    suspend fun listFolders(url: String): Result<List<RemoteFolder>> =
        container.backupRepo.listFolders(url)

    /** 浏览页那个「新建文件夹」。成功时返回新文件夹的**地址**（可以直接下钻进去）。 */
    suspend fun createFolder(parentUrl: String, name: String): Result<String> =
        container.backupRepo.createFolder(parentUrl, name.trim())

    /**
     * 拉一份下来看看里面有什么。
     *
     * ⚠️ 界面必须**先走到这一步**、确认文件能解出来，**才**弹确认框 —— 文件坏了要在
     * 这一步就停下，那时本地一个字节都没动。
     */
    suspend fun previewBackup(name: String) {
        container.backupRepo.preview(name).fold(
            onSuccess = { _restorePreview.value = it },
            onFailure = { _webdavNotice.value = "这份备份读不出来：${it.message.orEmpty()}" },
        )
    }

    /** 用户在确认框里按了「恢复」。走 `appScope`，理由同 [startBackup]。 */
    fun confirmRestore() {
        val preview = _restorePreview.value ?: return
        _restorePreview.value = null
        container.appScope.launch {
            val result = container.backupRepo.restore(preview)
            _webdavNotice.value = result.fold(
                onSuccess = { counts ->
                    buildString {
                        append("恢复完成：新增收藏 ${counts.newFavorites} 本")
                        if (counts.existingFavorites > 0) {
                            append("，本地已有的 ${counts.existingFavorites} 本没动")
                        }
                        if (counts.newGroups > 0) append("；新建分组 ${counts.newGroups} 个")
                        if (counts.reusedGroups > 0) append("；合并进 ${counts.reusedGroups} 个同名分组")
                    }
                },
                onFailure = { "恢复失败：${it.message ?: it.javaClass.simpleName}" },
            )
        }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { SettingsViewModel(container) }
        }
    }
}
