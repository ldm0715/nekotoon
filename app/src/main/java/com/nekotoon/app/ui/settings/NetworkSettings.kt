package com.nekotoon.app.ui.settings

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nekotoon.app.data.net.LineManager
import com.nekotoon.app.ui.common.AppTopBar
import com.nekotoon.app.ui.common.IconButtonSurface
import com.nekotoon.app.ui.common.RouteListItem
import com.nekotoon.app.ui.common.SettingsCard
import com.nekotoon.app.ui.common.SettingsCardPosition
import com.nekotoon.app.ui.common.SettingsGroup
import com.nekotoon.app.ui.common.SettingsHeaderCard
import com.nekotoon.app.ui.common.WarningBanner
import com.nekotoon.app.ui.common.color
import com.nekotoon.app.ui.common.settingsCardPosition
import com.nekotoon.app.ui.common.speedTierOf
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 线路页（接口线路与图片线路合并为一页）。
 *
 * 两组配置**相互独立**：接口使用哪条线路与图片使用哪个域名互不影响，该关系仅记录在顶栏 ⓘ 中。
 * 各组的 ↻ 位于头部卡的 `action` 槽（[SettingsHeaderCard]），顶栏只保留返回与 ⓘ。
 */
@Composable
internal fun LinesSection(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val lines by viewModel.lines.collectAsStateWithLifecycle()
    // ⚠️ 必须使用**组合**作用域而非 `viewModelScope`：后者为 Activity 作用域，退出页面后测速仍会继续执行。
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize()) {
        AppTopBar(
            onBack = onBack,
            title = SettingsSection.LINES.title,
            actions = { HelpDialogButton(LINES_HELP) },
        )

        // 与其余二级页同一骨架：Column + verticalScroll，左右 16dp 由页面提供、组间 28dp。
        // 线路条数有限，不需要 LazyColumn。
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.lg)
                .padding(bottom = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.xxl),
        ) {
            // 只在真的出错时出现。原先常驻的「反复测速会被限流」提示已移除 ——
            // 那句话对日常使用只是噪声，理由写在顶栏 ⓘ 里。
            lines.lastError?.let { WarningBanner(text = it) }

            SettingsGroup {
                SettingsHeaderCard(
                    position = SettingsCardPosition.FIRST,
                    title = "接口线路",
                    action = {
                        Row {
                            // 位于 ↻ 左侧且**始终显示**（已是默认值时置灰）。若改为按条件显示，
                            // 「按钮不存在」与「当前已是默认值」两种状态无法区分。
                            ResetButton(
                                enabled = lines.currentBase != null &&
                                    lines.currentBase != LineManager.DEFAULT_BASE,
                                description = "恢复默认线路",
                                onClick = viewModel::resetLines,
                            )
                            ProbeButton(
                                probing = lines.probing,
                                cooldownUntilMs = lines.probeCooldownUntilMs,
                                description = "重新测速接口线路",
                                onProbe = { scope.launch { viewModel.refreshLines() } },
                            )
                        }
                    },
                )
                lines.lines.forEachIndexed { index, line ->
                    SettingsCard(settingsCardPosition(index + 1, lines.lines.size + 1)) {
                        RouteListItem(
                            title = line.baseUrl,
                            selected = line.baseUrl == lines.currentBase,
                            trailing = line.rttMs?.let { "$it ms" } ?: "未测速",
                            // 未测速的行不设颜色：未测速不代表速度慢。
                            trailingColor = speedTierOf(line.rttMs)?.color(),
                            testing = line.baseUrl == lines.probingBase,
                            testEnabled = !lines.probing,
                            onTest = { scope.launch { viewModel.probeOne(line.baseUrl) } },
                            onClick = { viewModel.selectLine(line.baseUrl) },
                        )
                    }
                }
            }

            SettingsGroup {
                SettingsHeaderCard(
                    position = SettingsCardPosition.FIRST,
                    title = "图片线路",
                    action = {
                        Row {
                            // ⚠️ 必须直接用 `pinnedImgDomain` 比较，不得使用 `orderedImgDomains.firstOrNull()`：
                            // 固定域名不在下发列表内时，`firstOrNull()` 返回的不是当前选中项。
                            ResetButton(
                                enabled = lines.pinnedImgDomain !=
                                    LineManager.DEFAULT_IMG_DOMAINS.first(),
                                description = "恢复默认域名",
                                onClick = viewModel::resetImgDomain,
                            )
                            ProbeButton(
                                probing = lines.probingImg,
                                // 与接口组**共用同一冷却时钟**：服务端视两者为同一 IP、同一套限流规则。
                                cooldownUntilMs = lines.probeCooldownUntilMs,
                                description = "重新测速图片域名",
                                onProbe = { scope.launch { viewModel.probeImgDomains() } },
                            )
                        }
                    },
                )
                // ⚠️ 必须使用 `orderedImgDomains` 而非 `imgDomains`：前者将当前选中项排首位，
                // 与 `coverUrl` 取 `first()` 的行为一致；使用原始列表会导致竖条标错行。
                lines.orderedImgDomains.forEachIndexed { index, domain ->
                    SettingsCard(
                        settingsCardPosition(index + 1, lines.orderedImgDomains.size + 1),
                    ) {
                        RouteListItem(
                            title = domain,
                            selected = index == 0,
                            trailing = lines.imgRtt[domain]?.let { "$it ms" } ?: "未测速",
                            trailingColor = speedTierOf(lines.imgRtt[domain])?.color(),
                            // 与接口组结构一致：两组行为不一致会被误认为其中一组失效。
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

/**
 * 分组标题右侧的测速按钮。三种状态共用同一个 48dp 槽位（宽度不变）：转圈、剩余秒数、↻。
 *
 * ⚠️ 测速中与冷却中均**不显示文字**，状态由图形与数字表达。线宽通过 `strokeWidth` 收窄，
 * 不使用 `Modifier.size`：后者会将整个指示器缩至图标尺寸。
 *
 * @param cooldownUntilMs 冷却截止时刻（`elapsedRealtime`）。`0` 表示无冷却。
 */
@Composable
private fun ProbeButton(
    probing: Boolean,
    cooldownUntilMs: Long,
    description: String,
    onProbe: () -> Unit,
) {
    val remaining = rememberCooldownSeconds(cooldownUntilMs)

    when {
        probing -> Box(BUTTON_SLOT, contentAlignment = Alignment.Center) {
            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(Sizes.IconRow))
        }

        remaining > 0 -> Box(BUTTON_SLOT, contentAlignment = Alignment.Center) {
            Text(
                text = "${remaining}s",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        else -> IconButtonSurface(
            icon = Icons.Filled.Refresh,
            contentDescription = description,
            onClick = onProbe,
        )
    }
}

/** 与图标键的 48dp 触达槽一致。三种状态共用，切换状态时按钮不发生位移。 */
private val BUTTON_SLOT = Modifier.size(48.dp)

/**
 * 返回冷却剩余秒数，归零后自动结束。
 * ⚠️ 初值**必须按当前时刻计算**：`LaunchedEffect` 在组合完成后才执行，
 * 使用 `remember { 0 }` 会先显示一帧可用状态。
 */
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

/**
 * 「恢复默认」按钮，位于分组标题右侧、[ProbeButton] 左侧。
 * ⚠️ **始终显示**，已是默认值时置灰。不得改回条件显示：「按钮不存在」与「当前已是默认值」
 * 两种状态无法区分，且置灰本身即表达了当前处于默认值。
 *
 * 置灰那份由这里自己给（[IconButtonSurface] 只吃掉点击、不改色）。
 */
@Composable
private fun ResetButton(enabled: Boolean, description: String, onClick: () -> Unit) {
    IconButtonSurface(
        icon = Icons.Outlined.RestartAlt,
        contentDescription = description,
        onClick = onClick,
        enabled = enabled,
        iconTint = if (enabled) {
            MaterialTheme.colorScheme.onSurfaceVariant
        } else {
            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        },
    )
}

/**
 * 接口线路与图片线路共用一份说明：顶栏只有一个 ⓘ，而「两组配置相互独立」这一信息
 * 必须保留在页面上。
 */
private val LINES_HELP = """
接口线路与图片线路互不影响。

点击一条即固定；固定后自动探测不再改动它，除非实测不可达。
标题右侧 ↻ 重测全部并按最快者择优，每行右侧只测该条。

测速会真的发请求，反复测会被限流（「请求过于频繁」）。
一轮约十几秒（逐条间隔 1.2 秒），之后 60 秒内不能再测全部。

「可达」只表示能连上，不代表接口返回成功。
图片域名会自动拼上原图子域，这里只显示裸域名。
""".trimIndent()
