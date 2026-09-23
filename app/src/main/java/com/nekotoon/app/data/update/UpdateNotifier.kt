package com.nekotoon.app.data.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.nekotoon.app.R
import com.nekotoon.app.data.download.DOWNLOAD_CHANNEL_ID
import com.nekotoon.app.data.download.ensureDownloadChannel
import com.nekotoon.app.data.download.notificationsAllowed
import com.nekotoon.app.data.repo.ReleaseInfo
import java.io.File

/** 进行中的那条。与「已下载」分开两个 id —— 冷启动只撤前者。 */
private const val PROGRESS_ID = 2
private const val READY_ID = 3

private const val REQ_OPEN = 10
private const val REQ_CANCEL = 11
private const val REQ_INSTALL = 12

/**
 * 更新下载的通知。形制照抄 [com.nekotoon.app.data.download.DownloadNotifier]，
 * 共用同一条渠道（理由见 [DOWNLOAD_CHANNEL_ID]）。
 *
 * ⚠️ **不放 `largeIcon`、不 import Coil** —— 那会把封面亮到通知栏和锁屏上，
 * 绕开工作场合模式，而 `WorkSafeGuardTest` 扫不到（它只认 `AsyncImage`）。
 * 这里显示的是版本号，本来就不是敏感信息，**不要**给它注入 `maskedTitle`。
 */
class UpdateNotifier(private val context: Context) {

    private var channelReady = false

    /** 下载中。常驻 + 进度条 + 一枚「取消」。 */
    fun progress(info: ReleaseInfo, progress: Float) {
        if (!notificationsAllowed(context)) return
        ensureChannel()

        val builder = NotificationCompat.Builder(context, DOWNLOAD_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle("正在下载 NekoToon ${info.version}")
            .setContentText(if (progress < 0f) "正在下载…" else "正在下载 ${(progress * 100).toInt()}%")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setAutoCancel(false)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setContentIntent(openSheetIntent())
            .addAction(0, "取消", cancelIntent())

        // 服务器没给长度时画一条转圈的不确定进度条，别挂一条停住的实心条
        if (progress < 0f) {
            builder.setProgress(0, 0, true)
        } else {
            builder.setProgress(100, (progress * 100).toInt().coerceIn(0, 100), false)
        }

        post(PROGRESS_ID, builder)
    }

    /**
     * 已下载、等安装。
     *
     * ⚠️ **点它拉安装器，而不是下载完自己 `startActivity`** —— 那时 App 多半在后台，
     * 而后台启动 Activity 会被系统静默挡掉。走通知就是那条豁免路径。
     */
    fun ready(info: ReleaseInfo, file: File) {
        if (!notificationsAllowed(context)) return
        ensureChannel()

        val builder = NotificationCompat.Builder(context, DOWNLOAD_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle("NekoToon ${info.version} 已下载")
            .setContentText("点此安装")
            .setOngoing(false)
            .setAutoCancel(true)
            .setSilent(true)
            .setShowWhen(false)
            .setContentIntent(installIntent(file))

        post(READY_ID, builder)
    }

    /** 撤掉「进行中」。取消 / 失败 / 冷启动护栏都走它。 */
    fun clearProgress() {
        runCatching { NotificationManagerCompat.from(context).cancel(PROGRESS_ID) }
    }

    /** 撤掉「已下载」。安装器已经拉起来之后调。 */
    fun clearReady() {
        runCatching { NotificationManagerCompat.from(context).cancel(READY_ID) }
    }

    private fun post(id: Int, builder: NotificationCompat.Builder) {
        runCatching { NotificationManagerCompat.from(context).notify(id, builder.build()) }
    }

    private fun ensureChannel() {
        if (channelReady) return
        ensureDownloadChannel(context)
        channelReady = true
    }

    /**
     * 点进行中那条 → 打开 App 并把更新弹层重新调出来。
     *
     * ⚠️ extra 的契约声明在**产出这一侧**（同 `DownloadNotifier.EXTRA_TAB`），
     * `MainActivity` 读它 —— 反过来会让 `data/` 认识 `MainActivity`。
     */
    private fun openSheetIntent(): PendingIntent? {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: return null
        intent.addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP,
        )
        intent.putExtra(EXTRA_UPDATE_SHEET, true)
        return PendingIntent.getActivity(
            context,
            REQ_OPEN,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /**
     * ⚠️ 用**字符串 action + `setPackage`** 而不是 `Intent(context, Receiver::class.java)`：
     * 后者会让 `data/` 认识根包里的 receiver 类。代价是这条字符串在
     * `AndroidManifest.xml` 里还有一份，改的时候两处一起改。
     */
    private fun cancelIntent(): PendingIntent = PendingIntent.getBroadcast(
        context,
        REQ_CANCEL,
        Intent(ACTION_CANCEL).setPackage(context.packageName),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun installIntent(file: File): PendingIntent = PendingIntent.getActivity(
        context,
        REQ_INSTALL,
        ApkInstaller.installIntent(context, file),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        /** 点「进行中」通知 → 重新打开更新弹层。见 [openSheetIntent]。 */
        const val EXTRA_UPDATE_SHEET = "com.nekotoon.app.extra.UPDATE_SHEET"

        /** 通知栏那枚「取消」。与 manifest 里的 `<action>` 必须一致。 */
        const val ACTION_CANCEL = "com.nekotoon.app.action.CANCEL_UPDATE"
    }
}
