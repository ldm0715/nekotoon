package com.nekotoon.app.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import com.nekotoon.app.ui.theme.LocalUiStyle
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.isClean

/** 抽屉内的单个选项。[description] 用于承载原本置于二级页的说明文字。 */
data class SettingsOption(
    val label: String,
    val description: String? = null,
)

/**
 * 选项抽屉：用于承载若干互斥选项的底部弹层。
 *
 * 判据：选项数量少、彼此互斥、无需长说明时使用抽屉；选项内还嵌有其他控件
 * （开关、输入框、测速按钮）时，应改为二级页。
 *
 * ⚠️ 选项列表不得使用 `LazyColumn`：本项目的 `ModalBottomSheet` 会为其提供无限高约束，
 * 导致崩溃。
 *
 * ⚠️ 面板底色显式指定为 `background`（页面底）。卡片走 `cardContainer`（= `surfaceBright`），
 * 深浅两色下都比 `background` 亮，从而在 2dp 卡缝处「浮起」—— 与设置页上「卡片浮在页面底」
 * 的关系一致。**不要**改成 `surfaceContainer`：本项目 `remapNeutrals` 把它映射成卡片色
 * （浅色 tone 100），面板会比卡片还亮，卡片反而塌进面板。
 *
 * 选中态由文字主色化与右侧单选圈共同表达，不使用底色。
 *
 * @param footnote 选项之下的一段说明。用于承载原本挂在二级页顶栏 ⓘ 里的文字。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsOptionSheet(
    title: String,
    options: List<SettingsOption>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
    footnote: String? = null,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = Spacing.lg),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(
                    start = Spacing.lg,
                    end = Spacing.lg,
                    top = Spacing.xs,
                    bottom = Spacing.md,
                ),
            )

            SettingsGroup(
                modifier = Modifier.padding(horizontal = Spacing.lg),
            ) {
                options.forEachIndexed { index, option ->
                    SettingsCard(position = settingsCardPosition(index, options.size)) {
                        SettingsOptionRow(
                            title = option.label,
                            description = option.description,
                            selected = index == selectedIndex,
                            onClick = {
                                onSelect(index)
                                onDismiss()
                            },
                        )
                    }
                }
            }

            if (!footnote.isNullOrBlank()) {
                Text(
                    text = footnote,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(
                        start = Spacing.lg,
                        end = Spacing.lg,
                        top = Spacing.lg,
                    ),
                )
            }
        }
    }
}

/**
 * 抽屉内的单选项行：标题、可选说明与右侧单选圈。取自 AVBox。
 *
 * 行高与其它设置行同为 [Sizes.SettingsRowMin]，**不另设更矮的一档** ——
 * 同一屏里混着两种行高，看起来就是「有几条莫名奇妙高一截」。
 *
 * ⚠️ 不配置圆形图标底。同类选项逐行添加图标会产生视觉噪声。单选圈的 `onClick`
 * 传 `null`，避免整行与单选圈各自触发一次。
 *
 * @param enabled 传 `false` 时整行不可点，文字与单选圈一并置灰。用于被上级开关挡住、
 *   但仍需让用户看见的选项：直接不绘制会让用户不知道关掉总开关后少的是什么。
 */
@Composable
fun SettingsOptionRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    enabled: Boolean = true,
) {
    SettingsRowShell(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        hasSubtitle = !description.isNullOrBlank(),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                // 同 RowTitle：本项目的 titleMedium 为 SemiBold，此处覆盖回 AVBox 的 Medium
                fontWeight = FontWeight.Medium,
                color = when {
                    !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                    selected -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurface
                },
            )
            if (!description.isNullOrBlank()) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                        alpha = if (enabled) 1f else 0.38f,
                    ),
                    modifier = Modifier.padding(top = Spacing.xs),
                )
            }
        }
        if (LocalUiStyle.current.isClean) {
            AppRadio(selected = selected, enabled = enabled)
        } else {
            RadioButton(selected = selected, onClick = null, enabled = enabled)
        }
    }
}
