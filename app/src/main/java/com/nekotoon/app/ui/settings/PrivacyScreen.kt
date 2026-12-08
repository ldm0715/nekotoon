package com.nekotoon.app.ui.settings

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nekotoon.app.data.prefs.WorkMode
import com.nekotoon.app.ui.common.SettingsCard
import com.nekotoon.app.ui.common.SettingsCardPosition
import com.nekotoon.app.ui.common.SettingsDropdownRow
import com.nekotoon.app.ui.common.SettingsGroup
import com.nekotoon.app.ui.common.SettingsOption
import com.nekotoon.app.ui.common.SettingsRow
import com.nekotoon.app.ui.common.SettingsSubPageScaffold
import com.nekotoon.app.ui.common.SettingsSwitchRow
import com.nekotoon.app.ui.common.label

/**
 * 「隐私与安全」二级页：显示级别、最近任务隐藏、禁止截图，以及启动密码与代理检测入口。
 */
@Composable
fun PrivacySection(
    viewModel: SettingsViewModel,
    onOpenSection: (SettingsSection) -> Unit,
    onBack: () -> Unit,
) {
    val workMode by viewModel.workMode.collectAsStateWithLifecycle()
    val hideRecents by viewModel.hideRecents.collectAsStateWithLifecycle()
    val blockScreenshots by viewModel.blockScreenshots.collectAsStateWithLifecycle()
    val lockState by viewModel.lockState.collectAsStateWithLifecycle()
    val proxyGuard by viewModel.proxyGuard.collectAsStateWithLifecycle()

    var workModeSheet by remember { mutableStateOf(false) }

    // 最近任务隐藏走 `setRecentsScreenshotEnabled`，Android 13 起可用；
    // 禁止截图（`FLAG_SECURE`）全版本可用。
    val recentsAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    SettingsSubPageScaffold(
        title = SettingsSection.PRIVACY.title,
        onBack = onBack,
    ) {
        SettingsGroup {
            SettingsCard(SettingsCardPosition.FIRST) {
                SettingsDropdownRow(
                    title = "显示级别",
                    options = WorkMode.entries.map { SettingsOption(label = it.label) },
                    selectedIndex = WorkMode.entries.indexOf(workMode),
                    onSelect = { viewModel.setWorkMode(WorkMode.entries[it]) },
                    expanded = workModeSheet,
                    onExpandedChange = { workModeSheet = it },
                )
            }
            SettingsCard(SettingsCardPosition.MIDDLE) {
                SettingsSwitchRow(
                    title = "最近任务隐藏内容",
                    subtitle = if (recentsAvailable) null else "需要 Android 13",
                    checked = hideRecents,
                    onCheckedChange = viewModel::setHideRecents,
                    enabled = recentsAvailable,
                )
            }
            SettingsCard(SettingsCardPosition.LAST) {
                SettingsSwitchRow(
                    title = "禁止截图",
                    checked = blockScreenshots,
                    onCheckedChange = viewModel::setBlockScreenshots,
                )
            }
        }

        SettingsGroup {
            SettingsCard(SettingsCardPosition.FIRST) {
                SettingsRow(
                    title = SettingsSection.APP_LOCK.title,
                    valueText = lockState.summary(),
                    onClick = { onOpenSection(SettingsSection.APP_LOCK) },
                )
            }
            SettingsCard(SettingsCardPosition.LAST) {
                SettingsRow(
                    title = SettingsSection.PROXY_GUARD.title,
                    valueText = if (proxyGuard) "已开启" else "已关闭",
                    onClick = { onOpenSection(SettingsSection.PROXY_GUARD) },
                )
            }
        }
    }
}
