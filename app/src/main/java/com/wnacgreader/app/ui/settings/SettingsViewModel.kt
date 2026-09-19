package com.wnacgreader.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.wnacgreader.app.data.net.DohDns
import com.wnacgreader.app.data.net.LinesUiState
import com.wnacgreader.app.data.prefs.AppLockState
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

    fun refreshLines() {
        viewModelScope.launch { container.lineManager.refresh() }
    }

    fun probeOne(base: String) {
        viewModelScope.launch { container.lineManager.probeOne(base) }
    }

    /** 手动固定。固定之后 `refresh()` 不会再抢走它，只有探测不可达才会解除。 */
    fun selectLine(base: String) {
        viewModelScope.launch { container.lineManager.select(base) }
    }

    fun resetLines() {
        viewModelScope.launch { container.lineManager.reset() }
    }

    fun probeImgDomains() {
        viewModelScope.launch { container.lineManager.probeImgDomains() }
    }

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

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { SettingsViewModel(container) }
        }
    }
}
