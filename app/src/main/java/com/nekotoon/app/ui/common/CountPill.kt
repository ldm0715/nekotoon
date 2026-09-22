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
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.appGlass
import com.nekotoon.app.ui.theme.cardContainer
import com.nekotoon.app.ui.theme.glassSolidBorder
import com.nekotoon.app.ui.theme.glassSolidColor

/**
 * 页内工具条上的**读数**胶囊：中性、不可点、恒 32dp 高。
 *
 * 尺寸与底逐值对齐 `ListToolbar` 里那个未选中的 `FilterChip`（16dp 起、[AppShapes.Chip] 圆角、
 * `cardContainer` + `outlineVariant`），好让同一个槽位里换进换出的几个形态看起来是同一个东西。
 * **不 `clickable`** —— 它是读数不是控件，所以也不需要对 32dp 这个小于 48dp 的视觉尺寸
 * 做触达区补偿。
 *
 * [icon] 是读数前面那个小图形（如「下载中」的箭头）。它**替代**了文字描述的场合，
 * 必须同时给 [iconDescription] —— 否则读屏只念出一个光秃秃的数字。
 *
 * 可点的同一颗见 [CountPillButton]；两者共用 [PillSurface]，免得几何各漂 1dp。
 */
@Composable
internal fun CountPill(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconDescription: String? = null,
) {
    PillSurface(
        modifier = modifier,
        onClick = null,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Row(
            modifier = Modifier
                .height(Sizes.ChipHeight)
                .padding(horizontal = Spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = iconDescription,
                    modifier = Modifier.size(Sizes.IconInline),
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * 同一颗胶囊的**可点版**：文字 + 16dp 尾随图标，底色与形状和 [CountPill] 逐值相同 ——
 * 「读数」与「控制」靠**文字明度**分档（`onSurfaceVariant` / `onSurface`），不另给一个颜色
 * （一套配色只有一个强调色）。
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
internal fun CountPillButton(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PillSurface(
        modifier = modifier,
        onClick = onClick,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Row(
            modifier = Modifier
                .height(Sizes.ChipHeight)
                .padding(horizontal = Spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(
                imageVector = icon,
                // 文字已经是标签，读屏不必念两遍
                contentDescription = null,
                modifier = Modifier.size(Sizes.IconInline),
            )
        }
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
    content: @Composable () -> Unit,
) {
    val shape = AppShapes.Chip
    val body = MaterialTheme.colorScheme.cardContainer

    val slot = modifier
        .then(if (onClick == null) Modifier else Modifier.minimumInteractiveComponentSize())
        // 底色与描边交给 `appGlass`（玻璃壳 —— 它浮在列表之上，没有独立源层）
        .appGlass(shape = shape, bodyColor = body, minDimension = Sizes.ChipHeight)

    Surface(
        modifier = if (onClick == null) slot else slot.clip(shape).clickable(onClick = onClick),
        shape = shape,
        color = glassSolidColor(body),
        contentColor = contentColor,
        border = glassSolidBorder(BorderStroke(Sizes.Stroke, MaterialTheme.colorScheme.outlineVariant)),
        content = content,
    )
}
