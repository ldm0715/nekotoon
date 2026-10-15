package com.nekotoon.app.ui.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nekotoon.app.R
import com.nekotoon.app.data.repo.REPO_URL
import com.nekotoon.app.ui.common.AppTopBar
import com.nekotoon.app.ui.common.CountPill
import com.nekotoon.app.ui.common.SettingsCard
import com.nekotoon.app.ui.common.SettingsCardPosition
import com.nekotoon.app.ui.common.SettingsGroup
import com.nekotoon.app.ui.common.SettingsRow
import com.nekotoon.app.ui.common.SettingsSwitchRow
import com.nekotoon.app.ui.common.TonalButton
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.isLightScheme
import com.nekotoon.app.ui.update.UpdateUiState
import com.nekotoon.app.ui.update.UpdateViewModel

/**
 * 「关于」二级页：应用标识与版本、更新、项目入口。
 *
 * 取自 FlClash 0.9.0 的 `AboutView` / `_AboutHero`（`lib/views/about.dart`）。
 * ⚠️ FlClash 是 Flutter，**只搬参数**（图标 96dp、说明限宽 420dp、各段间距的距离档），
 * 形态与颜色一律用本项目自己的件。
 *
 * ⚠️ 三处刻意不照搬：
 * - 图标**不套** `surfaceContainerHigh` 那层圆角底 —— 本项目的图标位图自带底板；
 * - 版本 / 协议两枚药丸走 [CountPill]（全 App 唯一的小胶囊实现），
 *   不照搬参照「版本药丸填 primary」—— 本项目的药丸底恒为中性，填强调色只用于「选中 / 生效」；
 * - 下面那组链接行用 [SettingsRow]（40dp 圆形图标底 + 行尾 V 形），
 *   不是参照那个 16dp 圆角方块 + 外链图形 —— 设置页的行只有这一种长相。
 */
@Composable
fun AboutSection(
    viewModel: SettingsViewModel,
    updateViewModel: UpdateViewModel,
    onOpenSection: (SettingsSection) -> Unit,
    onBack: () -> Unit,
) {
    val autoCheckUpdate by updateViewModel.autoCheck.collectAsStateWithLifecycle()
    val updateState by updateViewModel.state.collectAsStateWithLifecycle()
    val errorLogCount by viewModel.errorLogCount.collectAsStateWithLifecycle()
    val version = rememberAppVersion()
    val uriHandler = LocalUriHandler.current

    // 条数从磁盘数出来（一次 readdir，不进子目录）。原来挂在设置主页上，这一行搬进来之后
    // 跟着搬 —— 不刷的话「冷启动后第一次进关于页」显示的是旧值。
    LaunchedEffect(Unit) { viewModel.refreshErrorLogCount() }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(onBack = onBack, title = SettingsSection.ABOUT.title)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                // 左右 16dp 内边距由**页面**提供，卡片自身不带
                .padding(horizontal = Spacing.lg)
                .padding(bottom = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.xxl),
        ) {
            AboutHero(
                version = version,
                // 任何一次检查中（含冷启动那次）都不让再点 —— 后一次会把前一次的
                // 结果顶掉，而界面上看不出发生了什么。
                checking = updateState is UpdateUiState.Checking,
                onCheckUpdate = { updateViewModel.check(manual = true) },
            )

            SettingsGroup {
                SettingsCard(SettingsCardPosition.SINGLE) {
                    SettingsSwitchRow(
                        title = "自动检查更新",
                        subtitle = "启动时检查是否有新版本",
                        checked = autoCheckUpdate,
                        onCheckedChange = updateViewModel::setAutoCheck,
                    )
                }
            }

            SettingsGroup {
                SettingsCard(SettingsCardPosition.FIRST) {
                    // 跳转外部浏览器。**不给 `valueText`** —— 行尾写完整 URL 会被截成
                    // `https://github.com/ldm0715/nekot…`，截掉的正是仓库名。
                    SettingsRow(
                        title = "GitHub 仓库",
                        icon = Icons.Outlined.Code,
                        subtitle = "访问 GitHub 代码仓库",
                        // ⚠️ 必须捕获异常：`AndroidUriHandler.openUri` 直接调用
                        // `startActivity`、**不预先 resolve**，设备无浏览器时抛出
                        // `ActivityNotFoundException`。
                        onClick = { runCatching { uriHandler.openUri(REPO_URL) } },
                    )
                }
                SettingsCard(SettingsCardPosition.MIDDLE) {
                    SettingsRow(
                        title = SettingsSection.ERROR_LOG.title,
                        icon = Icons.Outlined.BugReport,
                        subtitle = "崩溃与严重错误的本地记录",
                        valueText = if (errorLogCount == 0) "无记录" else "$errorLogCount 条",
                        onClick = { onOpenSection(SettingsSection.ERROR_LOG) },
                    )
                }
                SettingsCard(SettingsCardPosition.LAST) {
                    SettingsRow(
                        title = SettingsSection.LICENSE.title,
                        icon = Icons.Outlined.Description,
                        subtitle = "本应用与第三方组件的授权协议",
                        onClick = { onOpenSection(SettingsSection.LICENSE) },
                    )
                }
            }
        }
    }
}

/**
 * 顶部：图标 + 应用名 + 版本与协议两枚药丸 + 一句说明 + 「检查更新」。
 *
 * 参照里那四段间距是 20 / 10 / 16 / 20dp，**不在本项目的梯子上** ——
 * 按 4 的倍数就近取档：24 / 8 / 16 / 24。
 */
@Composable
private fun AboutHero(version: String, checking: Boolean, onCheckUpdate: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = Spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // 图标位图自带圆角底板（品牌色，不跟用户选的配色走），所以整块直接用、不套底、
        // 不 tint —— 全彩位图 tint 会糊成一片。深浅两套图的取用同 `AppInfoCard`：
        // 必须按 `isLightScheme()` 而不是系统的深浅色（本 App 可以钉死成和系统相反）。
        Image(
            painter = painterResource(
                if (isLightScheme()) R.drawable.ic_app_logo_light else R.drawable.ic_app_logo_dark
            ),
            contentDescription = null,
            modifier = Modifier.size(Sizes.AboutLogo),
        )

        Text(
            text = "NekoToon",
            // `headlineSmall` 在本项目里就是 Bold，这里不再叠字重
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = Spacing.xl),
        )

        Row(
            modifier = Modifier.padding(top = Spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            // 版本取不到时整块不画，同 `AppInfoCard`。
            if (version.isNotBlank()) CountPill(text = "v$version")
            CountPill(text = "GPL-3.0")
        }

        Text(
            text = "使用Material3重新设计的无广告的第三方阅读器",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .padding(top = Spacing.lg)
                .widthIn(max = Sizes.AboutDescMaxWidth),
        )

        TonalButton(
            onClick = onCheckUpdate,
            enabled = !checking,
            modifier = Modifier.padding(top = Spacing.xl),
        ) {
            Icon(
                imageVector = Icons.Filled.Refresh,
                contentDescription = null,
                modifier = Modifier.size(Sizes.IconInline),
            )
            Text(
                text = "检查更新",
                modifier = Modifier.padding(start = Spacing.sm),
            )
        }
    }
}
