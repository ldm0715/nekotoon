package com.nekotoon.app.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.cardContainer
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.parser.CancellationToken
import org.intellij.markdown.ast.getTextInNode
import org.intellij.markdown.flavours.commonmark.CommonMarkFlavourDescriptor
import org.intellij.markdown.parser.MarkdownParser

/**
 * 更新说明（GitHub release body 就是 Markdown）的解析与渲染。
 *
 * ## 为什么只引解析器
 *
 * 成套的 Compose Markdown 渲染库（`multiplatform-markdown-renderer`、`compose-richtext`）
 * 自带一套字号与块级排版，而 `.claude/rules/ui-design.md` 规定 `AppTypography` 是
 * **全 App 唯一的字号来源** —— 用它们就得把每个字段映射回本项目 token，净代码并不更少。
 * 这里只引 `org.jetbrains:markdown`（纯解析器，零 Compose / Material 依赖），
 * AST 由下面这点代码自己画。
 *
 * ## 两层：解析是纯函数，渲染是薄壳
 *
 * [markdownBlocks] 不依赖任何 Compose 运行时类型（[MdBlock] / [MdSpan] 都是普通 data class），
 * 所以能在 JVM 单测里钉住（见 `MarkdownBlocksTest`）。[MarkdownBody] 只做「块 → 组合件」。
 *
 * ## 只认 release notes 用得上的那几种语法
 *
 * 标题 / 段落 / 有序与无序列表 / 围栏代码 / 引用 / 分隔线，行内只认粗体、斜体、
 * 行内码、链接。**没见过的节点当普通文本吐出来，绝不抛异常** —— release notes 里
 * 冒出一个我们没覆盖的语法，代价应该是「那一段没样式」，不是「更新弹层崩了」。
 */

/** 行内片段。样式用布尔叠加而不是枚举，因为「粗体里嵌行内码」这种嵌套真实存在。 */
data class MdSpan(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val code: Boolean = false,
    val url: String? = null,
)

sealed interface MdBlock {
    /** [level] 1~6，来自 `#` 的个数。 */
    data class Heading(val level: Int, val spans: List<MdSpan>) : MdBlock
    data class Para(val spans: List<MdSpan>) : MdBlock
    data class Bullet(val items: List<List<MdSpan>>) : MdBlock
    data class Ordered(val items: List<List<MdSpan>>) : MdBlock
    /** 围栏代码与缩进代码块。整块原样，不做行内解析。 */
    data class Code(val text: String) : MdBlock
    data class Quote(val spans: List<MdSpan>) : MdBlock
    data object Rule : MdBlock
}

/**
 * 块里的纯文本，丢掉全部行内样式。
 *
 * 给「这一块讲的是什么」这类判断用（见 `releaseNotesBlocks` 掐头去尾那两处），
 * **不要拿它去渲染** —— 那等于把粗体、链接全扔了。
 */
fun MdBlock.plainText(): String = when (this) {
    is MdBlock.Heading -> spans.joinToString("") { it.text }
    is MdBlock.Para -> spans.joinToString("") { it.text }
    is MdBlock.Quote -> spans.joinToString("") { it.text }
    is MdBlock.Code -> text
    is MdBlock.Bullet -> items.joinToString("\n") { item -> item.joinToString("") { it.text } }
    is MdBlock.Ordered -> items.joinToString("\n") { item -> item.joinToString("") { it.text } }
    MdBlock.Rule -> ""
}

private val FLAVOUR = CommonMarkFlavourDescriptor()

/** 解析成块列表。[src] 为空白时返回空列表（调用方据此整块不渲染）。 */
fun markdownBlocks(src: String): List<MdBlock> {
    if (src.isBlank()) return emptyList()
    val tree = runCatching {
        MarkdownParser(FLAVOUR, cancellationToken = CancellationToken.NonCancellable)
            .buildMarkdownTreeFromString(src as CharSequence)
    }
        .getOrNull()
        // 解析器自己挂了（畸形输入）也要给出内容，而不是一片空白
        ?: return listOf(MdBlock.Para(listOf(MdSpan(src))))
    return tree.children.mapNotNull { block(it, src) }
}

private fun block(node: ASTNode, src: String): MdBlock? = when (node.type) {
    // ⚠️ 标题在 AST 里按级分成 ATX_1…ATX_6 六个类型，没有统一的 ATX_HEADING。
    // 级别从 `#` 那一串 token 的长度数出来，比再写一张六项的对照表稳。
    MarkdownElementTypes.ATX_1, MarkdownElementTypes.ATX_2, MarkdownElementTypes.ATX_3,
    MarkdownElementTypes.ATX_4, MarkdownElementTypes.ATX_5, MarkdownElementTypes.ATX_6,
    -> MdBlock.Heading(
        atxLevel(node, src),
        inlineOf(child(node, MarkdownTokenTypes.ATX_CONTENT) ?: node, src).trimmed(),
    )

    MarkdownElementTypes.SETEXT_1 -> MdBlock.Heading(1, inlineOf(child(node, MarkdownTokenTypes.SETEXT_CONTENT) ?: node, src).trimmed())
    MarkdownElementTypes.SETEXT_2 -> MdBlock.Heading(2, inlineOf(child(node, MarkdownTokenTypes.SETEXT_CONTENT) ?: node, src).trimmed())
    MarkdownElementTypes.PARAGRAPH -> MdBlock.Para(inlineOf(node, src))
    MarkdownElementTypes.UNORDERED_LIST -> MdBlock.Bullet(listItems(node, src))
    MarkdownElementTypes.ORDERED_LIST -> MdBlock.Ordered(listItems(node, src))
    MarkdownElementTypes.CODE_FENCE -> MdBlock.Code(codeText(node, src))
    MarkdownElementTypes.CODE_BLOCK -> MdBlock.Code(node.getTextInNode(src).toString().trimEnd())
    MarkdownElementTypes.BLOCK_QUOTE -> MdBlock.Quote(inlineOf(node, src))
    // 分隔线是个 token 而不是 element（MarkdownTokenTypes 里那份）
    MarkdownTokenTypes.HORIZONTAL_RULE -> MdBlock.Rule
    // 链接定义（`[x]: url`）、HTML 块这些不渲染 —— 它们本来就不是给读者看的
    MarkdownElementTypes.LINK_DEFINITION, MarkdownElementTypes.HTML_BLOCK -> null
    else -> null
}

/** `#` 的个数。取不到时按 1 算，别让畸形标题把整块吞掉。 */
private fun atxLevel(node: ASTNode, src: String): Int =
    node.children.firstOrNull { it.type == MarkdownTokenTypes.ATX_HEADER }
        ?.getTextInNode(src)?.length?.coerceIn(1, 6) ?: 1

/**
 * 列表项。
 *
 * ⚠️ 只取每项里的**第一个段落**，嵌套的子列表会被丢掉 —— release notes 里的
 * 二级列表极罕见，而支持它要引入缩进层级与递归深度，不值。丢掉的只是排版，
 * 文字仍在父项里。
 */
private fun listItems(node: ASTNode, src: String): List<List<MdSpan>> =
    node.children.filter { it.type == MarkdownElementTypes.LIST_ITEM }
        .map { item ->
            val para = item.children.firstOrNull { it.type == MarkdownElementTypes.PARAGRAPH }
            inlineOf(para ?: item, src)
        }

/**
 * 围栏代码的正文（不含 ``` 那一对）。
 *
 * ⚠️ `CODE_FENCE_CONTENT` 是**每行一个** token，中间夹着 `EOL` —— 不是一整块。
 * 所以这里不收集子节点，而是把整块文本按行切、掐头去尾：
 * 首行是 ```lang，末行是 ```（未闭合的围栏没有末行，那就只掐头）。
 */
private fun codeText(node: ASTNode, src: String): String {
    val lines = node.getTextInNode(src).toString().lines()
    val closed = lines.size >= 2 && lines.last().trimStart().let {
        it.startsWith("```") || it.startsWith("~~~")
    }
    val body = if (closed) lines.subList(1, lines.size - 1) else lines.drop(1)
    return body.joinToString("\n").trimEnd()
}

/**
 * 去掉首尾空白片段。
 *
 * ⚠️ ATX 标题的内容里**含 `#` 后面那个空格**（`# 一级` 的 `ATX_CONTENT` 是 `" 一级"`），
 * 不掐掉的话每个标题都会多出一个前导空格。
 */
private fun List<MdSpan>.trimmed(): List<MdSpan> {
    if (isEmpty()) return this
    if (size == 1) return listOf(first().copy(text = first().text.trim())).filter { it.text.isNotEmpty() }
    return mapIndexed { i, span ->
        when (i) {
            0 -> span.copy(text = span.text.trimStart())
            lastIndex -> span.copy(text = span.text.trimEnd())
            else -> span
        }
    }.filter { it.text.isNotEmpty() }
}

private fun child(node: ASTNode, type: org.intellij.markdown.IElementType): ASTNode? =
    node.children.firstOrNull { it.type == type }

// ---------- 行内 ----------

/**
 * 把一个节点下的行内内容拼成片段列表。
 *
 * 只对 [MarkdownTokenTypes.TEXT] / `WHITE_SPACE` / `EOL` 吐字 —— 其它叶子
 * （`**`、`` ` ``、`[`、`](`…）都是标记本身，跳过即可。这一条同时兜住了
 * 「未知语法」：它的标记不会被当成正文，而它的文字仍是 `TEXT`，照常出来。
 */
private fun inlineOf(
    node: ASTNode,
    src: String,
    bold: Boolean = false,
    italic: Boolean = false,
    code: Boolean = false,
    url: String? = null,
): List<MdSpan> {
    if (node.children.isEmpty()) {
        return when (node.type) {
            MarkdownTokenTypes.TEXT, MarkdownTokenTypes.WHITE_SPACE, MarkdownTokenTypes.CODE_LINE ->
                listOf(MdSpan(node.getTextInNode(src).toString(), bold, italic, code, url))

            // 软换行在块里就是空格；硬换行（行尾两空格）这里不区分，同软换行
            MarkdownTokenTypes.EOL -> listOf(MdSpan(" ", bold, italic, code, url))
            else -> emptyList()
        }
    }

    return when (node.type) {
        MarkdownElementTypes.STRONG -> node.children.flatMap { inlineOf(it, src, true, italic, code, url) }
        MarkdownElementTypes.EMPH -> node.children.flatMap { inlineOf(it, src, bold, true, code, url) }
        MarkdownElementTypes.CODE_SPAN -> node.children.flatMap { inlineOf(it, src, bold, italic, true, url) }
        // ⚠️ 链接的 `(` `)` 是 LINK_DESTINATION 的**兄弟**节点，不在它里面 ——
        // 所以地址直接取那个节点的原文，不要去剥括号（`LINK_DESTINATION` 的文本
        // 就是 `https://x` 本身）。它和 `LINK_TITLE` 都**不能吐成正文**，
        // 否则链接后面会跟出一串网址。
        MarkdownElementTypes.INLINE_LINK, MarkdownElementTypes.FULL_REFERENCE_LINK,
        MarkdownElementTypes.SHORT_REFERENCE_LINK,
        -> {
            val dest = node.children.firstOrNull { it.type == MarkdownElementTypes.LINK_DESTINATION }
                ?.getTextInNode(src)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            node.children.flatMap { sub ->
                when (sub.type) {
                    MarkdownElementTypes.LINK_TEXT -> inlineOf(sub, src, bold, italic, code, dest ?: url)
                    MarkdownElementTypes.LINK_DESTINATION, MarkdownElementTypes.LINK_TITLE,
                    MarkdownElementTypes.LINK_LABEL,
                    -> emptyList()

                    else -> inlineOf(sub, src, bold, italic, code, url)
                }
            }
        }

        // 图片只剩 alt 文字能显示
        MarkdownElementTypes.IMAGE -> node.children
            .filter { it.type == MarkdownElementTypes.LINK_TEXT }
            .flatMap { inlineOf(it, src, bold, italic, code, url) }

        MarkdownElementTypes.LINK_TEXT, MarkdownTokenTypes.ATX_CONTENT, MarkdownTokenTypes.SETEXT_CONTENT ->
            node.children.flatMap { inlineOf(it, src, bold, italic, code, url) }

        else -> node.children.flatMap { inlineOf(it, src, bold, italic, code, url) }
    }
}

// ---------- 渲染 ----------

/** 将 [markdownBlocks] 解析结果按主题 token 渲染。 */
@Composable
fun MarkdownBody(blocks: List<MdBlock>, modifier: Modifier = Modifier) {
    if (blocks.isEmpty()) return
    val scheme = MaterialTheme.colorScheme
    val firstHeadingIndex = blocks.indexOfFirst { it is MdBlock.Heading }

    Column(modifier) {
        blocks.forEachIndexed { index, block ->
            if (index > 0) {
                val prev = blocks[index - 1]
                when {
                    block is MdBlock.Heading && prev !is MdBlock.Rule -> {
                        Spacer(Modifier.height(Spacing.md))
                        HorizontalDivider(
                            thickness = Spacing.divider,
                            color = scheme.outlineVariant.copy(alpha = 0.6f),
                        )
                        Spacer(Modifier.height(Spacing.md))
                    }
                    else -> Spacer(Modifier.height(Spacing.sm))
                }
            }
            val leadPara = block is MdBlock.Para &&
                (firstHeadingIndex < 0 || index < firstHeadingIndex)
            MarkdownBlock(block = block, leadPara = leadPara)
        }
    }
}

@Composable
private fun MarkdownBlock(block: MdBlock, leadPara: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography

    when (block) {
        is MdBlock.Heading -> Text(
            text = annotated(block.spans),
            style = when (block.level) {
                1 -> typography.headlineSmall
                2 -> typography.titleLarge
                else -> typography.titleMedium
            },
            color = scheme.onSurface,
        )

        is MdBlock.Para -> Text(
            text = annotated(block.spans),
            style = typography.bodyMedium,
            color = if (leadPara) scheme.onSurface else scheme.onSurfaceVariant,
        )

        is MdBlock.Bullet -> BulletListBlock(block.items)

        is MdBlock.Ordered -> OrderedListBlock(block.items)

        is MdBlock.Code -> Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = AppShapes.Chip,
            color = scheme.cardContainer,
            border = BorderStroke(Spacing.divider, scheme.outlineVariant),
        ) {
            SelectionContainer {
                Text(
                    text = block.text,
                    style = typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Spacing.md, vertical = Spacing.sm),
                )
            }
        }

        is MdBlock.Quote -> Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
        ) {
            Box(
                Modifier
                    .width(Spacing.hairline)
                    .fillMaxHeight()
                    .background(scheme.outline, AppShapes.Button),
            )
            Text(
                text = annotated(block.spans),
                style = typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(start = Spacing.md),
            )
        }

        MdBlock.Rule -> HorizontalDivider(
            modifier = Modifier.padding(vertical = Spacing.xs),
            thickness = Spacing.divider,
            color = scheme.outlineVariant,
        )
    }
}

@Composable
private fun BulletListBlock(items: List<List<MdSpan>>) {
    val scheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    // 圆点盒高对齐正文首行行高，系统字体缩放时保持垂直居中
    val firstLineHeight = with(LocalDensity.current) { typography.bodyMedium.lineHeight.toDp() }

    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        items.forEach { spans ->
            Row(Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .width(Spacing.sm)
                        .height(firstLineHeight),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .size(Sizes.BulletDot)
                            .background(scheme.outline, CircleShape),
                    )
                }
                Spacer(Modifier.width(Spacing.sm))
                Text(
                    text = annotated(spans),
                    style = typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun OrderedListBlock(items: List<List<MdSpan>>) {
    val scheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography

    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        items.forEachIndexed { index, spans ->
            Row(Modifier.fillMaxWidth()) {
                Text(
                    text = "${index + 1}.",
                    style = typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.width(Spacing.lg),
                )
                Spacer(Modifier.width(Spacing.xs))
                Text(
                    text = annotated(spans),
                    style = typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun annotated(spans: List<MdSpan>): AnnotatedString {
    val scheme = MaterialTheme.colorScheme
    val linkStyle = TextLinkStyles(
        style = SpanStyle(
            color = scheme.primary,
            textDecoration = TextDecoration.Underline,
        ),
    )

    return buildAnnotatedString {
        spans.forEach { span ->
            val style = SpanStyle(
                fontWeight = if (span.bold) FontWeight.SemiBold else null,
                fontStyle = if (span.italic) FontStyle.Italic else null,
                fontFamily = if (span.code) FontFamily.Monospace else null,
                color = when {
                    span.url != null -> Color.Unspecified
                    span.bold || span.code -> scheme.onSurface
                    else -> Color.Unspecified
                },
                background = if (span.code) scheme.surfaceContainerHigh else Color.Unspecified,
            )
            val url = span.url
            if (url != null) {
                withLink(LinkAnnotation.Url(url, linkStyle)) { withStyle(style) { append(span.text) } }
            } else {
                withStyle(style) { append(span.text) }
            }
        }
    }
}
