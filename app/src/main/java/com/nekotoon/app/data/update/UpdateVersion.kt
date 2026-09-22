package com.nekotoon.app.data.update

import java.time.Instant
import java.time.ZoneId

/**
 * 版本号比较。纯函数，所以能在 JVM 单测里钉住（见 `UpdateVersionTest`）。
 *
 * ## 为什么要自己写
 *
 * 两边形态不同：本机的 `versionName` 是 `0.1.0`（`app/build.gradle.kts` 里的字面量），
 * 而 release 的 `tag_name` 习惯上带 `v`（`v0.2.0`）。**不能拿字符串比** ——
 * `"0.10.0" < "0.9.0"` 在字典序下成立，但版本号上显然不成立。
 *
 * ## 规则
 *
 * - 剥掉 `v` / `V` 前缀，按 `.` 拆成若干段。
 * - 每段**只取开头连续的数字**（`0.2.0-beta1` 的第三段算 0）。
 * - 段数不等时，缺的补 0（`0.2` 与 `0.2.0` 相等）。
 *
 * 返回值是**标准 `compareTo` 语义**：正数表示 [local] 更大，负数表示 [remote] 更大。
 * 「有没有新版」不要直接拿它判方向，用 [isNewerVersion]。
 */
fun compareVersions(local: String, remote: String): Int {
    val a = segments(local)
    val b = segments(remote)
    for (i in 0 until maxOf(a.size, b.size)) {
        val x = a.getOrElse(i) { 0 }
        val y = b.getOrElse(i) { 0 }
        if (x != y) return x.compareTo(y)
    }
    return 0
}

/**
 * [remote] 是否比 [local] 新，即「要不要提示更新」。
 *
 * ⚠️ 它与 [compareVersions] **方向相反**，别把两者当成一回事：那边正数表示第一个参数大，
 * 这边 true 表示**第二个参数**大。写成一个函数是为了不要再有人在调用点上判错方向。
 */
fun isNewerVersion(local: String, remote: String): Boolean = compareVersions(local, remote) < 0

/**
 * 「今日不再提醒」的截止时刻：**本地当天的次日零点**。
 *
 * ⚠️ 用「当天结束」而不是「此刻 + 24h」——按钮上写的是「今日」，那就该在今晚翻篇，
 * 而不是整整压一天。显式传 [zone] 是为了单测能钉死它（拿 `systemDefault()` 当默认值的话，
 * 测试结果会跟着跑测机器的时区变）。
 */
fun endOfLocalDay(now: Long, zone: ZoneId): Long =
    Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        .plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

private fun segments(version: String): List<Int> =
    version.trim()
        .removePrefix("v")
        .removePrefix("V")
        // 预发布后缀不参与比较：0.2.0-rc1 与 0.2.0 视作同一版，宁可提示也不漏掉
        .substringBefore('-')
        .substringBefore('+')
        .split('.')
        .map { part -> part.takeWhile { it in '0'..'9' }.toIntOrNull() ?: 0 }
