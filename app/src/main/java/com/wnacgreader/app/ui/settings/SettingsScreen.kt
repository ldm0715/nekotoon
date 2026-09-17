package com.wnacgreader.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wnacgreader.app.data.net.Line
import com.wnacgreader.app.data.net.LinesUiState
import com.wnacgreader.app.data.prefs.ThemeMode
import com.wnacgreader.app.data.prefs.WorkMode

/**
 * 设置页：配色 / 显示级别 / 线路 / 图片线路 / DoH。
 *
 * 整页用一个 `LazyColumn` —— 之前是 `Column` 里塞 `LazyColumn`，
 * 后者会拿到无限高约束直接崩，只能靠 `weight` 兜住；铺平就没这问题了。
 * **新增区块同样必须是 `item {}` / `items()`，不要在里面嵌滚动容器。**
 */
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier,
) {
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val workMode by viewModel.workMode.collectAsStateWithLifecycle()
    val lines by viewModel.lines.collectAsStateWithLifecycle()
    val dohEndpoints by viewModel.dohEndpoints.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item("theme") {
            Section(
                title = "配色",
                hint = when (themeMode) {
                    ThemeMode.SYSTEM -> "跟随系统设置。"
                    ThemeMode.DARK -> "始终暗色：纯黑底、#1C1C1E 卡片。"
                    ThemeMode.LIGHT -> "始终亮色：灰底白卡片。"
                },
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = themeMode == mode,
                            onClick = { viewModel.setThemeMode(mode) },
                            label = { Text(mode.label()) },
                        )
                    }
                }
            }
        }

        item("workmode") {
            Section(
                title = "显示级别",
                hint = when (workMode) {
                    WorkMode.OFF -> "直接显示原图与原文标题。"
                    WorkMode.MOSAIC ->
                        "图片糊到认不出，标题显示为「作品 #id」。" +
                            "注意：原图仍会下载并缓存到本机。"
                    WorkMode.NO_IMAGES ->
                        "完全不发图片请求，只显示页码。本机不会留下任何图片内容。"
                },
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WorkMode.entries.forEach { mode ->
                        FilterChip(
                            selected = workMode == mode,
                            onClick = { viewModel.setWorkMode(mode) },
                            label = { Text(mode.label()) },
                        )
                    }
                }
            }
        }

        item("lines-header") {
            Section(
                title = "接口线路",
                hint = buildString {
                    append(if (lines.isPinned) "已固定：" else "自动择优：")
                    append(lines.currentBase ?: "未选定")
                    append("\n点某一条可以固定；固定后自动探测不会再改动它。")
                    lines.lastError?.let { append("\n$it") }
                },
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = viewModel::refreshLines,
                        enabled = !lines.probing,
                    ) {
                        if (lines.probing) {
                            CircularProgressIndicator(
                                modifier = Modifier.padding(end = 8.dp),
                                strokeWidth = 2.dp,
                            )
                        }
                        Text(if (lines.probing) "探测中…" else "重新探测")
                    }
                    OutlinedButton(
                        onClick = viewModel::resetLines,
                        enabled = lines.isPinned,
                    ) {
                        Text("回到自动")
                    }
                }
            }
        }

        items(lines.lines, key = { "api-${it.baseUrl}" }) { line ->
            LineRow(
                line = line,
                isCurrent = line.baseUrl == lines.currentBase,
                isPinned = line.baseUrl == lines.pinnedBase,
                probing = lines.probing,
                onClick = {
                    // 点已固定的那条 = 解除固定
                    if (line.baseUrl == lines.pinnedBase) {
                        viewModel.resetLines()
                    } else {
                        viewModel.selectLine(line.baseUrl)
                    }
                },
                onProbe = { viewModel.probeOne(line.baseUrl) },
            )
        }

        item("img-header") {
            Section(
                title = "图片线路",
                hint = buildString {
                    append("图片域名与接口线路是分开管的。")
                    append("\n首选项：")
                    append(lines.orderedImgDomains.firstOrNull() ?: "无")
                    if (lines.isImgPinned) append("（手动固定）") else append("（自动）")
                    append("\n图片域名是裸域名，实际请求会拼上原图的 subdomain。")
                },
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = viewModel::probeImgDomains,
                        enabled = !lines.probingImg,
                    ) {
                        if (lines.probingImg) {
                            CircularProgressIndicator(
                                modifier = Modifier.padding(end = 8.dp),
                                strokeWidth = 2.dp,
                            )
                        }
                        Text(if (lines.probingImg) "测速中…" else "测速")
                    }
                    OutlinedButton(
                        onClick = viewModel::resetImgDomain,
                        enabled = lines.isImgPinned,
                    ) {
                        Text("自动排序")
                    }
                }
            }
        }

        items(lines.imgDomains, key = { "img-$it" }) { domain ->
            ImgDomainRow(
                domain = domain,
                rttMs = lines.imgRtt[domain],
                isPreferred = lines.orderedImgDomains.firstOrNull() == domain,
                isPinned = lines.pinnedImgDomain == domain,
                onClick = {
                    if (lines.pinnedImgDomain == domain) {
                        viewModel.resetImgDomain()
                    } else {
                        viewModel.selectImgDomain(domain)
                    }
                },
            )
        }

        item("doh") { DohSection(dohEndpoints, viewModel) }
    }
}

@Composable
private fun Section(
    title: String,
    hint: String?,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        content()
        if (!hint.isNullOrBlank()) {
            Text(
                text = hint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LineRow(
    line: Line,
    isCurrent: Boolean,
    isPinned: Boolean,
    probing: Boolean,
    onClick: () -> Unit,
    onProbe: () -> Unit,
) {
    Surface(
        // Surface 自带 onClick 重载，不用再套一层 clickable
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = if (isCurrent) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = line.baseUrl,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = when {
                        isPinned -> "已固定 · 点按解除"
                        isCurrent -> "自动择优中的当前线路"
                        else -> "点按固定到此线路"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = line.rttMs?.let { "$it ms" } ?: "不可达",
                style = MaterialTheme.typography.labelLarge,
                color = if (line.isReachable) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.error
                },
            )
            TextButton(onClick = onProbe, enabled = !probing) { Text("测速") }
        }
    }
}

@Composable
private fun ImgDomainRow(
    domain: String,
    rttMs: Long?,
    isPreferred: Boolean,
    isPinned: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = if (isPreferred) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = domain,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = when {
                    rttMs != null -> "$rttMs ms"
                    isPreferred -> "使用中"
                    else -> "未测速"
                },
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (isPinned) {
                Text(
                    text = " 已固定",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun DohSection(
    endpoints: List<String>,
    viewModel: SettingsViewModel,
) {
    // 用 endpoints 做 key：外部改了（比如恢复默认）就重建输入框内容
    var text by remember(endpoints) { mutableStateOf(endpoints.joinToString(",")) }

    Section(
        title = "DoH 端点",
        hint = "只有系统 DNS 解析失败时才会用到。逗号分隔，从上到下尝试。\n" +
            "注意：wnacg.download 这类域名在 DNS 里根本不存在（NXDOMAIN），" +
            "DoH 也救不了 —— 图片能显示靠的是换域名，不是这里。",
    ) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { viewModel.setDohEndpoints(text.split(',').map(String::trim)) },
            ) {
                Text("保存")
            }
            OutlinedButton(onClick = viewModel::resetDohEndpoints) { Text("恢复默认") }
        }
    }
}

private fun ThemeMode.label(): String = when (this) {
    ThemeMode.SYSTEM -> "跟随系统"
    ThemeMode.DARK -> "暗色"
    ThemeMode.LIGHT -> "亮色"
}

private fun WorkMode.label(): String = when (this) {
    WorkMode.OFF -> "正常"
    WorkMode.MOSAIC -> "马赛克"
    WorkMode.NO_IMAGES -> "不出图"
}
