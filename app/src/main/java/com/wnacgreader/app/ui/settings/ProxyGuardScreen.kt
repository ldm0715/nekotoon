package com.wnacgreader.app.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wnacgreader.app.data.net.ProxyStatus
import com.wnacgreader.app.data.net.detectProxy
import com.wnacgreader.app.ui.common.AppTopBar
import com.wnacgreader.app.ui.common.SettingsCard
import com.wnacgreader.app.ui.theme.Spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 「代理检测」二级页：一个开关 + 当前系统状态。
 *
 * ## 为什么状态区一直显示，而不是只在开关打开时才显示
 *
 * 它同时是**诊断**：开关关着的时候用户也可能想知道「我现在的代理到底生效了没有」。
 * 只在打开时才显示的话，想知道答案还得先打开那个会拦自己的开关。
 *
 * ## 文案要说清楚检测边界
 *
 * 应用只能看到 VPN 通道和 HTTP 代理设置两类信号。在路由器 / 别的设备上做的转发
 * 它看不见 —— 页面里必须写出来，否则用户会把「未开启」当成「我肯定在裸奔」，
 * 或者反过来觉得这个功能是坏的。
 */
@Composable
fun ProxyGuardSection(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val enabled by viewModel.proxyGuard.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var status by remember { mutableStateOf<ProxyStatus?>(null) }
    /** 「重新检测」靠它重跑 `LaunchedEffect`。进页面时是 0，也就是自动测一次。 */
    var refreshKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(refreshKey) {
        status = withContext(Dispatchers.IO) { detectProxy(context) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        AppTopBar(onBack = onBack, title = SettingsSection.PROXY_GUARD.title)

        SettingsCard(modifier = Modifier.padding(top = Spacing.sm)) {
            SwitchRow(
                title = "启动时检查代理",
                description = "打开应用时看一眼系统有没有开 VPN 或代理，没开就先提醒一次。" +
                    "只在重新打开应用时检查，切到后台再回来不会重复提醒。",
                checked = enabled,
                onCheckedChange = viewModel::setProxyGuard,
            )
        }

        SettingsCard(modifier = Modifier.padding(top = Spacing.md)) {
            StatusRow(label = "VPN", on = status?.vpn, showDivider = true)
            StatusRow(label = "HTTP 代理", on = status?.httpProxy, showDivider = false)
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = when {
                    status == null -> "正在检测…"
                    status!!.detected -> "已检测到代理"
                    else -> "没有检测到代理"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { refreshKey++ }) { Text("重新检测") }
        }

        Text(
            text = "应用只能看到系统的 VPN 通道和 HTTP 代理设置。在路由器或别的设备上做的转发，" +
                "这里检测不到 —— 那种情况下会显示成「未开启」，但不代表流量没有走代理。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(
                start = Spacing.lg,
                end = Spacing.lg,
                top = Spacing.sm,
                bottom = Spacing.lg,
            ),
        )
    }
}

/**
 * 一行只读状态。几何照抄 [SwitchRow]（左右 [Spacing.lg]、上下 [Spacing.md]）——
 * 它是同一张卡里的邻居，间距对不上的话一眼就能看出是两块东西拼的。
 *
 * 值**不上色**：这是安全状态，用红绿去喊反而会让人以为「未开启」是个错误。
 * 结论由卡片下面那一句给。
 */
@Composable
private fun StatusRow(label: String, on: Boolean?, showDivider: Boolean) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg, vertical = Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = when (on) {
                    null -> "检测中…"
                    true -> "已开启"
                    false -> "未开启"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (on == true) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
        if (showDivider) {
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.padding(start = Spacing.lg),
            )
        }
    }
}
