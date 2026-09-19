package com.wnacgreader.app.ui.common

import android.content.Context
import android.os.Build
import android.os.PerformanceHintManager
import android.os.Process
import android.util.Log
import java.io.File

/**
 * 用 ADPF（`PerformanceHintManager`）把「主线程这组线程要按时出帧」这件事告诉调度器。
 *
 * ## 为什么需要它 ★
 *
 * 2026-09-20 对 `atrace_finger.txt`（104 秒 / 234 万条事件）的分析给出了硬结论：
 * **应用的主线程不是忙，是被系统搁浅。**
 *
 * 原始行：
 *
 * ```
 * 167146.511262  InputDispatcher-4361  sched_waking: comm=wnacgreader.app pid=30364 prio=110 target_cpu=004
 * 167147.208157  rcuog/4-50            sched_switch: ... ==> next_comm=wnacgreader.app next_pid=30364   [CPU 7]
 * ```
 *
 * InputDispatcher 把触摸事件送到了，主线程 **696.9ms 之后**才拿到 CPU；那段窗口里
 * CPU 4 一直是 `swapper/4`（空闲），其余也有 5 个核空闲。全片统计：
 *
 * - 主线程 **连续 Running 超过 20ms 的次数 = 0** —— 它从来不是 CPU 忙；
 * - 但 >20ms 的 **runnable 等待有 66 次，累计 4521ms**；
 * - 主线程优先级 `prio=110`（nice −10）、cpuset 是 `0-7`、没有 `cpu.max` 限流。
 *
 * 机制：主线程反复被放到 **CPU 7**，而那颗核上挤着 `kgsl_hwsched`(prio 49)、
 * `crtc_commit`(83)、`surfaceflinger`(97)、`binder:1797_1`(97)、`rcuog`(98) 等
 * **RT 线程** —— Linux 里 `prio < 100` 是 RT，CFS 线程**无法抢占**，只能等它们让出；
 * 其余空闲核处于无滴答（tickless）空闲，没有被拉起来做负载均衡。
 *
 * 症状由此而来：触摸事件在输入队列里堆着 → Compose 的滚动手势每帧重新协商、
 * 起不来就是**完全不动**；调度器终于排上它 → **「等一会又能滑」**。
 *
 * ## ADPF 为什么对得上
 *
 * `PerformanceHintManager.Session` 抬高线程组的 `uclamp.min`，EAS 会据此优先把它放到
 * **高容量/空闲**的核上。
 * 本机 `top-app` 的 `cpu.uclamp.min` 实测是 `0.00` —— **应用侧从来没给过任何信号**，
 * 调度器不知道这个线程有帧预算要守。
 *
 * ## 上报的是什么
 *
 * 上报「上一帧到这一帧的间隔」。这不是严格意义上的 work duration，但在本场景下正好：
 *
 * - 帧是**连续产出**时（滚动中），间隔 ≈ 帧预算，比值接近 1 → 不额外提频；
 * - 主线程被搁浅时，间隔会拉到几百毫秒 → 比值远大于 1 → 触发提频。
 *
 * 它**不会**在空闲时虚报：`Choreographer` 只在有帧要出时才回调，静止的页面根本不进这里。
 *
 * ## 开销与关闭方式
 *
 * 每帧一次 `reportActualWorkDuration`（Google 官方示例就是这么用的），不分配对象。
 * 想把这一整套关掉做 A/B：把 [ENABLED] 改成 `false` 即可，其余一行都不用动。
 */
object FrameHint {

    private const val TAG = "FrameHint"

    /**
     * 总开关。
     *
     * ⚠️ **当前是 `false`，而且这套代码从没在真机上跑过一次。**
     * 2026-09-20 那一轮验收只验 `blockTouches` 的修复（`ui/nav/PageChrome.kt`）——
     * 一次只动一个变量。验完之后用户反馈「基本不卡了」，
     * 所以**没有证据说明它值得开**：它换来的收益是推测的，代价（耗电/发热）是确定的。
     *
     * 真要开，先读完这三条再动手：
     *
     * 1. **它是推测性的。** 只证明了「主线程被饿着」，没证明「因为 uclamp 太低被饿着」。
     *    同样成立的另一种成因是 RT 线程占住目标核后**负载均衡没把它挪到空闲核** ——
     *    那种情况 uclamp 帮不上忙。原始数据见 `docs/changes/block-touches-vs-scroll-gesture.md`。
     * 2. **那份基线是在手势坏着的时候测的**（列表压根不动，看不出掉帧），
     *    所以「不卡」有多少是真不卡、有多少是当时测不出，分不清。
     * 3. **上报的是「帧间隔」，不是真正的 work duration** —— 标为已知近似，理由见上面
     *    「上报的是什么」那一节。
     */
    private const val ENABLED = false

    /**
     * 目标帧预算：16.67ms（60fps）。
     *
     * 刻意**不**按屏幕实际刷新率算（本机是 120Hz，8.33ms）。取 60fps 有两个理由：
     * 一是 8.33ms 的预算会让「本来就不掉帧的 120Hz 滚动」也被判成每次都超时、
     * 一直提着频耗电；二是我们真正要治的是**几百毫秒级的搁浅**，
     * 用 16.67ms 当基准，信噪比反而更高。
     */
    private const val TARGET_NANOS = 16_666_667L

    /**
     * 单次上报的上限：4 帧。
     *
     * 一次 700ms 的极端停顿不需要换算成等比例的算力需求——那样只会让会话
     * 长期挂在最高档。封顶到 66ms 足够表达「严重超时」，且恢复得快。
     */
    private const val MAX_REPORT_NANOS = TARGET_NANOS * 4

    /**
     * 找 `RenderThread` 的最大尝试帧数。
     *
     * 它**只在第一次硬件加速绘制之后才存在**，所以 `App.onCreate` 那一刻是找不到的，
     * 只能在逐帧回调里顺手找。找不到也不能一直找（那是每帧一次 `/proc/self/task`），
     * 用完就放弃，退化成只带主线程的会话。
     */
    private const val DISCOVER_ATTEMPTS = 240

    private var appContext: Context? = null
    private var mainTid = 0
    private var session: PerformanceHintManager.Session? = null
    private var discoversLeft = DISCOVER_ATTEMPTS

    /**
     * 系统建议的上报间隔（`getPreferredUpdateRateNanos()`）。
     *
     * `reportActualWorkDuration` 是一次 **IPC**，每帧都报等于往主线程上再加活 ——
     * 而我们要治的恰恰是主线程被饿着，方向上正相反。所以有系统给的节奏就照着来。
     * 拿不到（返回 0）就退化成每帧都报，也就是这个 API 的常见用法。
     */
    private var minReportIntervalNanos = 0L

    /** 自上次上报以来累计的帧间隔。攒够 [minReportIntervalNanos] 才发一次。 */
    private var pendingNanos = 0L

    /** 管理器本身拿不到（设备没有 ADPF HAL / API < 31）——重试没有意义，直接熄火。 */
    @Volatile
    private var unavailable = false

    /**
     * 记下 Context 和主线程 tid。
     *
     * ⚠️ **必须在主线程调用**（`JankMonitor.start()` 在 `App.onCreate` 里调，满足）——
     * `Process.myTid()` 取的是**当前线程**的 tid，在别的线程调会把错误的线程
     * 拉进会话。
     */
    fun attach(context: Context) {
        appContext = context.applicationContext
        mainTid = Process.myTid()
    }

    /** 每帧调一次，传「距上一帧的间隔」。任何异常都不往外抛——它只是个优化。 */
    fun report(frameIntervalNanos: Long) {
        if (!ENABLED || unavailable) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        if (frameIntervalNanos <= 0L) return

        val active = session ?: createSession() ?: return

        // 攒够系统建议的间隔再报一次，见 minReportIntervalNanos 的说明。
        pendingNanos += frameIntervalNanos
        if (pendingNanos < minReportIntervalNanos) return
        val toReport = pendingNanos
        pendingNanos = 0L

        @Suppress("MagicNumber")
        val clamped = toReport.coerceAtMost(MAX_REPORT_NANOS).coerceAtLeast(1L)
        runCatching { active.reportActualWorkDuration(clamped) }
            .onFailure {
                // 会话失效（系统回收 / 线程集合过期）。丢掉重来，但不刷日志。
                session = null
                pendingNanos = 0L
            }
    }

    @Suppress("SwallowedException", "TooGenericExceptionCaught")
    private fun createSession(): PerformanceHintManager.Session? {
        if (discoversLeft <= 0) return null
        discoversLeft--

        val context = appContext ?: return null

        val manager = runCatching {
            context.getSystemService(PerformanceHintManager::class.java)
        }.getOrNull()

        if (manager == null) {
            unavailable = true
            return null
        }

        val tids = buildList {
            add(mainTid)
            renderThreadTid()?.let { add(it) }
        }.toIntArray()

        val created = runCatching { manager.createHintSession(tids, TARGET_NANOS) }
            .onFailure { Log.d(TAG, "createHintSession 失败：${it.message}") }
            .getOrNull()

        if (created != null) {
            minReportIntervalNanos = runCatching { manager.preferredUpdateRateNanos }
                .getOrDefault(0L)
                .coerceAtLeast(0L)
            val cadence =
                if (minReportIntervalNanos > 0) "${minReportIntervalNanos / 1_000_000}ms" else "每帧"
            Log.i(TAG, "帧预算会话已建立，线程 = ${tids.joinToString()}，上报间隔 = $cadence")
        }
        session = created
        return created
    }

    /**
     * 从 `/proc/self/task` 里找名字叫 `RenderThread` 的线程。
     *
     * 它是个纯 native 线程，Java 侧拿不到句柄；读自己的 `/proc/self/task` 不需要任何权限。
     * 顺手把它一起放进会话，是因为「主线程 + 渲染线程」才是一次帧的真正生产者。
     */
    private fun renderThreadTid(): Int? = runCatching {
        File("/proc/self/task").listFiles()
            ?.firstOrNull { task ->
                File(task, "comm").readText().trim() == RENDER_THREAD_NAME
            }
            ?.name
            ?.toIntOrNull()
    }.getOrNull()

    private const val RENDER_THREAD_NAME = "RenderThread"
}
