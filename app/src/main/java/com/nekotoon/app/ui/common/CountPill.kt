package com.nekotoon.app.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.appGlass
import com.nekotoon.app.ui.theme.cardContainer
import com.nekotoon.app.ui.theme.glassSolidBorder
import com.nekotoon.app.ui.theme.glassSolidColor

/**
 * 页内工具条上的**读数**胶囊：中性、不可点。文字 `labelMedium`(12sp)、内边距 12dp、
 * 默认 [Sizes.ChipHeight](32dp) —— 与 `ListToolbar` 里那颗 `FilterChip` 同高同槽位，
 * 多选态那条「已选 N 项」正是换在那个位置上的。
 *
 * ⚠️ **字号比 M3 chip 默认的 `labelLarge` 小一档是有意的**：14sp 的文字配 32dp 的胶囊，
 * 摆在一排 32dp 的图标键旁边，块头会明显压过它们。
 *
 * **不 `clickable`** —— 它是读数不是控件，所以也不需要对小于 48dp 的视觉尺寸做触达区补偿。
 *
 * [icon] 是读数**前面**那个小图形（「⬇ 3」）。它**替代**了文字描述的场合，
 * 必须同时给 [iconDescription] —— 否则读屏只念出一个光秃秃的数字。
 *
 * 可点的同一颗见 [PillButton]；两者共用 [PillSurface] 与 [PillContent]，免得几何各漂 1dp。
 */
@Composable
internal fun CountPill(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconDescription: String? = null,
    height: Dp = Sizes.ChipHeight,
) {
    PillSurface(
        modifier = modifier,
        onClick = null,
        minDimension = height,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        PillContent(text, icon, iconDescription, height, trailing = false)
    }
}

/**
 * **可点**的小胶囊：文字 + 可选尾随图标。几何与字号和 [CountPill] 逐值相同，
 * 只有**文字明度**分档（`onSurface` / `onSurfaceVariant`）—— 一套配色只有一个强调色。
 *
 * 全 App 的「一颗能被点的胶囊」都走它：区块标题行右侧的「更多 →」「展开 ⌄」「清空」
 * 「恢复默认」，以及下载页的「已缓存」、许可页每条的展开。
 *
 * ## 高度只有一处分歧
 *
 * - **默认 [Sizes.ChipHeight](32dp)**：凡是**和别的控件并排**的都用它 —— 工具条那一排、
 *   下载页顶部那行（读数 + 「已缓存」）、许可页的设置行。差 4dp 就看得出错位。
 * - **标题行右侧传 [Sizes.ChipSmall](28dp)**：那里没有等高的邻居，28dp 才不会比左边的
 *   标题（`titleMedium` 16sp / `titleSmall` 14sp）还重。
 *
 * ⚠️ **图标只在有语义时给**（展开 / 跳走的箭头、删除的垃圾桶），尺寸统一
 * [Sizes.IconInline](16dp) —— 别让箭头时而 16dp 时而 24dp。
 *
 * ⚠️ **不要写成 `Surface(onClick = …)`**：那三个重载内部会插一个
 * `minimumInteractiveComponentSize()`，而它量的是 `max(内容, 48dp)` **并把撑大后的尺寸报给上层**，
 * 于是 `appGlass`（在它之外）量到 48dp、`Surface` 自己的底量到 32dp —— 这颗 32dp 的胶囊上会画出
 * **两个同心药丸**。正解是 [PillSurface] 那条：不带 `onClick` 的 `Surface` + 自己挂手势，
 * 且 `minimumInteractiveComponentSize()` 留在 `appGlass` **之外**（只让槽位、不定可见尺寸）。
 *
 * ⚠️ 也不能用 `LocalMinimumInteractiveComponentSize provides 0.dp` 去关它 —— 那个 CompositionLocal
 * 外层那个节点同样读得到，一关会把 48dp 的槽位一起关掉（理由写在 `Buttons.kt` 的
 * `IconButtonSurface` 上，那边踩过）。
 */
@Composable
internal fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    height: Dp = Sizes.ChipHeight,
) {
    PillSurface(
        modifier = modifier,
        // 禁用 = 不挂手势。颜色交给调用方的置灰（整卡 alpha 那种），不在这里叠第二层。
        onClick = if (enabled) onClick else null,
        minDimension = height,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        PillContent(text, icon, null, height, trailing = true)
    }
}

/**
 * 两颗胶囊的**内容**（图标 / 文字、高度、内边距、字号）。几何只写这一处。
 *
 * [trailing] 的差别是有理由的：读数的图标是**前缀**（「⬇ 3」，图形先说明那是什么数），
 * 动作的图标是**后缀**（「更多 →」「展开 ⌄」，图形是点下去会发生什么）。
 */
@Composable
private fun PillContent(
    text: String,
    icon: ImageVector?,
    iconDescription: String?,
    height: Dp,
    trailing: Boolean,
) {
    val glyph: @Composable () -> Unit = {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = iconDescription,
                modifier = Modifier.size(Sizes.IconInline),
            )
        }
    }

    Row(
        modifier = Modifier
            .height(height)
            // 图标那一侧的内边距收到 8dp：Material 图标在 16dp 盒里自带约 5dp 的左右留白，
            // 这一侧若仍按 12dp 给，加上留白就是另一侧的近两倍（「更多 →」右端空一大块）。
            .padding(
                start = if (!trailing && icon != null) Spacing.sm else Spacing.md,
                end = if (trailing && icon != null) Spacing.sm else Spacing.md,
            ),
        verticalAlignment = Alignment.CenterVertically,
        // 2dp —— 最小值，但**不能是 0**。图标自带那点留白各形不一（`KeyboardArrowRight`
        // 约 5dp，`DeleteOutline` 只有 2dp），一点不给的话，留白小的那个图形会贴到字上。
        horizontalArrangement = Arrangement.spacedBy(Spacing.hairline),
    ) {
        if (!trailing) glyph()
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (trailing) glyph()
    }
}

/**
 * 胶囊的壳：形状、底色、描边、玻璃唯一来源。两种用法只差 [contentColor] 与有没有手势。
 *
 * 抽出来是因为这两颗在**同一个槽位的同一行里并排出现**，还和 `SelectionToolbar` 那颗读数
 * 在换进换出时要看起来是同一个东西 —— 抄一份就是迟早差 1dp。
 *
 * ⚠️ **修饰符顺序逐字照 `IconButtonSurface`**，中间两步谁先谁后都有理由：
 * `minimumInteractiveComponentSize()` 在最外（它量的是 `max(内容, 48dp)` 并把这个撑大后的
 * 尺寸报给上层 —— 只让出 48dp 的槽位，不撑大可见的底）→ `appGlass` 在它之内
 * （量到内容真实的 32dp，它的 `minDimension` 也就取这个值）→ `clip` 与手势在玻璃**之后**
 * （`clip` 必须在手势之前，否则方角水波纹会露在胶囊外面；而玻璃要在两者之外，
 * 否则它会把水波纹压在自己下面）。
 */
@Composable
private fun PillSurface(
    modifier: Modifier,
    onClick: (() -> Unit)?,
    contentColor: Color,
    minDimension: Dp = Sizes.ChipHeight,
    content: @Composable () -> Unit,
) {
    val shape = AppShapes.Button
    val body = MaterialTheme.colorScheme.cardContainer

    val slot = modifier
        .then(if (onClick == null) Modifier else Modifier.minimumInteractiveComponentSize())
        // 底色与描边交给 `appGlass`（玻璃壳 —— 它浮在列表之上，没有独立源层）
        .appGlass(shape = shape, bodyColor = body, minDimension = minDimension)

    Surface(
        modifier = if (onClick == null) slot else slot.clip(shape).clickable(onClick = onClick),
        shape = shape,
        color = glassSolidColor(body),
        contentColor = contentColor,
        border = glassSolidBorder(BorderStroke(Sizes.Stroke, MaterialTheme.colorScheme.outlineVariant)),
        content = content,
    )
}
