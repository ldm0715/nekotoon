package com.wnacgreader.app.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wnacgreader.app.data.prefs.ThemeMode
import com.wnacgreader.app.data.prefs.WorkMode
import com.wnacgreader.app.ui.common.AppTopBar
import com.wnacgreader.app.ui.common.SettingsCard
import com.wnacgreader.app.ui.theme.Spacing

/**
 * 设置二级页的分发。每一项对应一个独立页面，各自带顶栏（返回 + 标题 + 自己的动作）。
 *
 * 顶栏由**各页自己**画而不是这里统一画 —— 网络那几页的右上角要放 ⓘ 和 ↻，
 * 外观那两页不需要，动作项本来就不同。
 */
@Composable
fun SettingsDetailScreen(
    section: SettingsSection,
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize()) {
        when (section) {
            SettingsSection.THEME -> ThemeSection(viewModel, onBack)
            SettingsSection.WORK_MODE -> WorkModeSection(viewModel, onBack)
            SettingsSection.API_LINES -> ApiLinesSection(viewModel, onBack)
            SettingsSection.IMG_LINES -> ImgLinesSection(viewModel, onBack)
            SettingsSection.DOH -> DohSection(viewModel, onBack)
        }
    }
}

// ---------------- 外观 ----------------

@Composable
private fun ThemeSection(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize()) {
        AppTopBar(onBack = onBack, title = SettingsSection.THEME.title)
        // ⚠️ 单选行必须装在卡片里 —— 直接铺在页面灰底上就是一堆悬空的文字，
        // 和主页面 / 网络那几个二级页不是一个东西。见 SettingsCard 的说明。
        SettingsCard(modifier = Modifier.padding(top = Spacing.sm)) {
            ThemeMode.entries.forEachIndexed { index, mode ->
                ChoiceRow(
                    title = mode.label(),
                    description = when (mode) {
                        ThemeMode.SYSTEM -> "跟随系统的深色设置。"
                        ThemeMode.DARK -> "始终暗色。"
                        ThemeMode.LIGHT -> "始终亮色。"
                    },
                    selected = themeMode == mode,
                    onClick = { viewModel.setThemeMode(mode) },
                    showDivider = index < ThemeMode.entries.lastIndex,
                )
            }
        }
    }
}

@Composable
private fun WorkModeSection(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val workMode by viewModel.workMode.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize()) {
        AppTopBar(onBack = onBack, title = SettingsSection.WORK_MODE.title)
        SettingsCard(modifier = Modifier.padding(top = Spacing.sm)) {
            // 每个选项自己带说明，比在底下挂一段公共提示清楚 ——
            // 三个档的差别本来就不在「是什么」而在「代价是什么」
            WorkMode.entries.forEachIndexed { index, mode ->
                ChoiceRow(
                    title = mode.label(),
                    description = when (mode) {
                        WorkMode.OFF -> "直接显示原图与原文标题。"
                        WorkMode.MOSAIC ->
                            "图片糊到认不出，标题显示为「作品 #id」。" +
                                "注意：原图仍会下载并缓存到本机。"
                        WorkMode.NO_IMAGES ->
                            "完全不发图片请求，只显示页码。本机不会留下任何图片内容。"
                    },
                    selected = workMode == mode,
                    onClick = { viewModel.setWorkMode(mode) },
                    showDivider = index < WorkMode.entries.lastIndex,
                )
            }
        }
    }
}

// ---------------- 共用件 ----------------

/**
 * 单选行。整行可点（`RadioButton` 的 `onClick` 传 `null`，
 * 让点击落在外层 `Surface` 上，否则会有两套涟漪叠在一起）。
 */
@Composable
internal fun ChoiceRow(
    title: String,
    description: String?,
    selected: Boolean,
    onClick: () -> Unit,
    showDivider: Boolean = false,
) {
    Column(Modifier.fillMaxWidth()) {
        Surface(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth(),
            color = Color.Transparent,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = Spacing.sm,
                        end = Spacing.lg,
                        top = Spacing.md,
                        bottom = Spacing.md,
                    ),
                verticalAlignment = Alignment.Top,
            ) {
                RadioButton(selected = selected, onClick = null)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = Spacing.xs),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                    if (!description.isNullOrBlank()) {
                        Text(
                            text = description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        if (showDivider) {
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.padding(start = Spacing.lg),
            )
        }
    }
}

/**
 * 顶栏上的 ⓘ 按钮。点开是个对话框，装那些**只对排障有用、对日常使用是噪声**的说明。
 * 之前它们是常驻正文，把真正的设置项挤到屏幕外。
 */
@Composable
internal fun HelpDialogButton(text: String) {
    var open by remember { mutableStateOf(false) }

    IconButton(onClick = { open = true }) {
        Icon(
            imageVector = Icons.Filled.Info,
            contentDescription = "说明",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text("说明") },
            text = { Text(text, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                TextButton(onClick = { open = false }) { Text("知道了") }
            },
        )
    }
}

/** 二级页正文顶部的状态说明。信息密度比正文低一档。 */
@Composable
internal fun SectionStatusText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(
            start = Spacing.lg,
            end = Spacing.lg,
            top = Spacing.sm,
            bottom = Spacing.md,
        ),
    )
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
