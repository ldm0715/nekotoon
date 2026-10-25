package com.nekotoon.app.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.decorationAccent

/**
 * 区块标题行：左边标题，右边可选动作（「更多」这类）。
 *
 * ⚠️ **自带左右页面边距**（[Spacing.lg]），所以父容器必须是**通栏**的 ——
 * 别再给外层加一次水平内边距，否则会叠成双倍。
 *
 * 默认样式是**弱色小标签**，给设置页的分组标题用 —— 那上面还有页面标题
 * （`titleLarge`），分组标签不该和内容标题抢权重。
 * 内容区块（首页推荐流的分组）传 [Emphasis.STRONG]，
 * 那里的标题是正文级信息，要压得住卡片。
 *
 * ## 竖线只给 [Emphasis.STRONG]
 *
 * 强标题左侧那道 3dp 的竖线是**层级信号**：推荐流里每个分组的标题下面紧跟着
 * 一整屏卡片，光靠字号和颜色分不出「这是分组标题」还是「这是正文」。
 * 弱标签（设置页的分组名）本来就退在背景里，再加一条主色竖线等于把它提到
 * 和内容同级，和它「弱」的定位自相矛盾。
 */
enum class Emphasis { NORMAL, STRONG }

/** 竖线尺寸。3×16dp —— 和 `titleMedium`（16sp / 24dp 行高）配起来不显笨。 */
private val BAR_WIDTH = 3.dp
private val BAR_HEIGHT = 16.dp

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    emphasis: Emphasis = Emphasis.NORMAL,
    action: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (emphasis == Emphasis.STRONG) {
            // 不用 `AppShapes.Chip`（6dp）—— 3dp 宽的东西上那个圆角等于没有
            Box(
                Modifier
                    .padding(end = Spacing.sm)
                    .width(BAR_WIDTH)
                    .height(BAR_HEIGHT)
                    .clip(RoundedCornerShape(2.dp))
                    // 简洁档不上强调色（「最新更新」前面那条竖线也在内）。
                    .background(decorationAccent()),
            )
        }
        Text(
            text = title,
            style = when (emphasis) {
                Emphasis.NORMAL -> MaterialTheme.typography.titleSmall
                Emphasis.STRONG -> MaterialTheme.typography.titleMedium
            },
            color = when (emphasis) {
                Emphasis.NORMAL -> MaterialTheme.colorScheme.onSurfaceVariant
                Emphasis.STRONG -> MaterialTheme.colorScheme.onSurface
            },
            modifier = Modifier.weight(1f),
        )
        action?.invoke()
    }
}
