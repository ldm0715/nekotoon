package com.wnacgreader.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.wnacgreader.app.data.net.DohDns
import com.wnacgreader.app.data.net.normalizeDohEndpoint
import com.wnacgreader.app.data.net.LinesUiState
import com.wnacgreader.app.data.prefs.AppLockState
import com.wnacgreader.app.data.prefs.DEFAULT_CACHE_LIMIT_MB
import com.wnacgreader.app.data.prefs.LockMethod
import com.wnacgreader.app.data.prefs.ThemeMode
import com.wnacgreader.app.data.prefs.WorkMode
import com.wnacgreader.app.data.prefs.createCredential
import com.wnacgreader.app.di.AppContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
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

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { SettingsViewModel(container) }
        }
    }
}
