package com.wnacgreader.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wnacgreader.app.data.net.ProxyStatus
import com.wnacgreader.app.data.net.detectProxy
import com.wnacgreader.app.ui.common.AppTopBar
import com.wnacgreader.app.ui.common.SettingsCard
import com.wnacgreader.app.ui.common.SettingsCardPosition
import com.wnacgreader.app.ui.common.SettingsGroup
import com.wnacgreader.app.ui.common.SettingsHeaderCard
import com.wnacgreader.app.ui.common.SettingsRow
import com.wnacgreader.app.ui.common.SettingsSwitchRow
import com.wnacgreader.app.ui.theme.Spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 「代理检测」二级页：一个开关 + 当前系统状态。
 *
 * 状态区**始终显示**：该区域同时承担诊断作用，开关关闭时仍需确认代理是否生效。
 * ⚠️ 应用仅能获取 VPN 通道与 HTTP 代理两类信号，路由器等设备上完成的转发无法检测，必须说明。
 */
@Composable
fun ProxyGuardSection(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val enabled by viewModel.proxyGuard.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var status by remember { mutableStateOf<ProxyStatus?>(null) }
    /** 「重新检测」通过它重跑 `LaunchedEffect`。初始值为 0，即进入页面时自动检测一次。 */
    var refreshKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(refreshKey) {
        status = withContext(Dispatchers.IO) { detectProxy(context) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        AppTopBar(onBack = onBack, title = SettingsSection.PROXY_GUARD.title)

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
                SettingsCard(SettingsCardPosition.SINGLE) {
                    SettingsSwitchRow(
                        title = "启动时检查代理",
                        subtitle = "没开代理就拦一道提醒",
                        checked = enabled,
                        onCheckedChange = viewModel::setProxyGuard,
                    )
                }
            }

            SettingsGroup {
                // 头部卡承载结论与「重新检测」动作（标题 + 右侧动作 + 副标题）。
                SettingsHeaderCard(
                    position = SettingsCardPosition.FIRST,
                    title = "当前状态",
                    subtitle = when {
                        status == null -> "正在检测…"
                        status!!.detected -> "已检测到代理"
                        else -> "没有检测到代理"
                    },
                    action = {
                        TextButton(onClick = { refreshKey++ }) { Text("重新检测") }
                    },
                )
                SettingsCard(SettingsCardPosition.MIDDLE) {
                    // 只读行（`onClick = null`）。值**不设颜色**：该状态属于安全状态，
                    // 使用红绿标识会被理解为「未开启」为错误项。结论由头部卡给出。
                    SettingsRow(
                        title = "VPN",
                        valueText = statusLabel(status?.vpn),
                        onClick = null,
                    )
                }
                SettingsCard(SettingsCardPosition.LAST) {
                    SettingsRow(
                        title = "HTTP 代理",
                        valueText = statusLabel(status?.httpProxy),
                        onClick = null,
                    )
                }
            }

            // ⚠️ 保留：这是功能**检测不到的范围**。路由器上做的代理这里会显示「未开启」，
            // 不说明会被理解为「我没走代理」。
            Text(
                text = "只能读到系统的 VPN 与 HTTP 代理，路由器上的代理检测不到。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = Spacing.lg),
            )
        }
    }
}

private fun statusLabel(on: Boolean?): String = when (on) {
    null -> "检测中…"
    true -> "已开启"
    false -> "未开启"
}
