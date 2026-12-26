package com.nekotoon.app.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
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
import androidx.compose.ui.semantics.Role
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.data.api.dto.AlbumDetail
import com.nekotoon.app.data.api.dto.ChapterBrief
import com.nekotoon.app.data.db.DownloadVersion
import com.nekotoon.app.ui.theme.Spacing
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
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
    val versions = options.map { it.resolve(version) }
    val partial = versions.count { it != version }
    var acceptPartial by remember(version, options) { mutableStateOf(false) }
    val pages = options.sumOf { it.pages }
    val notify = LocalNotifier.current
    val sheet = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        ImmersiveDialogWindow()
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg).padding(bottom = Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("选择下载版本", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, "关闭") }
            }
            Column(
                modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                val count = if (options.size > 1) "已选 ${options.size} 话，" else ""
                if (pages > 0) GroupSheetHint("${count}共 $pages 页，原画约 ${formatBytes(estimatedBytes(pages))}")
                if (checking) GroupSheetHint("正在查询可下载的版本…")
                if (failed) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GroupSheetHint("未能更新版本，当前显示已有信息", Modifier.weight(1f))
                        SectionActionLink("重试", onClick = { failed = false }, emphasized = true)
                    }
                }
                Text("画面", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    FilterChip(
                        selected = version.colorStyle == null, onClick = { style = null },
                        label = { Text("原画") },
                    )
                    if (styles.isEmpty()) {
                        FilterChip(false, {}, { Text("AI 上色") }, enabled = false)
                    }
                    styles.forEach { key ->
                        FilterChip(
                            selected = version.colorStyle == key, onClick = { style = key },
                            label = { Text("AI 上色 · ${aiColorStyleLabel(key)}") },
                        )
                    }
                }
                Text("文字", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    FilterChip(!version.translated, { translate = false }, { Text("原文") })
                    FilterChip(version.translated, { translate = true }, { Text("AI 翻译") }, enabled = hasTranslation)
                }
                if (!checking && !failed && styles.isEmpty() && !hasTranslation) {
                    GroupSheetHint("暂无可下载的 AI 版本。")
                }
                if (version.colorStyle != null) GroupSheetHint("将额外保存上色图，未上色的页面仍显示原画。")
                if (version.translated) GroupSheetHint("译文单独保存，离线阅读时可以切换回原文。")
                if (partial > 0) {
                    versions.groupingBy { it }.eachCount().forEach { (choice, n) ->
                        GroupSheetHint("${choice.label()} · $n 话")
                    }
                    Row(
                        Modifier.fillMaxWidth().toggleable(acceptPartial, role = Role.Checkbox) { acceptPartial = it },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        Checkbox(checked = acceptPartial, onCheckedChange = null)
                        Text("有 $partial 话缺少所选版本，同意用原画或原文补足", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                GroupSheetHint("仅下载已有版本。加入队列后，请到下载页开始下载。")
            }
            PrimaryButton(
                modifier = Modifier.fillMaxWidth(),
                enabled = (!checking || !version.includesAi) && (partial == 0 || acceptPartial),
                onClick = {
                    onConfirm(version)
                    notify("已加入下载队列")
                },
            ) {
                Text(if (partial > 0) "加入队列 · ${options.size} 话" else "加入队列 · ${version.label()}")
            }
        }
    }
}
