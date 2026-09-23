package com.nekotoon.app.data.prefs

import kotlinx.serialization.json.Json

/**
 * 搜索历史保留条数。只有三档固定值，**不给自由输入** —— 改小这一档会立刻删掉超出的记录，
 * 不该让用户随手敲一个数就把历史裁没了。
 */
enum class SearchHistoryLimit(val count: Int, val label: String) {
    N20(20, "20 条"),
    N30(30, "30 条"),
    N50(50, "50 条"),
    ;

    companion object {
        /** 默认档。改它等于改所有没动过这一项的设备的行为。 */
        val DEFAULT = N20
    }
}

/** [SearchHistoryLimit] 的字符串还原。读不回来一律落 [SearchHistoryLimit.DEFAULT]。 */
internal fun parseSearchHistoryLimit(raw: String?): SearchHistoryLimit =
    SearchHistoryLimit.entries.firstOrNull { it.name == raw } ?: SearchHistoryLimit.DEFAULT

/**
 * 调小保留档位时裁掉超出的部分。裁的是列表**尾部** —— index 0 最新，
 * 要丢掉的是最早搜过的那些。写成 `takeLast` 就是把刚搜过的词全删了。
 */
internal fun trimSearchHistory(old: List<String>, cap: Int): List<String> = old.take(cap)

/**
 * 把 [term] 前插进历史，去重，截到 [cap] 条。
 *
 * ⚠️ **顺序就是新旧**（index 0 最新），这里绝不能出现 `sorted()` ——
 * 一排序历史就退化成字典序，用户再也找不到刚搜过的那个词。
 *
 * 去重按**精确匹配**（trim 后全等），不做 `ignoreCase`：`kw` 是按原样发给
 * 服务端的，`NTR` 和 `ntr` 在用户眼里可能就是两条不同的词。要改成忽略大小写
 * 是一行，但默认选可预测的那个。
 *
 * 抽成顶层纯函数是为了能在 JVM 上单测 —— [SettingsStore] 需要 `Context`，
 * 而本工程没有 Robolectric。
 */
internal fun mergeSearchHistory(
    old: List<String>,
    term: String,
    cap: Int = SearchHistoryLimit.DEFAULT.count,
): List<String> {
    val trimmed = term.trim()
    if (trimmed.isEmpty()) return old
    return (listOf(trimmed) + old.filterNot { it == trimmed }).take(cap)
}

/** 长按单条删除。删不存在的词是**安全的 no-op**，不抛异常。 */
internal fun removeFromSearchHistory(old: List<String>, term: String): List<String> =
    old.filterNot { it == term }

/**
 * 历史落盘的编码 / 解码。**存的是 JSON 数组**，不是逗号拼接 ——
 * 搜索词里带逗号是常态（「護士, 制服」），拼接再 split 会把一条撕成两条。
 *
 * 解码失败（历史格式变过 / 文件损坏）**退回空列表**，不让一条坏记录把搜索页打挂。
 */
internal fun encodeSearchHistory(json: Json, history: List<String>): String =
    json.encodeToString(history)

internal fun decodeSearchHistory(json: Json, raw: String?): List<String> =
    raw?.let { runCatching { json.decodeFromString<List<String>>(it) }.getOrNull() }.orEmpty()
