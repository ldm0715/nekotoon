package com.wnacgreader.app.ui.common

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wnacgreader.app.ui.theme.Motion
import com.wnacgreader.app.ui.theme.Sizes
import com.wnacgreader.app.ui.theme.Spacing

/**
 * 「线路」类设置项的统一样式，供接口线路与图片线路共用。
 *
 * **不是卡片**（行间不绘制分隔线，由行高分隔），选中态仅以**左侧 3dp 色条 + 标题加重**
 * 表达，因此调用方不得在 `subtitle` 中重复写入「当前使用中」。
 *
 * @param trailingColor 右侧文字的语义色（测速分档）。`null` 时回落到 `selected` 的强调色
 *   或次要色；**优先级低于 [trailingIsError]**。
 * @param onTest 传 `null` 则不显示测速按钮；[testing] 时按钮替换为进度指示并禁用。
 */
@Composable
fun RouteListItem(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: String? = null,
    trailingIsError: Boolean = false,
    trailingColor: Color? = null,
    selected: Boolean = false,
    onTest: (() -> Unit)? = null,
    testEnabled: Boolean = true,
    testing: Boolean = false,
) {
    val accent = MaterialTheme.colorScheme.primary
    val barColor = if (selected) accent else Color.Transparent

    Column(modifier.fillMaxWidth()) {
        Surface(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth(),
            // 透明：非卡片，页面底色直接透出
            color = Color.Transparent,
        ) {
            // ⚠️ 行间**不绘制分割线**，由行高分隔；补回 `HorizontalDivider` 会在卡片内形成一排短线。
            // 上下 8dp + 右侧 48dp 的测速按钮 = 64dp，与设置行等高。再大就只是空白，
            // 一屏放不下几条线路。
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    // drawBehind 必须在 padding 之前，否则色条不能占满整行高度
                    .drawBehind {
                        if (barColor != Color.Transparent) {
                            drawRect(color = barColor, size = Size(3.dp.toPx(), size.height))
                        }
                    }
                    .padding(start = Spacing.lg, top = Spacing.sm, bottom = Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (trailing != null) {
                    // 采用淡入淡出而非直接换字：测速结果逐条返回，渐变可表明哪一行刚更新
                    AnimatedContent(
                        targetState = trailing,
                        transitionSpec = {
                            fadeIn(Motion.fade()) togetherWith fadeOut(Motion.fade())
                        },
                        label = "routeTrailing",
                    ) { text ->
                        Text(
                            text = text,
                            style = MaterialTheme.typography.labelLarge,
                            color = when {
                                trailingIsError -> MaterialTheme.colorScheme.error
                                // 分档色优先于 `selected` 的强调色：此处的颜色是**信息**而非装饰
                                trailingColor != null -> trailingColor
                                selected -> accent
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(start = Spacing.sm),
                        )
                    }
                }

                if (onTest != null) {
                    IconButton(onClick = onTest, enabled = testEnabled && !testing) {
                        if (testing) {
                            // ⚠️ 线宽须用 `strokeWidth` 而非 `size`（后者会将指示器撑成方块）；
                            // 此处的 `Modifier.size` 仅用于把指示器缩小到与图标同级。
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(Sizes.IconRow),
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Speed,
                                contentDescription = "测这一条",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
