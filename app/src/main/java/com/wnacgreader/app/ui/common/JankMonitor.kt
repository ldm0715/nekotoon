package com.wnacgreader.app.ui.common

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import android.view.Choreographer
import android.util.Log
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 逐帧掉帧监测：**前台**帧间隔超过 [THRESHOLD_MS] 就打一行 `JankMonitor` 日志。
 *
 * ## 为什么有它
 *
 * 现有的两个测量手段都够不着「100~500ms 的偶发卡顿」：
 *
 * - Choreographer 自带的 `Skipped N frames` 只在掉帧超过 **30 帧（约 500ms）** 时才打印
 *   —— 搜索结果落地瞬间的卡顿如果只有 100~300ms，它一声不吭；
 * - `dumpsys gfxinfo <pkg>` 在实测机型（PKG110）上直接报
 *   `Failure while dumping the app`，直方图拿不到。
 *
 * 这个监测器把阈值降到 [THRESHOLD_MS]，让「结果回来那一刻到底掉了几帧」变成可数的数字。
 * 和 `ReaderLoad` / `RequestCounter` 同一个存在理由：
 * **「改动有没有效果只能靠感觉」是这个项目反复踩的坑。**
 *
 * ## 为什么必须分前后台
 *
 * app 退后台后 Choreographer 不再产帧，回到前台的第一帧与上一帧的间隔 = **整个后台时长**
 * （实测出现过一条 31327ms）。这不是掉帧，是生命周期。所以用
 * `ActivityLifecycleCallbacks` 做前后台计数：全关时置 [inForeground] = false，
 * 回前台时**顺带重置上一帧时间**，后台那一段永远不进统计。
 *
 * ## 它现在还兼管一件事：ADPF 的逐帧上报
 *
 * [FrameHint] 需要一个「每帧都会跑、且只在前后台之内跑」的时机，这里恰好有现成的
 * 一个 —— 复用它，就不必再挂第二个 `Choreographer` 回调。两者的判据也一致：
 * 都是「帧间隔」。**只上报，不改这里的掉帧判定**。
 *
 * ## 开销
 *
 * 每帧一次纳级时间差比较（`doFrame` 里就一个减法和一个分支），不分配对象、
 * 不碰锁。超阈值时才走 `Log.d`，且 [lastLoggedAt] 把日志节流到每 [LOG_COOLDOWN_MS]
 * 一条 —— 连续掉帧的滚动里不会刷屏，但每一波卡顿至少留下一行。
 */
object JankMonitor {

    private const val TAG = "JankMonitor"

    /** 超过这个帧间隔（毫秒）记一条。4 帧 ≈ 67ms：一两次 GC 抖动不算，肉眼可感的卡顿算。 */
    private const val THRESHOLD_MS = 67L

    /** 两条日志之间的最小间隔。掉帧风暴里节流，别把 logcat 灌爆。 */
    private const val LOG_COOLDOWN_MS = 500L

    private val started = AtomicBoolean(false)
    private var lastLoggedAt = 0L
    private var lastFrameNanos = System.nanoTime()

    @Volatile
    private var inForeground = false

    /**
     * @param context 必须传 `Application`（`App.onCreate` 里的 `this`），
     *   要在它上面注册生命周期回调；传别的 Context 会静默退化成不分前后台。
     */
    fun start(context: Context) {
        // start() 只在 App.onCreate 调一次；但用原子标志而不是依赖调用方，
        // 防止将来有人在别的进程（比如 worker）里误调，重复挂回调。
        if (!started.compareAndSet(false, true)) return

        (context as? Application)?.registerActivityLifecycleCallbacks(
            object : Application.ActivityLifecycleCallbacks {
                private var resumedCount = 0

                override fun onActivityResumed(activity: Activity) {
                    resumedCount++
                    inForeground = true
                    // 回前台的第一帧距上次帧可能隔了整个后台时长，从现在起重新计
                    lastFrameNanos = System.nanoTime()
                }

                override fun onActivityPaused(activity: Activity) {
                    resumedCount = (resumedCount - 1).coerceAtLeast(0)
                    if (resumedCount == 0) inForeground = false
                }

                override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
                override fun onActivityStarted(activity: Activity) = Unit
                override fun onActivityStopped(activity: Activity) = Unit
                override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
                override fun onActivityDestroyed(activity: Activity) = Unit
            },
        )

        // ADPF：把主线程（和渲染线程）登记成「有帧预算要守」的一组，
        // 让 EAS 在选核时把它们往高容量/空闲的核上放。见 FrameHint 的 KDoc。
        FrameHint.attach(context)

        val choreographer = Choreographer.getInstance()
        choreographer.postFrameCallback(object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                val gapNanos = frameTimeNanos - lastFrameNanos
                if (inForeground) {
                    // 上报用的是纳秒原值，不是下面那个取整过的 ms —— ADPF 要的是
                    // 「这一帧实际花了多久」，取整会把 8.33ms 的 120Hz 帧压成 8ms。
                    FrameHint.report(gapNanos)

                    val gapMs = gapNanos / 1_000_000L
                    if (gapMs >= THRESHOLD_MS) {
                        val now = System.currentTimeMillis()
                        if (now - lastLoggedAt >= LOG_COOLDOWN_MS) {
                            lastLoggedAt = now
                            Log.d(TAG, "掉帧 ${gapMs}ms（≈${gapMs / 16L} 帧）")
                        }
                    }
                }
                lastFrameNanos = frameTimeNanos
                choreographer.postFrameCallback(this)
            }
        })
    }
}
