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
                        // 开关本身已表达状态。不可用时改说原因 —— 那时最需要知道的
                        // 是「为什么开不了」，而不是「它本来能干什么」。
                        subtitle = if (recentsAvailable) {
                            "不显示 App 内的画面"
                        } else {
                            "需要 Android 13"
                        },
                        checked = hideRecents,
                        onCheckedChange = viewModel::setHideRecents,
                        enabled = recentsAvailable,
                    )
                }
                SettingsCard(SettingsCardPosition.LAST) {
                    SettingsSwitchRow(
                        title = "禁止截图",
                        // 代价必须写出来：自己按截屏键也拍不到，藏起来用户会以为坏了。
                        // 「保存图片 / 分享」不在其中 —— 那是应用自己写文件，不走系统截屏。
                        subtitle = "截屏、录屏与投屏一律黑屏",
                        checked = blockScreenshots,
                        onCheckedChange = viewModel::setBlockScreenshots,
                    )
                }
            }
        }
    }
}
