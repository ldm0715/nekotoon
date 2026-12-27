package com.nekotoon.app.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.appGlass
import com.nekotoon.app.ui.theme.glassNeutralBody
import com.nekotoon.app.ui.theme.glassSolidBorder
import com.nekotoon.app.ui.theme.glassSolidColor

/**
 * 标签胶囊。详情页标签区与书架「标签」列的**唯一实现** —— 两处必须长得一样。
 *
 * 骨架与 `SearchHistoryBlock.HistoryChip` 同源（`AppShapes.Button` 胶囊 +
 * `labelMedium` 文字 + 左右 12dp 内边距 + `minimumInteractiveComponentSize` 的 48dp 触达区），
 * 底与描边取**全 App 的「取值胶囊」**那一套：`cardContainer` + `outlineVariant`。
 *
 * ⚠️ 用**没有 `onClick` 的 `Surface`** 再自己挂手势 —— `clip` 必须在手势之前，
 * 否则方形水波纹会盖在圆角上。
 *
 * @param muted 详情页行尾那个「+N」用：底色和几何不变，只把文字调淡一档。
 * @param selected 选择态：只把文字与描边换成强调色，**不填色** —— 体色一填这块就不是玻璃了。
 * @param onBoundsChanged 详情页点标签要「从这一颗飞到搜索页」，需要它在窗口里的位置。
 *   不传就不量。
 */
@Composable
fun TagChip(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    muted: Boolean = false,
    selected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    enabled: Boolean = true,
    showCheck: Boolean = false,
    onBoundsChanged: ((Rect?) -> Unit)? = null,
) {
    val clickModifier = if (onLongClick != null) {
        Modifier.combinedClickable(
            enabled = enabled,
            onLongClickLabel = onLongClickLabel,
            onLongClick = onLongClick,
            onClick = onClick,
        )
    } else {
        Modifier.clickable(enabled = enabled, onClick = onClick)
    }

    val glassBody = glassNeutralBody()
    Surface(
        modifier = modifier
            // 与 `Sizes.ChipHeight` 取同一个值 —— 全 App 的可点胶囊都是这个高度
            .height(Sizes.ChipHeight)
            .then(
                if (onBoundsChanged != null) {
                    // 量**可见**的那 32dp（`height` 会把 `minimumInteractiveComponentSize`
                    // 想撑到 48dp 的槽位夹回去）
                    Modifier.onGloballyPositioned { onBoundsChanged(it.boundsInWindow()) }
                } else {
                    Modifier
                },
            )
            // 视觉 32dp / 触达 48dp —— 顺序不能反，反了会被上面的 height 夹回去
            .minimumInteractiveComponentSize()
            .widthIn(max = Sizes.ChipMaxWidth)
            // 液态玻璃壳（它浮在页面内容之上，没有独立源层）。
            .appGlass(
                shape = AppShapes.Button,
                bodyColor = glassBody,
                minDimension = Sizes.ChipHeight,
            )
            .clip(AppShapes.Button)
            .then(if (showCheck) Modifier.semantics { this.selected = selected } else Modifier)
            .then(clickModifier),
        shape = AppShapes.Button,
        color = glassSolidColor(glassBody),
        border = if (selected) {
            BorderStroke(Sizes.Stroke, MaterialTheme.colorScheme.primary)
        } else {
            glassSolidBorder(
                BorderStroke(Sizes.Stroke, MaterialTheme.colorScheme.outlineVariant),
            )
        },
        contentColor = when {
            selected -> MaterialTheme.colorScheme.primary
            muted -> MaterialTheme.colorScheme.onSurfaceVariant
            else -> MaterialTheme.colorScheme.onSurface
        },
    ) {
        Row(
            modifier = Modifier.fillMaxHeight().padding(horizontal = Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showCheck) {
                Icon(
                    if (selected) Icons.Filled.Check else Icons.Outlined.RadioButtonUnchecked,
                    contentDescription = null,
                    modifier = Modifier.padding(end = Spacing.xs).size(Sizes.IconInline),
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 标签流按最多指定行数折算的结果。 */
internal data class TagFlowLayout(
    val shownCount: Int,
    val hasOverflow: Boolean,
)

/**
 * 按 [TagChip] 的渲染参数测算每个标签的宽度，返回前 [maxLines] 行能放下的个数与是否溢出。
 * 溢出时已在最后一行扣出行尾 `+N` 胶囊的占位宽。
 */
@Composable
internal fun rememberTagFlowLayout(
    tags: List<String>,
    availableWidth: Dp,
    maxLines: Int,
): TagFlowLayout {
    val density = LocalDensity.current
    val availablePx = with(density) { availableWidth.toPx() }
    val gapPx = with(density) { Spacing.sm.toPx() }
    val paddingPx = with(density) { Spacing.md.toPx() }
    val minChipPx = with(density) { Sizes.TouchTarget.toPx() }
    val maxChipPx = with(density) { Sizes.ChipMaxWidth.toPx() }
    val labelStyle = MaterialTheme.typography.labelMedium
    val measurer = rememberTextMeasurer()

    fun chipWidthOf(text: String): Float = (
        measurer.measure(
            text = AnnotatedString(text),
            style = labelStyle,
            maxLines = 1,
        ).size.width + paddingPx * 2
    ).coerceIn(minChipPx, maxChipPx)

    val widths = remember(tags, labelStyle, density, availablePx) {
        tags.map(::chipWidthOf)
    }
    // N 随 shown 变，这里取最坏情况 tags.size 预留行尾 +N 宽度
    val reservePx = remember(tags.size, labelStyle, density, availablePx) {
        chipWidthOf("+${tags.size}") + gapPx
    }

    return remember(widths, availablePx, gapPx, maxLines, reservePx) {
        val fitCount = fitInLines(widths, gapPx, availablePx, maxLines)
        val hasOverflow = fitCount < widths.size
        val shown = if (hasOverflow) {
            fitInLines(widths, gapPx, availablePx, maxLines, reservePx)
        } else {
            fitCount
        }
        TagFlowLayout(shownCount = shown, hasOverflow = hasOverflow)
    }
}

/**
 * 在行宽 [available] 内按 [gap] 贪心排列宽度为 [widths] 的元素，
 * 返回前 [maxLines] 行能放下的元素个数。
 *
 * [reservedOnLastLine] 仅在最后一行扣减，用于给行尾 `+N` 胶囊留位。
 */
internal fun fitInLines(
    widths: List<Float>,
    gap: Float,
    available: Float,
    maxLines: Int,
    reservedOnLastLine: Float = 0f,
): Int {
    if (maxLines <= 0 || available <= 0f) return 0

    var line = 1
    var used = 0f
    var count = 0

    for (w in widths) {
        val limit = if (line == maxLines) available - reservedOnLastLine else available

        when {
            used == 0f -> used = w
            used + gap + w <= limit -> used += gap + w
            else -> {
                line++
                if (line > maxLines) return count
                used = w
            }
        }
        count++
    }
    return count
}
