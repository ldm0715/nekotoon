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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
 * 设置页：配色 / 显示级别 / 线路。
 *
 * 整页用一个 `LazyColumn` —— 之前是 `Column` 里塞 `LazyColumn`，
 * 后者会拿到无限高约束直接崩，只能靠 `weight` 兜住；铺平就没这问题了。
 */
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier,
) {
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val workMode by viewModel.workMode.collectAsStateWithLifecycle()
    val lines by viewModel.lines.collectAsStateWithLifecycle()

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
                title = "线路",
                hint = "当前：${lines.currentBase ?: "未选定"}\n" +
                    "图片域名：${lines.imgDomains.joinToString(" · ").ifEmpty { "无" }}" +
                    (lines.lastError?.let { "\n$it" } ?: ""),
            ) {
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
            }
        }

        items(lines.lines, key = { it.baseUrl }) { line ->
            LineRow(line, isCurrent = line.baseUrl == lines.currentBase)
        }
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
private fun LineRow(line: Line, isCurrent: Boolean) {
    Surface(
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
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = line.baseUrl,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = line.rttMs?.let { "$it ms" } ?: "不可达",
                style = MaterialTheme.typography.labelLarge,
                color = if (line.isReachable) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.error
                },
            )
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
