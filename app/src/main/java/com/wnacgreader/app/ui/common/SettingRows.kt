package com.wnacgreader.app.ui.common

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.wnacgreader.app.ui.theme.Spacing

/**
 * 设置类二级页里两种最普通的行。**只给「讲清楚代价 / 报当前状态」那种卡用** ——
 * 可点的行一律走 [SettingsNavRow]、[SettingSection] 里的开关用 `SwitchRow`。
 *
 * 抽出来的原因很直接：`DownloadLocationScreen` 里那对私有副本被原样抄到了
 * `WebdavBackupScreen`。两个页面都是「一张卡 + 几行只读信息 + 一段说明小字」的形状，
 * 第三份迟早会来。
 */

/**
 * 「标签 + 值」一行，值贴右侧。
 *
 * @param valueEmphasis 值用主题色而不是正文色 —— 给「当前生效」的那个值用。
 */
@Composable
fun LabeledRow(
    label: String,
    value: String,
    valueEmphasis: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.sm)) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = Spacing.md),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = if (valueEmphasis) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurface
            },
        )
    }
}

/**
 * 卡片里的一段说明小字。用来写「这件事的代价是什么」——
 * 长技术说明不要往这里塞，那属于二级页自己的 `hint` 或帮助弹窗。
 */
@Composable
fun HintRow(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(
            start = Spacing.lg,
            end = Spacing.lg,
            top = Spacing.sm,
            bottom = Spacing.md,
        ),
    )
}
