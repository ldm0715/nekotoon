package com.nekotoon.app.data.download

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.nekotoon.app.R
import com.nekotoon.app.data.db.ActiveRow
import com.nekotoon.app.data.db.DownloadStatus
import com.nekotoon.app.data.prefs.SettingsStore
import com.nekotoon.app.data.prefs.StartTab
import com.nekotoon.app.data.prefs.WorkMode
import com.nekotoon.app.data.repo.DownloadRepo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** 没有东西可显示时的宽限。见 [DownloadNotifier.observe] 的说明。 */
private const val IDLE_GRACE_MS = 1_500L

/** 观察协程被异常打断后的重试间隔。见 [DownloadNotifier.start]。 */
private const val RETRY_MS = 5_000L

private const val TAG = "DownloadNotifier"

/**
 * 下载类通知共用的渠道 id。作品下载（[DownloadNotifier]）与更新下载
 * （`data/update/UpdateNotifier`）**走同一条** —— 设置页那行「下载进度通知」
 * 和 [notificationsAllowed] 都以它为准，两条渠道的话那行会开始撒谎。
 */
internal const val DOWNLOAD_CHANNEL_ID = "download"

private const val NOTIFICATION_ID = 1
private const val REQUEST_CODE = 0

/**
 * 建渠道。**id 与 importance 一次定死** —— `createNotificationChannel` 之后再改
 * importance 是静默无效的（系统会忽略），要改只能换 id，那会把用户在系统设置里
 * 对这条渠道调过的东西全丢掉。`IMPORTANCE_LOW` = 无声音、不弹横幅，但常驻通知栏。
 *
 * 名字与描述是**可以**重写的（同一个 id 再调一次即可更新），所以加新通知类型时
 * 直接改这里的描述就行。
 */
internal fun ensureDownloadChannel(context: Context) {
    NotificationManagerCompat.from(context).createNotificationChannel(
        NotificationChannel(DOWNLOAD_CHANNEL_ID, "下载", NotificationManager.IMPORTANCE_LOW).apply {
            description = "显示正在下载的作品与更新进度"
            setShowBadge(false)
        },
    )
}

/**
 * 下载进度通知。
 *
 * ## 为什么挂在容器里而不是 Compose 层
 *
 * WorkManager 会在**没有 Activity** 的情况下把进程拉起来续传（用户从没打开过 App、
 * 或进程被杀后系统重调度），那时 `AppNavHost` 根本不存在。挂在组合层上的话，
 * 「后台续传」这一段永远不会有通知 —— 而那恰恰是通知最该出现的时候。
 *
 * ## 这里不是保活手段
 *
 * 通知由一条观察 Room 的协程发出，与 Worker 生命周期解耦：**它只是把状态显示出来**，
 * 不延长下载的后台额度，也没有前台服务。长下载被系统掐断时状态回去 `PAUSED`，
 * 通知跟着撤掉 —— 那是诚实的。
 *
 * ## ⚠️ 两条硬约束
 *
 * 1. **标题必须过 [maskedTitle]。** 通知栏与锁屏都会原样亮出这一行字，只糊图不糊标题
 *    等于没做。`WorkSafeGuardTest` 覆盖到这里**是巧合**（它按 `contains("Text(")` 过滤，
 *    而 `setContentText(` 正好含这个子串），哪天换个 API 就静默失效 —— 门禁得自己守。
 * 2. **不设 `largeIcon`。** 设了就是把封面原图亮到通知栏和锁屏上，绕开工作场合模式，
 *    而上面那个测试**扫不到**（它只认 `AsyncImage`）。本文件连 Coil 都不要 import。
 */
class DownloadNotifier(
    private val context: Context,
    private val repo: DownloadRepo,
    private val settings: SettingsStore,
    /**
     * 标题脱敏。做成必填注入的函数，让 `data/` 不必 import `ui/common/WorkSafe.kt`
     * （同 `DownloadRepo(copyFromImageCache = …)` 的接法）。
     *
     * ⚠️ **不给默认值**：默认成「原样返回」等于默认把真名亮到通知栏和锁屏上。
     */
    private val maskedTitle: (String, Long, WorkMode) -> String,
) {

    /** 通知要显示的东西。`null` = 没有在跑的也没有排队的，该撤掉。 */
    private data class Progress(
        val title: String,
        val done: Int,
        val total: Int,
        val running: Boolean,
        val savingAi: Boolean,
        /** 队列里**除这一本之外**还有几本。 */
        val waiting: Int,
    )

    private var channelReady = false

    fun start(scope: CoroutineScope) {
        scope.launch {
            // ⚠️ 不能写成 `runCatching { observe() }`：那会把 CancellationException 一起吞掉。
            // 也**必须**有重来逻辑：`appScope` 是 SupervisorJob，抛出去只会让这一条协程
            // 静默死掉，表现是「下载在跑，通知再也不出来了」—— 极难查。
            while (true) {
                try {
                    observe()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "通知观察中断，${RETRY_MS}ms 后重来：${e.message}")
                    delay(RETRY_MS)
                }
            }
        }
    }

    @OptIn(FlowPreview::class)
    private suspend fun observe() {
        combine(
            repo.observeActive(),
            repo.observeQueueCount(),
            settings.workMode,
        ) { active, count, mode -> active?.toProgress(count, mode) }
            // ⚠️ 不是优化：downloads 表任何一次写入都会让这两条查询重跑，
            // 而同 observeDoneIds 那条坑一样，多数时候投影值一个字都没变。
            .distinctUntilChanged()
            // ⚠️ 「没得显示」不能立刻撤 —— 用户暂停、队列排空时别一闪而过。
            // 交接（一本下完、下一本起）**不靠这里**，靠 observeActive 的谓词里带着
            // `QUEUED`，那是结构性的。⚠️ 这里的 `0L` 不能写成 `0`：这个重载被
            // `@OverloadResolutionByLambdaReturnType` 标过、有 Long 与 Duration 两个版本，
            // `Int` 两个都不匹配，编译不过。
            .debounce { if (it == null) IDLE_GRACE_MS else 0L }
            .collect { notice -> if (notice == null) cancel() else post(notice) }
    }

    private fun ActiveRow.toProgress(count: Int, mode: WorkMode) = Progress(
        title = maskedTitle(title, aid, mode),
        done = doneCount,
        total = pageCount,
        running = status == DownloadStatus.RUNNING,
        savingAi = savingAi,
        waiting = (count - 1).coerceAtLeast(0),
    )

    private fun post(notice: Progress) {
        // 没权限、应用级被关、或用户只关掉了 `download` 这一条渠道时提前收工 ——
        // 省掉下载过程中每下一页建一次 Builder。
        if (!notificationsAllowed(context)) return
        ensureChannel()

        val hasTotal = notice.total > 0
        val text = when {
            !hasTotal -> "排队中"
            notice.savingAi -> "正在保存 AI 版本"
            notice.running -> "正在下载 ${notice.done}/${notice.total} 页"
            else -> "排队中 ${notice.done}/${notice.total} 页"
        }

        val builder = NotificationCompat.Builder(context, DOWNLOAD_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(notice.title)
            .setContentText(text)
            // 只有真的还有别的本要下时才给副标题 —— 「队列里还有 0 本」不该出现。
            .setSubText(if (notice.waiting > 0) "队列里还有 ${notice.waiting} 本" else null)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setAutoCancel(false)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)

        // 只有真在跑才画进度条。`setProgress(0, 0, false)` 是「撤掉进度条」的写法 ——
        // 排队中挂一条停住的条会让人以为卡住了。
        if (notice.running && hasTotal) {
            builder.setProgress(notice.total, notice.done.coerceIn(0, notice.total), notice.savingAi)
        } else {
            builder.setProgress(0, 0, false)
        }
        contentIntent()?.let(builder::setContentIntent)

        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder.build())
        }
    }

    private fun cancel() {
        runCatching { NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID) }
    }

    /**
     * 渠道**建一次就够**（[ensureDownloadChannel] 是幂等的），这里只缓存「建过了」
     * 这个事实，省掉下载过程中每下一页一次 binder 调用。
     */
    private fun ensureChannel() {
        if (channelReady) return
        ensureDownloadChannel(context)
        channelReady = true
    }

    /**
     * 点通知 → 打开 App 并切到「下载」tab。
     *
     * ⚠️ 用 launcher intent 打底而不是 `Intent(context, MainActivity::class.java)` ——
     * 后者会让 `data/` 认识 Activity。
     *
     * 三个 flag 同时给才可靠：`CLEAR_TOP` 单独用时，standard 启动模式的 Activity
     * 会被 finish 掉再新建一个，**必须**配 `SINGLE_TOP` 才是 `onNewIntent`。
     */
    private fun contentIntent(): PendingIntent? {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: return null
        intent.addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP,
        )
        // tab key 复用 StartTab 里已有的那套字符串，不再新增第三份字面量。
        intent.putExtra(EXTRA_TAB, StartTab.DOWNLOADS.key)
        return PendingIntent.getActivity(
            context,
            REQUEST_CODE,
            intent,
            // API 31+ 必须显式声明可变性，两个都不给会直接抛异常。
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        /**
         * 点通知时带的 extra，值是「切到哪个 tab」。
         *
         * ⚠️ 契约声明在**产出这一侧**（通知模块），`MainActivity` 读它。反过来把键
         * 定义在 UI 那边的话，`data/` 就要认识 `MainActivity` —— 而本项目
         * `ui → data` 是唯一允许的方向（`data/` 与 `di/` 至今零 `ui/` import）。
         */
        const val EXTRA_TAB = "com.nekotoon.app.extra.TAB"
    }
}

/**
 * 通知**发得出去吗**。唯一判据，别在别处再写一遍。
 *
 * ⚠️ 三件事都要看：
 * - `POST_NOTIFICATIONS`（API 33+ 的运行时权限。没授权时 `notify` 是**静默丢弃**，不抛错）
 * - `areNotificationsEnabled()` —— 用户可以整个关掉本应用的通知
 * - 渠道 importance —— 用户可以**只关掉 `download` 这一条渠道**，那时上面两样都还是好的
 *
 * 只看权限的话，用户关掉渠道之后我们会一直以为发得出去，而通知栏里什么都没有。
 */
internal fun notificationsAllowed(context: Context): Boolean {
    if (needsNotificationAsk(context)) return false
    val manager = NotificationManagerCompat.from(context)
    if (!manager.areNotificationsEnabled()) return false
    // 渠道还没建时是 `null` —— 那时它不可能是「被关掉」，放行。
    return manager.getNotificationChannel(DOWNLOAD_CHANNEL_ID)?.importance != NotificationManager.IMPORTANCE_NONE
}

/**
 * 「还能不能问」。
 *
 * ⚠️ **刻意不持久化「问过了」标记**：未授予时无条件 `launch()` ——
 * 「从没问过」（系统自己弹框）和「已被永久拒绝」（系统不弹、回调立刻以 `false` 返回）
 * 用同一段代码覆盖，不需要额外状态。同 `reader-page-export.md` 记的
 * 「拒绝后不记持久化标记，下次照系统默认再弹」。
 */
internal fun needsNotificationAsk(context: Context): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
        PackageManager.PERMISSION_GRANTED

/** 去系统设置里给本应用开通知。写法同 `ApkInstaller.openInstallPermissionSettings`。 */
internal fun openNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}
