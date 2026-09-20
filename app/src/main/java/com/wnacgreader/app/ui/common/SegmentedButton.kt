package com.wnacgreader.app.ui.common

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow

/** 分段控件的一段。 */
data class SegmentOption<T>(
    val label: String,
    val value: T,
    val icon: ImageVector? = null,
)

/**
 * 胶囊分段控件：若干互斥选项排成一行，选中项高亮。取自 AVBox `CapsuleSegmentedButton`。
 *
 * 用于**选项少（2–3 个）、需要一眼看全、且要就地切换**的设置 —— 典型是主题页的
 * 「主题模式」。选项更多或需要说明文字时改用 [SettingsOptionSheet]。
 *
 * ⚠️ 依赖 Material 3 **Expressive** 的 `ToggleButton` 与 `ButtonGroupDefaults`
 * （`material3 1.5.0-alpha` 线）。这些 API 在 alpha 之间会变，升级需逐个 alpha 手改，
 * 见 `gradle/libs.versions.toml` 里那段说明。
 *
 * ⚠️ 首末两段的圆角由 `connectedLeading/TrailingButtonShapes()` 给出，中间段用
 * `connectedMiddleButtonShapes()` —— 不要自己写 `RoundedCornerShape`，那会在按下时
 * 丢掉 Expressive 的形变动画。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> CapsuleSegmentedButton(
    options: List<SegmentOption<T>>,
    selectedValue: T,
    onOptionSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    // 取不到时落在首段，不抛异常 —— 存量值读不回来是正常情况
    val selectedIndex = options.indexOfFirst { it.value == selectedValue }.coerceAtLeast(0)

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEachIndexed { index, option ->
            CapsuleSegment(
                option = option,
                checked = selectedIndex == index,
                onCheckedChange = { onOptionSelected(option.value) },
                index = index,
                count = options.size,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** 按下时缩到 0.94 再弹回。取自 AVBox，弹簧参数原样照搬。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun <T> CapsuleSegment(
    option: SegmentOption<T>,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow),
        label = "capsuleScale",
    )

    ToggleButton(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier
            // 无障碍：这是一组单选，不是一堆独立开关
            .semantics { role = Role.RadioButton }
            .scale(scale),
        shapes = when (index) {
            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
            count - 1 -> ButtonGroupDefaults.connectedTrailingButtonShapes()
            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
        },
        interactionSource = interactionSource,
    ) {
        option.icon?.let { icon ->
            Icon(imageVector = icon, contentDescription = null)
            Spacer(Modifier.size(ToggleButtonDefaults.IconSpacing))
        }
        Text(text = option.label, overflow = TextOverflow.Ellipsis, maxLines = 1)
    }
}
