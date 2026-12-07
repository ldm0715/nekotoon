package com.nekotoon.app.ui.settings

import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nekotoon.app.data.net.LineManager
import com.nekotoon.app.ui.common.AppTopBar
import com.nekotoon.app.ui.common.RouteListItem
import com.nekotoon.app.ui.common.SettingsCard
import com.nekotoon.app.ui.common.SettingsGroup
import com.nekotoon.app.ui.common.WarningBanner
import com.nekotoon.app.ui.common.color
import com.nekotoon.app.ui.common.disabledAware
import com.nekotoon.app.ui.common.settingsCardPosition
import com.nekotoon.app.ui.common.speedTierOf
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 线路页（接口线路与图片线路）。
 * 分组标题外置在整卡上方，右侧配轻量无底图标操作（恢复默认 / 测速），消除白卡叠圆底的厚重感。
 */
@Composable
internal fun LinesSection(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val lines by viewModel.lines.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize()) {
        AppTopBar(
            onBack = onBack,
            title = SettingsSection.LINES.title,
            actions = { HelpDialogButton(LINES_HELP) },
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.lg)
                .padding(bottom = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.xxl),
        ) {
            lines.lastError?.let { WarningBanner(text = it) }

            Column {
                LinesGroupHeader(
                    title = "接口线路",
                    resetEnabled = lines.currentBase != null &&
                        lines.currentBase != LineManager.DEFAULT_BASE,
                    resetDescription = "恢复默认线路",
                    onReset = viewModel::resetLines,
                    probing = lines.probing,
                    cooldownUntilMs = lines.probeCooldownUntilMs,
                    probeDescription = "重新测速接口线路",
                    onProbe = { scope.launch { viewModel.refreshLines() } },
                )
                SettingsGroup {
                    lines.lines.forEachIndexed { index, line ->
                        SettingsCard(settingsCardPosition(index, lines.lines.size)) {
                            RouteListItem(
                                title = line.baseUrl,
                                selected = line.baseUrl == lines.currentBase,
                                trailing = line.rttMs?.let { "$it ms" } ?: "未测速",
                                trailingColor = speedTierOf(line.rttMs)?.color(),
                                testing = line.baseUrl == lines.probingBase,
                                testEnabled = !lines.probing,
                                onTest = { scope.launch { viewModel.probeOne(line.baseUrl) } },
                                onClick = { viewModel.selectLine(line.baseUrl) },
                            )
                        }
                    }
                }
            }

            Column {
                LinesGroupHeader(
                    title = "图片线路",
                    resetEnabled = lines.pinnedImgDomain !=
                        LineManager.DEFAULT_IMG_DOMAINS.first(),
                    resetDescription = "恢复默认域名",
                    onReset = viewModel::resetImgDomain,
                    probing = lines.probingImg,
                    cooldownUntilMs = lines.probeCooldownUntilMs,
                    probeDescription = "重新测速图片域名",
                    onProbe = { scope.launch { viewModel.probeImgDomains() } },
                )
                SettingsGroup {
                    lines.orderedImgDomains.forEachIndexed { index, domain ->
                        SettingsCard(settingsCardPosition(index, lines.orderedImgDomains.size)) {
                            RouteListItem(
                                title = domain,
                                selected = index == 0,
                                trailing = lines.imgRtt[domain]?.let { "$it ms" } ?: "未测速",
                                trailingColor = speedTierOf(lines.imgRtt[domain])?.color(),
                                testing = domain == lines.probingImgDomain,
                                testEnabled = !lines.probingImg,
                                onTest = { scope.launch { viewModel.probeImgDomain(domain) } },
                                onClick = { viewModel.selectImgDomain(domain) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 线路分组外置标题行：左侧弱色小标题 + 右侧恢复默认 / 测速轻量动作。 */
@Composable
private fun LinesGroupHeader(
    title: String,
    resetEnabled: Boolean,
    resetDescription: String,
    onReset: () -> Unit,
    probing: Boolean,
    cooldownUntilMs: Long,
    probeDescription: String,
    onProbe: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = Spacing.lg, end = Spacing.xs, bottom = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        ResetButton(
            enabled = resetEnabled,
            description = resetDescription,
            onClick = onReset,
        )
        ProbeButton(
            probing = probing,
            cooldownUntilMs = cooldownUntilMs,
            description = probeDescription,
            onProbe = onProbe,
        )
    }
}

@Composable
private fun ProbeButton(
    probing: Boolean,
    cooldownUntilMs: Long,
    description: String,
    onProbe: () -> Unit,
) {
    val remaining = rememberCooldownSeconds(cooldownUntilMs)

    when {
        probing -> Box(Modifier.size(Sizes.IconButtonSlot), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(Sizes.IconInline))
        }

        remaining > 0 -> Box(Modifier.size(Sizes.IconButtonSlot), contentAlignment = Alignment.Center) {
            Text(
                text = "${remaining}s",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        else -> Box(
            modifier = Modifier
                .size(Sizes.IconButtonSlot)
                .clip(CircleShape)
                .clickable(onClick = onProbe),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Refresh,
                contentDescription = description,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(Sizes.IconRow),
            )
        }
    }
}

@Composable
private fun rememberCooldownSeconds(untilMs: Long): Int {
    var remaining by remember(untilMs) {
        mutableIntStateOf(
            ((untilMs - SystemClock.elapsedRealtime()) / 1000).toInt().coerceAtLeast(0),
        )
    }
    LaunchedEffect(untilMs) {
        while (true) {
            val left = ((untilMs - SystemClock.elapsedRealtime()) / 1000).toInt()
            remaining = left.coerceAtLeast(0)
            if (left <= 0) break
            delay(500)
        }
    }
    return remaining
}

@Composable
private fun ResetButton(enabled: Boolean, description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(Sizes.IconButtonSlot)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Outlined.RestartAlt,
            contentDescription = description,
            tint = disabledAware(MaterialTheme.colorScheme.onSurfaceVariant, enabled),
            modifier = Modifier.size(Sizes.IconRow),
        )
    }
}

private val LINES_HELP = """
接口线路与图片线路互不影响。

点击一条即固定；固定后自动探测不再改动它，除非实测不可达。
标题右侧 ↻ 重测全部并按最快者择优，每行右侧只测该条。

测速会真的发请求，反复测会被限流（「请求过于频繁」）。
一轮约十几秒（逐条间隔 1.2 秒），之后 60 秒内不能再测全部。

「可达」只表示能连上，不代表接口返回成功。
图片域名会自动拼上原图子域，这里只显示裸域名。
""".trimIndent()
