package com.wnacgreader.app.ui.common

import com.wnacgreader.app.data.db.DownloadEntity
import com.wnacgreader.app.data.db.DownloadStatus

/**
 * 下载条目的一行状态文案。
 *
 * 下载页和书架「已缓存」tab 共用 —— 同一本书在两个页面说成两样，用户就该怀疑
 * 它们是不是同一件事了。
 *
 * `PAUSED` 有两种来源：刚加入队列还没开始、和跑到一半被停下来。**对用户是同一句话**
 * （「等待下载」）—— 「已加入队列」和「已暂停」的区别只对实现有意义。
 */
internal fun DownloadEntity.statusText(): String = when (status) {
    DownloadStatus.QUEUED -> "排队中"
    DownloadStatus.RUNNING -> "下载中 $doneCount / $pageCount"
    DownloadStatus.PAUSED ->
        if (doneCount > 0) "等待下载 · 已下 $doneCount / $pageCount" else "等待下载"
    DownloadStatus.DONE -> "已完成 · $pageCount 页"
    DownloadStatus.FAILED -> "失败：${error ?: "未知原因"}"
    // 历史遗留状态，新代码不再产生，但老数据里还有
    DownloadStatus.CANCELLED -> "已取消"
}

internal fun formatBytes(bytes: Long): String = when {
    bytes >= 1L shl 30 -> "%.2f GB".format(bytes.toDouble() / (1L shl 30))
    bytes >= 1L shl 20 -> "%.1f MB".format(bytes.toDouble() / (1L shl 20))
    bytes >= 1L shl 10 -> "%.0f KB".format(bytes.toDouble() / (1L shl 10))
    else -> "$bytes B"
}
