package com.wnacgreader.app.data.prefs

import kotlinx.serialization.json.Json

/** 搜索历史最多保留条数。 */
internal const val SEARCH_HISTORY_CAP = 20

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
    cap: Int = SEARCH_HISTORY_CAP,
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
