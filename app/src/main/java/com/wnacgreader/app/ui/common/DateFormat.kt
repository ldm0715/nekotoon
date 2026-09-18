package com.wnacgreader.app.ui.common

import java.time.Instant
import java.time.ZoneId

/**
 * 时间戳 → `2024-09-17`。
 *
 * 用法和 `DownloadFormat.formatBytes` 一样：**纯函数**，时区是参数不是全局状态，
 * 所以能在 JVM 单测里对着固定时区跑（见 `DateFormatTest`）。
 *
 * ## 为什么不用相对时间（「3 天前」）
 *
 * 相对时间确实更短、更适合「多久以前」这种模糊回忆，但书架的收藏列表会横跨几个月，
 * 到时候满屏的「2 个月前 / 3 个月前 / 2 个月前」既分不出先后也没有信息量 ——
 * 还不如一开始就给日期。
 *
 * ## 为什么格式和 `AlbumBrief.time` 一致
 *
 * 浏览 / 排行页元信息行里那个上传日期就是这个格式（`📅 2024-09-17`）。
 * 同一个应用里两处日期长得不一样，用户会以为它们不是一回事。
 *
 * ⚠️ 用 `LocalDate.toString()`（ISO-8601）而不是 `SimpleDateFormat` ——
 * 后者要显式给 `Locale`，不给就跟着系统走，在某些地区会输出佛历 / 民国纪年，
 * 那不是我们想要的（也不该由系统的区域设置决定）。
 */
fun formatDate(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate().toString()
