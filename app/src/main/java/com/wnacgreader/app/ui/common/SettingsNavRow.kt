package com.wnacgreader.app.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wnacgreader.app.ui.theme.Spacing

/** 行首图标的边长。和行尾那个尖括号同尺寸，一行里两个视觉锚点得一样重。 */
private val ICON_SIZE = 20.dp

/**
 * 设置页的**入口行**：图标 + 标题 + 当前值 + 右尖括号，点进二级页。
 *
 * 之前设置项全部裸露在三串长列表里，一屏要滚很久才能看完，
 * 而且「当前选的是哪一条」得逐行扫。改成入口行之后，主页面一眼看全，
 * **当前值直接写在这一行上**，不用进去也知道现在的状态。
 *
 * 和 [RouteListItem] 一样不做卡片 —— 底色由页面提供，行间用分割线。
 *
 * ## 图标是**必填**的
 *
 * 不给默认值，是为了让「加了新设置项但忘了配图标」在编译期就暴露 ——
 * 给默认值的话，新加的那一行会静默地和其他行错开一截（图标列空着）。
 * 目前所有调用点都在 `SettingsScreen.kt`，改起来没有代价。
 *
 * 图标取 `onSurfaceVariant`（和右尖括号同色），不是主题色：
 * 一行里已经有主色的 `summary` 候选和尖括号了，图标再上主色就变成一屏彩色噪点。
 * 它在这里的作用是**把每一行区分开**，不是标记「选中」。
 *
 * ## ⚠️ 宽度：**标题不带权重，摘要才是那个带权重的**
 *
 * 这里踩过一次：原来标题是 `weight(1f)`、摘要**不带权重**，于是「下载位置」那行的
 * 长路径把标题挤到换行，路径再长一点连右尖括号都会被吃掉。
 *
 * 原因是 `Row` 的测量顺序（`RowColumnMeasurePolicy.measure`）：
 *
 * ```kotlin
 * // First measure children with zero weight.
 * val remaining = mainAxisMax - fixedSpace          // ← 非权重子项拿到的是「剩余宽度」
 * ...
 * val remainingToTarget = targetSpace - fixedSpace  // ← 权重子项只能吃非权重吃剩的
 * ```
 *
 * 所以**不带权重 = 先量 = 优先保证**。摘要是这条链上唯一会变长的东西，它必须让位：
 * 唯一的带权重的子项拿满剩下的全部宽度，`textAlign = End` 让它照样贴着尖括号。
 * 标题则只占自己需要的那点，**永远不会被压到换行**（`maxLines = 1` 兜底）。
 *
 * ⚠️ **别给摘要加 `fill = false`。** 那样它的 `mainAxisMax` 是分到的份额、但实际尺寸
 * 可能更小，而 `weightedSpace += placeable.mainAxisSize()` 用的是**实际**尺寸 ——
 * 结果是尖括号前面留一道空隙，右边缘参差不齐。
 *
 * ⚠️ 代价：标题要是长到吃满整行，摘要会被压成 0 宽（看着像没显示）。标题都是我们自己
 * 写的短词，出现这种情况说明该改标题了。
 *
 * @param summary 当前值。`null` 就不显示（比如「版本」这种纯展示行）。
 * @param enabled 传 `false` 时整行变灰且不可点。
 */
@Composable
fun SettingsNavRow(
    title: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
    showDivider: Boolean = false,
) {
    val titleColor = if (enabled) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Column(modifier.fillMaxWidth()) {
        Surface(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled,
            color = Color.Transparent,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.lg, vertical = Spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(end = Spacing.md)
                        .size(ICON_SIZE),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = titleColor,
                    // ⚠️ **刻意不给 weight** —— 见类 KDoc。不带权重才会被先量、才不会被挤。
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!summary.isNullOrBlank()) {
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        // 右对齐：这一格是满宽的，短摘要也得贴着尖括号
                        textAlign = TextAlign.End,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = Spacing.sm),
                    )
                } else {
                    // 没有摘要时也得有人把尖括号顶到右边去
                    Spacer(Modifier.weight(1f))
                }
                if (enabled) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .padding(start = Spacing.xs)
                            .size(20.dp),
                    )
                }
            }
        }

        if (showDivider) {
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.padding(start = Spacing.lg),
            )
        }
    }
}
