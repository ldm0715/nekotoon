package com.nekotoon.app.ui.search

/**
 * 站点查询语法里的一枚记号。搜索页输入框下面那排快捷插入键就是这些。
 *
 * 语法本身由**站点**解析，这里只负责把字拼进去 —— `SearchViewModel.search()` 对串
 * 只做一次 `trim`，`BrowseRepo.search` 原样塞进 `kw`，编码由 OkHttp 完成。
 */
internal enum class QueryToken(
    /**
     * 键上显示的字，**带上它的作用**（`tags: 标签`）。
     *
     * ⚠️ 作用写在键上而不是另起一段说明：那两半隔着半屏，用户得来回对。
     */
    val label: String,
    /** 插进串里的字。和 [label] 是两件事 —— 后者带说明，不参与拼装。 */
    val insert: String,
    /**
     * 成对记号的收尾（`(` 对 `)`）。`null` = 不成对。
     *
     * ⚠️ 成对和「前缀」（`tags:` 那种）的差别在**没选中**的时候：成对要落一对空的、
     * 光标进中间，前缀只插记号本身。
     */
    val closing: String? = null,
    /**
     * 插在选区**之后**、选中内容不动。`false` = 替换选区（前缀式与成对式都把选中的包起来）。
     *
     * ⚠️ 分隔符（空格、`OR`）走这一支：把你选中的东西换掉才是意外。
     */
    val afterSelection: Boolean = false,
    /** 两侧各补一个空格（只有 `OR` 这种连接词要 —— 它必须是独立一段）。 */
    val spaced: Boolean = false,
) {
    SPACE(label = "空格 且", insert = " ", afterSelection = true),
    EXCLUDE(label = "- 排除", insert = "-"),
    OR(label = "OR 或", insert = "OR", afterSelection = true, spaced = true),
    PAREN(label = "( ) 分组", insert = "(", closing = ")"),
    QUOTE(label = "\" \" 严格", insert = "\"", closing = "\""),
    TAGS(label = "tags: 标签", insert = "tags:"),
    TITLE(label = "title: 标题", insert = "title:"),
    UID(label = "uid: 作者", insert = "uid:"),
}

/** 一次插入的结果：新的串，以及光标该落在哪。 */
internal data class QueryEdit(val text: String, val cursor: Int)

/**
 * 把一枚记号插进查询串。
 *
 * [selStart] / [selEnd] 是当前选区，无选中时两者相等。越界的值会被夹回串长以内。
 *
 * ⚠️ **不智能补空格**（除了 [QueryToken.joining] 那种语法本身要求的）。「要不要空格」
 * 取决于用户写到哪儿了，猜错比不猜更烦。
 */
internal fun insertQueryToken(
    text: String,
    selStart: Int,
    selEnd: Int,
    token: QueryToken,
): QueryEdit {
    val start = selStart.coerceIn(0, text.length)
    val end = selEnd.coerceIn(start, text.length)
    val selected = text.substring(start, end)

    // 分隔符：插在选区之后，选中内容原样留着
    if (token.afterSelection) {
        val pad = if (token.spaced) " " else ""
        val insert = "$pad${token.insert}$pad"
        return QueryEdit(
            text = text.substring(0, end) + insert + text.substring(end),
            cursor = end + insert.length,
        )
    }

    val closing = token.closing
    val insert = when {
        // 成对 + 有选中：包起来
        closing != null && selected.isNotEmpty() -> token.insert + selected + closing
        // 成对 + 没选中：落一对空的（光标下面单独算，要落在中间）
        closing != null -> token.insert + closing
        // 前缀：有选中就包在后面，没有就只插记号
        else -> token.insert + selected
    }
    // 落空对子时光标进中间，其余都停在插入内容之后
    val cursor = if (closing != null && selected.isEmpty()) {
        start + token.insert.length
    } else {
        start + insert.length
    }
    return QueryEdit(
        text = text.substring(0, start) + insert + text.substring(end),
        cursor = cursor,
    )
}
