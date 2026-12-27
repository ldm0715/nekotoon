package com.nekotoon.app.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.data.api.dto.AlbumDetail
import com.nekotoon.app.data.api.dto.ChapterBrief
import com.nekotoon.app.data.db.DownloadVersion
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.tabletLayout
import kotlinx.coroutines.CancellationException

/** 列表和本地书架可能没有风格明细，仅在用户打开选择面板时补查。 */
internal val LocalDownloadDetail = staticCompositionLocalOf<suspend (Long) -> AlbumDetail> {
    { error("缺少详情数据源") }
}

data class DownloadSource(
    val aid: Long,
    val pages: Int,
    val translated: Boolean,
    val styles: List<String>,
) {
    fun withCompleted(translated: Boolean, styles: Set<String>) = copy(
        translated = this.translated || translated,
        styles = (this.styles + styles).distinct(),
    )

    fun resolve(version: DownloadVersion) = DownloadVersion(
        translated = translated && version.translated,
        colorStyle = version.colorStyle?.takeIf { it in styles },
    )
}

private fun colorChoices(hasColor: Boolean, style: String, styles: List<String>): List<String> =
    styles.ifEmpty {
        if (hasColor || style.isNotBlank()) listOf(style.trim().ifBlank { "default" }) else emptyList()
    }

internal fun AlbumBrief.downloadSource() =
    DownloadSource(id, pages, has_mtr, colorChoices(has_mcolor, mcolor_style, mcolor_styles))

internal fun AlbumDetail.downloadSource() =
    DownloadSource(id, pages, has_mtr, colorChoices(has_mcolor, mcolor_style, mcolor_styles))

internal fun ChapterBrief.downloadSource() =
    DownloadSource(id, pages, has_mtr, colorChoices(has_mcolor, mcolor_style, mcolor_styles))

internal fun DownloadVersion.label(): String {
    val art = colorStyle?.let { "上色 · ${aiColorStyleLabel(it)}" } ?: "原画"
    return "$art / " + if (translated) "AI 翻译" else "原文"
}

/** 一话同时缺少上色和翻译时只计一次。 */
internal fun List<DownloadSource>.fallbackMessage(version: DownloadVersion): String? {
    if (!version.includesAi) return null
    var affected = 0
    var missingColor = false
    var missingText = false
    for (source in this) {
        val actual = source.resolve(version)
        if (actual == version) continue
        affected++
        if (actual.colorStyle != version.colorStyle) missingColor = true
        if (actual.translated != version.translated) missingText = true
    }
    return when {
        affected == 0 -> null
        missingColor && missingText -> "${affected} 话缺少部分版本，用原画或原文补齐"
        missingColor -> "${affected} 话没有${aiColorStyleLabel(version.colorStyle.orEmpty())}，使用原画"
        else -> "${affected} 话没有译文，使用原文"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DownloadVersionSheet(
    sources: List<DownloadSource>,
    onConfirm: (DownloadVersion) -> Unit,
    onDismiss: () -> Unit,
    refresh: Boolean = false,
    initial: DownloadVersion = DownloadVersion(),
) {
    val aid = sources.first().aid
    val load = LocalDownloadDetail.current
    var latest by remember(aid) { mutableStateOf<DownloadSource?>(null) }
    var failed by remember(aid) { mutableStateOf(false) }
    val checking = refresh && latest == null && !failed
    LaunchedEffect(aid, checking) {
        if (!checking) return@LaunchedEffect
        try {
            latest = load(aid).downloadSource()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }
    val options = latest?.let { listOf(it) } ?: sources
    val styles = remember(options) { options.flatMap { it.styles }.distinct() }
    val hasTranslation = options.any { it.translated }
    var style by rememberSaveable(aid) { mutableStateOf(initial.colorStyle) }
    var translate by rememberSaveable(aid) { mutableStateOf(initial.translated) }
    val version = DownloadVersion(translate && hasTranslation, style?.takeIf { it in styles })
    val fallback = remember(options, version) { options.fallbackMessage(version) }
    var acceptPartial by remember(version, options) { mutableStateOf(false) }
    val pages = options.sumOf { it.pages }
    val summary = buildList {
        if (options.size > 1) add("${options.size} 话")
        if (pages > 0) {
            add("$pages 页")
            add("原画约 ${formatBytes(estimatedBytes(pages))}")
        }
    }.joinToString(" · ")
    val notify = LocalNotifier.current
    val padding = if (tabletLayout) PaddingValues() else PaddingValues(
        start = Spacing.lg, end = Spacing.lg, bottom = Spacing.lg,
    )
    FilterPicker(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        ImmersiveDialogWindow()
        Column(
            modifier = Modifier.fillMaxWidth().padding(padding),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    val originalOnly = !checking && !failed && styles.isEmpty() && !hasTranslation
                    Text(if (originalOnly) "下载原版" else "下载版本", style = MaterialTheme.typography.titleLarge)
                    if (summary.isNotEmpty()) GroupSheetHint(summary)
                }
                if (checking) {
                    CircularProgressIndicator(Modifier.size(Sizes.IconRow), strokeWidth = Spacing.hairline)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, "关闭", Modifier.size(Sizes.IconBar))
                }
            }
            if (failed || styles.isNotEmpty() || hasTranslation) {
                Column(
                    modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    if (failed) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            GroupSheetHint("版本更新失败", Modifier.weight(1f))
                            SectionActionLink("重试", onClick = { failed = false }, emphasized = true)
                        }
                    }
                    if (styles.isNotEmpty()) {
                        VersionRow("画面", AiColorIcon) {
                            VersionChoice("原画", version.colorStyle == null) { style = null }
                            styles.forEach { key ->
                                VersionChoice(aiColorStyleLabel(key), version.colorStyle == key) { style = key }
                            }
                        }
                    }
                    if (hasTranslation) {
                        VersionRow("文字", AiTranslateIcon) {
                            VersionChoice("原文", !version.translated) { translate = false }
                            VersionChoice("AI 翻译", version.translated) { translate = true }
                        }
                    }
                    if (fallback != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = Sizes.TouchTarget)
                                .clip(AppShapes.Chip)
                                .toggleable(acceptPartial, role = Role.Checkbox) { acceptPartial = it }
                                .padding(vertical = Spacing.sm),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        ) {
                            AppCheckbox(checked = acceptPartial)
                            Text(fallback, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            PrimaryButton(
                modifier = Modifier.fillMaxWidth(),
                enabled = (!checking || !version.includesAi) && (fallback == null || acceptPartial),
                onClick = {
                    onConfirm(version)
                    notify("已加入队列，可在下载页开始下载")
                },
            ) {
                Text("加入队列")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VersionRow(title: String, icon: ImageVector, choices: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Row(
            modifier = Modifier.heightIn(min = Sizes.TouchTarget),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(Sizes.IconRow))
            Text(title, style = MaterialTheme.typography.titleSmall)
        }
        FlowRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) { choices() }
    }
}

@Composable
private fun VersionChoice(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChipButton(label = label, selected = selected, onClick = onClick, arrow = null)
}
