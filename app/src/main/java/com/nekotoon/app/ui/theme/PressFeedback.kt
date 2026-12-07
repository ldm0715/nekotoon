package com.nekotoon.app.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.RippleConfiguration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import kotlinx.coroutines.launch

/**
 * 「简洁」档的按压反馈：按下时整块内容下沉一点、叠一层淡高光，松手回弹。
 * 参数取自 NeriPlayer 的 `CleanPressIndication`（GPL-3，本项目同协议）。
 *
 * 全部在 draw 阶段完成 —— 按下不触发重组 / 重新布局，长列表滚动时不会因为手指
 * 压在某一行上而多产生一次组合。
 */
internal class PressIndication(
    private val highlight: State<Color>,
) : IndicationNodeFactory {

    override fun create(interactionSource: InteractionSource): DelegatableNode =
        PressIndicationNode(interactionSource, highlight)

    override fun equals(other: Any?): Boolean =
        other is PressIndication && other.highlight == highlight

    override fun hashCode(): Int = highlight.hashCode()
}

/** 每边最多下沉 3dp；大块头按比例吃不满，小胶囊最多缩 6%。 */
private const val PressInsetDp = 3f
private const val MaxPressShrink = 0.06f
private const val PressHighlightAlpha = 0.07f

private class PressIndicationNode(
    private val interactionSource: InteractionSource,
    private val highlight: State<Color>,
) : Modifier.Node(), DrawModifierNode {

    private val progress = Animatable(0f)

    override fun onAttach() {
        coroutineScope.launch {
            var activePresses = 0
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> activePresses++
                    is PressInteraction.Release, is PressInteraction.Cancel ->
                        activePresses = (activePresses - 1).coerceAtLeast(0)
                    else -> return@collect
                }
                val target = if (activePresses > 0) 1f else 0f
                launch {
                    progress.animateTo(
                        targetValue = target,
                        animationSpec = if (target > 0f) Motion.pressIn else Motion.pressOut,
                    ) { invalidateDraw() }
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        val value = progress.value
        if (value <= 0.001f) {
            drawContent()
            return
        }
        val longestSide = maxOf(size.width, size.height).coerceAtLeast(1f)
        val shrink = (PressInsetDp * 2f * density / longestSide).coerceAtMost(MaxPressShrink)
        scale(1f - shrink * value) {
            this@draw.drawContent()
        }
        // ⚠️ 高光画在缩放**之外**，与节点同尺寸 —— 这样它和外层 `clip` 的形状完全一致，
        // 圆角按钮上就是一枚圆角高光。画在 `scale` 里的话，矩形跟着缩下去，方角落在
        // 圆角裁剪的内侧、裁剪管不到它，看起来就是一个比底色略小的方角色块
        // （缩进量随元素大小变，小件缩 6%、宽行只缩 2%，所以大小也不一）。
        drawRect(highlight.value.copy(alpha = PressHighlightAlpha * value))
    }
}

/**
 * 给 M3 组件补上按下缩放。
 *
 * ⚠️ M3 的 `Button` / `FilterChip` 内部**显式调用 `ripple()`**，`LocalIndication`
 * 够不着它们；这些包装件只能自己接 `MutableInteractionSource` 再叠缩放。
 */
@Composable
internal fun Modifier.pressScale(
    interactionSource: MutableInteractionSource,
    enabled: Boolean = true,
): Modifier {
    if (!enabled || !LocalUiStyle.current.isClean) return this
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = if (pressed) Motion.pressIn else Motion.pressOut,
        label = "pressScale",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * 玻璃浮层按压微膨（1.04f），与纸卡的微缩按压形成材质触觉反差。
 */
@Composable
internal fun Modifier.glassPressExpand(
    interactionSource: MutableInteractionSource,
    enabled: Boolean = true,
): Modifier {
    if (!enabled) return this
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 1.04f else 1f,
        animationSpec = Motion.glassPress,
        label = "glassPressExpand",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

private val TransparentRipple = RippleConfiguration(color = Color.Transparent)

/** 「简洁」档的水波纹配置：透明（只留下沉），Material 档沿用当前值。 */
@Composable
internal fun cleanRippleConfiguration(): RippleConfiguration? =
    if (LocalUiStyle.current.isClean) TransparentRipple else LocalRippleConfiguration.current

/**
 * 「简洁」档下关掉 M3 组件自带的水波纹，只保留 [pressScale] 的下沉。
 * 始终 provider、不写条件分支 —— 切换风格时不重建子树。
 */
@Composable
internal fun CleanRippleScope(content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalRippleConfiguration provides cleanRippleConfiguration(),
        content = content,
    )
}
