package com.wnacgreader.app.ui.common

/**
 * 标题是否命中搜索词。
 *
 * 纯函数，所以能在 JVM 单测里钉住（见 `TitleFilterTest`）。
 *
 * ## 规则
 *
 * - **空串或全空白 = 不过滤**，全部命中。让「没有条件」只有一种表示，
 *   调用方不用同时处理 `null` 和 `""` 两套（`AlbumList.metaOf` 那条契约就是这么
 *   被写歪过一次的，见 `grid-list-toggle.md`）。
 * - **大小写不敏感**。中文标题用不上，但标题里混着英文／罗马音的情况不少。
 * - **子串匹配**，不是前缀。书名里的人名、社团名常常在后面。
 *
 * ⚠️ 用 `contains(ignoreCase = true)` 而不是先 `lowercase()` 再比 ——
 * 后者会给每次比较都新建两个字符串，而这是**每一行每一次组合**都要跑的。
 */
fun titleMatches(title: String, query: String): Boolean {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return true
    return title.contains(trimmed, ignoreCase = true)
}
