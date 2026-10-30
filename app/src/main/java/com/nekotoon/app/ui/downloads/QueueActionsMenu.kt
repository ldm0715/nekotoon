package com.nekotoon.app.ui.downloads

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Download
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import com.nekotoon.app.ui.common.IconButtonSurface
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing

/** 展开态把 ＋ 转成 ×：45° 是这两个字形之间的唯一角度。 */
private const val GLYPH_TURN = 45f

/**
 * 队列级操作的**浮起舱**：右下角一枚圆钮，点开向上浮出图标圆钮。
 *
 * 动作管的是**整条队列**，和逐行的开始 / 暂停不是一层级。收进浮层之后
 * 列表独占整屏，整页操作挪到拇指够得着的一角。
 *
 * 下载页是「开始 / 暂停 + 多选」两枚；合集下载页多一枚「下载」（打开选话弹窗），
 * 没有可操作的话时那两枚会隐藏（传 `null`），只剩「下载」。
 *
 * ## 只有图标，没有文字
 *
 * 几件东西形状相同、只靠图标区分，所以
 * **每一枚的 `contentDescription` 就是它的名字** —— 不是可省的装饰。
 *
 * ## 队列开关是**同一个按钮的两种状态**
 *
 * 不再分成「全部开始」「全部暂停」两个按钮：整条队列不是开着就是停着，
 * 一枚按钮画当前**能做的那个动作**（[allRunning] 为真画 ⏸，否则画 ▶）。
 * 这样不用读文字也一眼看懂。
 *
 * ## 为什么自绘而不是用 M3 的 FAB 菜单
 *
 * 本项目**零阴影**（层次只靠明度差），而 M3 的 FAB 自带 elevation。浮起手法
 * 逐字照抄 12dp 下面那条底栏胶囊：`cardContainer` 底 + `outlineVariant` 细描边，
 * **没有任何 elevation**。
 *
 * @param expanded 展开态由调用方持有 —— 它还要能因滚动 / 进多选而**强制收起**。
 * @param allRunning 整条队列是不是都在跑。只在 [onToggleQueue] 非空时有意义。
 */
@Composable
internal fun QueueActionsMenu(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    allRunning: Boolean,
    /** `null` = 不显示这一枚（合集页里没有可操作的话时）。 */
    onToggleQueue: (() -> Unit)?,
    /** `null` = 不显示这一枚（同上）。 */
    onSelectMode: (() -> Unit)?,
    modifier: Modifier = Modifier,
    /** 合集下载页才有：打开选话弹窗。`null` = 不显示这一枚。 */
    onDownload: (() -> Unit)? = null,
    /** 合集下载页才有：查看合集详情。`null` = 不显示这一枚。 */
    onOpenDetail: (() -> Unit)? = null,
) {
    // 图标旋转是小元素的位移，取不过冲的 Snappy（同底栏那个选中指示器）
    val turn by animateFloatAsState(
        targetValue = if (expanded) GLYPH_TURN else 0f,
        animationSpec = Motion.Snappy,
        label = "queueActionsGlyph",
    )

    Column(
        modifier = modifier,
        // 右对齐：两枚圆钮与触发钮共用一条竖轴
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        // ⚠️ 声明在触发钮**之前**：`Column` 的绘制顺序跟着子项顺序，
        // 于是圆钮是从触发钮**背后**钻出来的，不盖住它的点击区。
        //
        // 这里的 `AnimatedVisibility` 是 `ColumnScope` 版，除了 slide 还会叠一段
        // `expandVertically` 的**尺寸**动画 —— 正好：容器边长边升，比单纯位移更像
        // 「从钮背后长出来」。容器下沿钉住（外层 `align(BottomEnd)`），所以触发钮不动。
        //
        // ⚠️ 淡入淡出不交给 `fadeIn` / `fadeOut`：它们在 alpha < 1 时给这一列开离屏层，
        // 层的边界就是这一列，画在按钮外侧的玻璃外阴影会被裁掉，浅色下那圈要等淡入结束才出现。
        // 这里改用 `ModulateAlpha` 逐条绘制乘透明度，不开离屏层，也就不裁边。
        AnimatedVisibility(
            visible = expanded,
            enter = slideInVertically(Motion.settleOffset) { it },
            exit = slideOutVertically(Motion.settleOffset) { it },
        ) {
            val alpha by transition.animateFloat(
                transitionSpec = { Motion.fade() },
                label = "queueActionsAlpha",
            ) { state -> if (state == EnterExitState.Visible) 1f else 0f }
            Column(
                modifier = Modifier.graphicsLayer {
                    this.alpha = alpha
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                },
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                // 合集下载页多出来的那一枚：查看合集详情。放在最上（离拇指最远），
                // 它是一个低频的「去别处看看」。
                if (onOpenDetail != null) {
                    RoundAction(
                        icon = Icons.Filled.ChevronRight,
                        contentDescription = "查看合集详情",
                        onClick = onOpenDetail,
                    )
                }

                // 合集下载页多出来的那一枚：打开选话弹窗。低频，排在详情下面、
                // 队列开关上面，不挤掉下面两枚高频动作。
                if (onDownload != null) {
                    RoundAction(
                        icon = Icons.Outlined.Download,
                        contentDescription = "下载",
                        onClick = onDownload,
                    )
                }

                // 队列开关。离手指最远的那一格。
                if (onToggleQueue != null) {
                    RoundAction(
                        icon = if (allRunning) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (allRunning) "全部暂停" else "全部开始",
                        onClick = onToggleQueue,
                    )
                }

                // 下：多选。它是**模式开关**不是动作，点完这一舱就收起来（调用方负责收）
                if (onSelectMode != null) {
                    RoundAction(
                        icon = Icons.Filled.Checklist,
                        contentDescription = "多选",
                        onClick = onSelectMode,
                    )
                }
            }
        }

        // 触发钮。三枚**同尺寸**（一律取触达下限 48dp），只靠图标分谁是谁 ——
        // 形状本来就全一样，尺寸再分档会把「哪一枚是开合开关」变成一个要读的问题。
        RoundAction(
            icon = Icons.Filled.Add,
            contentDescription = if (expanded) "收起队列操作" else "队列操作",
            onClick = { onExpandedChange(!expanded) },
            iconModifier = Modifier.rotate(turn),
        )
    }
}

/**
 * 浮起舱里的三枚是**同一个东西**：48dp 圆形，浮起手法与底栏胶囊同一套。
 *
 * 底、描边、触达槽全在 [IconButtonSurface] 里 —— 工具条上那三个键用的是同一个，
 * 差别只有 `size` 与 `iconSize`（形状也是默认的圆形）。
 */
@Composable
private fun RoundAction(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    iconModifier: Modifier = Modifier,
) {
    IconButtonSurface(
        icon = icon,
        contentDescription = contentDescription,
        onClick = onClick,
        size = Sizes.TouchTarget,
        iconSize = Sizes.IconBar,
        iconModifier = iconModifier,
    )
}
