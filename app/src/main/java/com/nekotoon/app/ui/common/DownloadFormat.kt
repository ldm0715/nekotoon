package com.nekotoon.app.ui.common

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.Downloading
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.ui.graphics.vector.ImageVector
import com.nekotoon.app.data.db.DownloadEntity
import com.nekotoon.app.data.db.DownloadStatus

/**
 * 下载条目的一行状态文案。
 *
 * **只有下载页在用**（书架「已缓存」那一列的副标题走 `CachedTab.cachedSubtitle`，
 * 那里说的是「多少页 / 占多大」而不是「下到哪一步了」）。
 *
 * `PAUSED` 有两种来源：刚加入队列还没开始、和跑到一半被停下来。**对用户是同一句话**
 * （「等待下载」）—— 「已加入队列」和「已暂停」的区别只对实现有意义。
 */
internal val DownloadEntity.savingAi: Boolean
    get() = status == DownloadStatus.RUNNING && pageCount > 0 && doneCount >= pageCount && version?.includesAi == true

internal fun DownloadEntity.statusText(): String = when (status) {
    DownloadStatus.QUEUED -> "排队中"
    DownloadStatus.RUNNING -> if (savingAi) "正在保存 AI 版本" else "下载中 $doneCount / $pageCount"
    DownloadStatus.PAUSED ->
        if (doneCount > 0) "等待下载 · 已下 $doneCount / $pageCount" else "等待下载"
    DownloadStatus.DONE -> "已完成 · $pageCount 页"
    DownloadStatus.FAILED -> "失败：${error ?: "未知原因"}"
    // 历史遗留状态，新代码不再产生，但老数据里还有
    DownloadStatus.CANCELLED -> "已取消"
} + (version?.let { " · ${it.label()}" } ?: "")

/**
 * 状态前面那个图标。**必须和 [statusText] 一一对应** —— 两处都改才算改完。
 *
 * 「等待」和「下载中」用的是两个一眼能分开的图形（沙漏 / 向下箭头）：
 * 只靠文字的话，「排队中」「等待下载」「下载中」三个词扫过去是一片，
 * 而这一页最常见的动作恰恰是「扫一眼看哪本在跑」。
 */
internal fun DownloadEntity.statusIcon(): ImageVector = when (status) {
    DownloadStatus.QUEUED -> Icons.Outlined.HourglassEmpty
    DownloadStatus.RUNNING -> Icons.Outlined.Downloading
    DownloadStatus.PAUSED -> Icons.Outlined.Schedule
    DownloadStatus.DONE -> Icons.Outlined.CheckCircleOutline
    DownloadStatus.FAILED -> Icons.Outlined.ErrorOutline
    DownloadStatus.CANCELLED -> Icons.Outlined.Cancel
}

/** 预估每页的字节数。**只有 `AlbumActions` 的体积确认框和这里两处在用**，改一起改。 */
private const val BYTES_PER_PAGE = 512L * 1024

/** 按页数估算整本大小。495 页的样本实测约 280MB，这里取 0.5 MB/页 凑整。 */
internal fun estimatedBytes(pageCount: Int): Long = pageCount * BYTES_PER_PAGE

/**
 * 这一行显示的体积。
 *
 * - **已经下过东西** → 报**真实落盘字节**（不带前缀）。
 * - **一页都还没下**（刚入队）→ 报**估算值**，缀一个 `≈`。
 *
 * 不这么分的话，刚入队那一行的「0 B」既没用又容易读成「坏了」，
 * 而给正在下的条目报估算值又会让用户以为磁盘上已经有那么多了 ——
 * **带不带 `≈`，是这个字段唯一能区分这两种含义的手段**。
 *
 * ⚠️ 前缀从「约」改成 `≈`（2026-09-21）：这个值现在压在**封面左下角**的小胶囊里
 * （见 `CachedTab` / `DownloadsScreen` 的 `bottomStartText`），100dp 的缩略图上
 * 每个 dp 都要省 —— 一个 CJK 字 + 空格换成单个符号，少约 10dp。
 */
internal fun DownloadEntity.sizeText(): String =
    if (bytes > 0) formatBytes(bytes) else "≈${formatBytes(estimatedBytes(pageCount))}"

/**
 * 体积的显示格式：`1.23G` / `125.0M` / `512K`。
 *
 * ⚠️ **单位不带 `B`**（2026-09-21 由用户提出）：这个值现在会压在
 * **100dp 缩略图左下角**的小胶囊里（`CachedTab` / `DownloadsScreen` 的 `bottomStartText`），
 * 每个 dp 都要省；而「125M」在中文界面里本来就是通行写法，不会读成别的意思。
 *
 * ⚠️ 不到 1K 那一档仍然写作 `125 B`：那里是**裸数字**，去掉 B 就变成一个没有单位的数了。
 * 这一档在实践中只会出现在「缓存为 0」这类真实小值上，不是估算路径
 * （估算值最小也有 0.5 MB 一页）。
 */
internal fun formatBytes(bytes: Long): String = when {
    bytes >= 1L shl 30 -> "%.2fG".format(bytes.toDouble() / (1L shl 30))
    bytes >= 1L shl 20 -> "%.1fM".format(bytes.toDouble() / (1L shl 20))
    bytes >= 1L shl 10 -> "%.0fK".format(bytes.toDouble() / (1L shl 10))
    else -> "$bytes B"
}
