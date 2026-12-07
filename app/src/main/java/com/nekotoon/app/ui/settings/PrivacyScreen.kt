package com.nekotoon.app.ui.settings

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nekotoon.app.ui.common.AppTopBar
import com.nekotoon.app.ui.common.SettingsCard
import com.nekotoon.app.ui.common.SettingsCardPosition
import com.nekotoon.app.ui.common.SettingsGroup
import com.nekotoon.app.ui.common.SettingsSwitchRow
import com.nekotoon.app.ui.theme.Spacing

/**
 * 「隐私保护」二级页：最近任务隐藏内容与禁止截图。
 *
 * 两项管的都是**内容从本应用漏出去**的路，与同组的「启动密码」不同 —— 那条管的是
 * 「谁能打开这个 App」，这两条管的是「打开之后系统还会把它抄到哪里去」。
 */
@Composable
fun PrivacySection(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val hideRecents by viewModel.hideRecents.collectAsStateWithLifecycle()
    val blockScreenshots by viewModel.blockScreenshots.collectAsStateWithLifecycle()

    // 最近任务隐藏走 `setRecentsScreenshotEnabled`，Android 13 起才有；
    // 禁止截图（`FLAG_SECURE`）没有门槛，全版本可用。
    val recentsAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    Column(Modifier.fillMaxSize()) {
        AppTopBar(onBack = onBack, title = SettingsSection.PRIVACY.title)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                // 左右 16dp 内边距由**页面**提供，卡片自身不带；底部保留一档间距
                .padding(horizontal = Spacing.lg)
                .padding(bottom = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.xxl),
        ) {
            SettingsGroup {
                SettingsCard(SettingsCardPosition.FIRST) {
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
        }
    }
}
