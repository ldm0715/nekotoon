package com.nekotoon.app.ui.common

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
import com.nekotoon.app.ui.theme.Sizes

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
 *
 * ⚠️ `enabled = false` 时**必须真的传下去**：外面那层 `SettingsContentCard(enabled = false)`
 * 只把整卡降到 alpha 0.45，**不拦输入** —— 灰掉的分段照样点得动。
 * 同 [SettingsSliderRow] 把 `enabled` 透传给滑杆的那条。
 *
 * @param fillWidth 各段等宽撑满可用宽度。主题页那种「独占一整张卡」的用法保持 `true`；
 *   与一行标签**并排**时（设置页的阅读设置那三行）必须传 `false` ——
 *   段是 `weight(1f)`，不关掉会把同一行的标签挤成零宽。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> CapsuleSegmentedButton(
    options: List<SegmentOption<T>>,
    selectedValue: T,
    onOptionSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    fillWidth: Boolean = true,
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
                enabled = enabled,
                index = index,
                count = options.size,
                modifier = if (fillWidth) Modifier.weight(1f) else Modifier,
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
    enabled: Boolean = true,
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
        enabled = enabled,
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
            // ⚠️ 尺寸必须显式给：M3 的 `Icon` 默认 24dp，而这里是 32dp 的胶囊、标签才
            // 12sp —— 24dp 的图标会把它整个压过去。16dp 是项目图标四档里的「行内」。
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(Sizes.IconInline),
            )
            Spacer(Modifier.size(ToggleButtonDefaults.IconSpacing))
        }
        Text(
            text = option.label,
            style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
            overflow = TextOverflow.Ellipsis,
            maxLines = 1,
        )
    }
}
