package com.wnacgreader.app.ui.proxy

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel

/**
 * 「这次进程已经确认过代理提醒」的记号。
 *
 * ## 作用域必须正好是**进程** ★
 *
 * 需求是「只在冷启动拦一次，切后台再回来不重触发」。这恰好等于进程的生命周期，
 * 而 Activity 作用域的 ViewModel 正是这个范围：活过重组、活过配置变更、活过切后台，
 * 跟进程一起销毁。同 `LockViewModel.unlocked` 的思路。
 *
 * 另外两个看着更像的写法都是错的：
 *
 * - ❌ **`rememberSaveable`** —— 它跟着系统保存的 instance state 一起被恢复。
 *   进程被系统回收后用户再回来，标记还在，**就不提醒了** —— 那正是最该提醒的时候。
 * - ❌ **照抄 `AppLockGate` 的 `ON_STOP` / `ON_START` + `LOCK_AFTER_MS` 重锁** ——
 *   那套的语义是「离开超过 1 分钟就重新验证」，和这里「切后台一律不重触发」**正好相反**。
 *
 * 所以这个 ViewModel **刻意不挂任何生命周期钩子**。看到 `AppLockGate` 里那段
 * `DisposableEffect` 时不要顺手抄过来。
 */
class ProxyGateViewModel : ViewModel() {

    /** 用户在这次进程里点过「仍然继续」。 */
    var confirmed by mutableStateOf(false)
        private set

    fun confirm() {
        confirmed = true
    }
}
