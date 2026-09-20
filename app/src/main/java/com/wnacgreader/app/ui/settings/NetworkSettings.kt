package com.wnacgreader.app.ui.settings

import android.os.SystemClock
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wnacgreader.app.data.net.DohDns
import com.wnacgreader.app.data.net.LineManager
import com.wnacgreader.app.data.net.normalizeDohEndpoint
import com.wnacgreader.app.ui.common.AppTopBar
import com.wnacgreader.app.ui.common.NoticeTone
import com.wnacgreader.app.ui.common.RouteListItem
import com.wnacgreader.app.ui.common.SettingsActionRow
import com.wnacgreader.app.ui.common.SettingsCard
import com.wnacgreader.app.ui.common.SettingsCardPosition
import com.wnacgreader.app.ui.common.SettingsGroup
import com.wnacgreader.app.ui.common.SettingsHeaderCard
import com.wnacgreader.app.ui.common.WarningBanner
import com.wnacgreader.app.ui.common.color
import com.wnacgreader.app.ui.common.settingsCardPosition
import com.wnacgreader.app.ui.common.speedTierOf
import com.wnacgreader.app.ui.theme.Sizes
import com.wnacgreader.app.ui.theme.Spacing
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 线路页（接口线路与图片线路合并为一页）与 DoH 页。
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
            // ⚠️ 保留且使用 `Caution` 档：反复测速会被限流，这条从按钮本身看不出来。
            // 出错时另起一条 `Warning` 档横幅，权重高于常驻提醒。
            // 两条横幅之间只留 8dp，它们是同一块「提示区」，不是两个分组。
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                WarningBanner(text = "反复测速会被限流，出问题时再测。", tone = NoticeTone.Caution)
                lines.lastError?.let { WarningBanner(it) }
            }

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

@Composable
internal fun DohSection(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val endpoints by viewModel.dohEndpoints.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(
            onBack = onBack,
            title = SettingsSection.DOH.title,
            actions = { HelpDialogButton(DOH_HELP) },
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                // 左右 16dp 内边距由**页面**提供，卡片自身不带
                .padding(horizontal = Spacing.lg)
                .padding(bottom = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.xxl),
        ) {
            SettingsGroup {
                SettingsHeaderCard(
                    position = SettingsCardPosition.FIRST,
                    title = "端点",
                    subtitle = "从上到下依次尝试，长按删除。",
                    // 「恢复默认」是次级动作，放头卡右侧，与线路页的 ↺ 同一位置。
                    // ⚠️ 始终显示、已是默认时置灰：「按钮不存在」与「当前已是默认」两种状态无法区分。
                    action = {
                        ResetButton(
                            enabled = endpoints != DohDns.DEFAULT_ENDPOINTS,
                            description = "恢复默认端点",
                            onClick = viewModel::resetDohEndpoints,
                        )
                    },
                )
                endpoints.forEachIndexed { index, endpoint ->
                    // 末尾还有一行「添加端点」，故列表行都不是 LAST
                    SettingsCard(settingsCardPosition(index + 1, endpoints.size + 2)) {
                        DohRow(
                            order = index + 1,
                            value = endpoint,
                            // ⚠️ 最后一条**不可删除**：`dohEndpoints` 的语义为「空 = 使用内置默认」，
                            // 删除最后一条不会得到空列表，而是静默恢复为默认值。
                            onLongClick = if (endpoints.size > 1) {
                                { deleting = endpoint }
                            } else {
                                null
                            },
                        )
                    }
                }
                // 「添加一项」统一做成列表卡的最后一行，不做悬在卡片里的按钮（见 `SettingsActionRow`）。
                SettingsCard(SettingsCardPosition.LAST) {
                    SettingsActionRow(
                        title = "添加端点",
                        icon = Icons.Outlined.Add,
                        onClick = { adding = true },
                    )
                }
            }
        }
    }

    if (adding) {
        AddDohDialog(
            onDismiss = { adding = false },
            onAdd = { raw ->
                viewModel.addDohEndpoint(raw)
                adding = false
            },
        )
    }

    deleting?.let { target ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("删除这个端点？") },
            text = { Text(target) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.removeDohEndpoint(target)
                        deleting = null
                    },
                ) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { Text("取消") }
            },
        )
    }
}

/**
 * 端点列表中的一行：序号 + 地址。序号承载「自上而下依次尝试」的顺序语义。
 * [onLongClick] 为 `null` 时整行不可交互（即最后一条）；短按无响应。
 *
 * ⚠️ 几何参数对齐 `SettingsRowShell`（水平 16dp、垂直 8dp、最小 64dp）；分组内**不得绘制分割线**，
 * 行间距由 2dp 卡缝提供。**不得重新引入 `HorizontalDivider`**。
 */
@Composable
private fun DohRow(
    order: Int,
    value: String,
    onLongClick: (() -> Unit)?,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Sizes.SettingsRowMin)
            .then(
                if (onLongClick != null) {
                    Modifier.combinedClickable(
                        onClick = {},
                        onLongClickLabel = "删除",
                        onLongClick = onLongClick,
                    )
                } else {
                    Modifier
                },
            )
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "$order",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(ORDER_WIDTH),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(start = Spacing.sm),
        )
    }
}

/** 序号列的宽度。两位数以内足够。 */
private val ORDER_WIDTH = 16.dp

/**
 * 「添加端点」对话框。输入框 + 行内提示 + 确认键按校验结果禁用，与 `ui/common/GroupNameDialog.kt` 一致。
 *
 * ⚠️ 默认提示必须说明「不写协议时会自动补全」：否则输入 `doh.pub/dns-query` 后
 * 列表显示 `https://doh.pub/dns-query`，会被理解为内容遭到修改。
 */
@Composable
private fun AddDohDialog(onDismiss: () -> Unit, onAdd: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    // 界面与 ViewModel 均使用**同一**规范化函数判空，不会出现按钮可点却无法添加的情况。
    val normalized = normalizeDohEndpoint(text)
    val blank = text.isBlank()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加 DoH 端点") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                placeholder = { Text("doh.example.com/dns-query") },
                // ⚠️ 非空时回显规范化结果：不写协议会自动补 https://，不回显会被理解为内容被改了。
                supportingText = if (blank) {
                    null
                } else {
                    {
                        Text(
                            text = normalized ?: "地址无效",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
            )
        },
        confirmButton = {
            TextButton(
                onClick = { normalized?.let(onAdd) },
                enabled = normalized != null,
            ) { Text("添加") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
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

        else -> IconButton(onClick = onProbe) {
            Icon(Icons.Filled.Refresh, contentDescription = description)
        }
    }
}

/** 与 `IconButton` 默认尺寸一致。三种状态共用，切换状态时按钮不发生位移。 */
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
 */
@Composable
private fun ResetButton(enabled: Boolean, description: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(
            imageVector = Icons.Outlined.RestartAlt,
            contentDescription = description,
        )
    }
}

// ---------------- 折叠的说明文字 ----------------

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

private val DOH_HELP = """
仅在系统 DNS 失败时使用。

图片域名（wnacg.download 一类）本身就不存在于 DNS，靠的是上一页的域名替换，与 DoH 无关。
""".trimIndent()
