package com.nekotoon.app.ui.common

/**
 * 编号查询的纯函数，站内搜索页与书架共用 —— 两处必须是同一套语法。
 *
 * 编号最多几位 —— 与站内/APK 里的 `^wnacg(\d{1,9})$` 一致。
 */
private const val ID_DIGITS_MAX = 9

private const val ID_PREFIX = "wnacg"

/**
 * 输入是否进入「编号直达」模式：**`#` 开头**。
 *
 * 不带 `#` 的纯数字**不算** —— 那是普通关键词（搜「123」是标题匹配，不该被抢走）。
 */
internal fun isIdQuery(input: String): Boolean = input.trimStart().startsWith("#")

/**
 * 取 `#` 模式下的作品编号。`#385414` 与 `#wnacg385414`（站内「編號」的形态）都认。
 *
 * 不是 `#` 模式、或格式不对 → null。两者靠 [isIdQuery] 区分：
 * 前者是普通关键词，**该按关键词处理**；后者是格式错的编号，调用方各自决定怎么提示
 * （搜索页给一句「格式不对」，书架那边直接归入「没搜到」）。
 *
 * 前缀只认小写，不做大小写放宽 —— 站内就写 `wnacg{aid}`，没有第二种形态。
 */
internal fun parseIdQuery(input: String): Long? {
    if (!isIdQuery(input)) return null

    val body = input.trim().removePrefix("#").trim()
    val digits = body.removePrefix(ID_PREFIX).trim()

    // 不用 `Char.isDigit()`：它把阿拉伯-印度数字之类的也算数
    if (digits.isEmpty() || digits.length > ID_DIGITS_MAX) return null
    if (digits.any { it !in '0'..'9' }) return null

    // 没有 0 号作品，`#0` / `#000` 都是废输入
    return digits.toLongOrNull()?.takeIf { it > 0L }
}
