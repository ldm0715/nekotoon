package com.nekotoon.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nekotoon.app.data.backup.BackupDay
import com.nekotoon.app.data.backup.BackupPart
import com.nekotoon.app.data.backup.backupFileName
import com.nekotoon.app.data.prefs.ShelfMode
import com.nekotoon.app.data.repo.ImportCounts
import com.nekotoon.app.data.repo.RestoreChanges
import com.nekotoon.app.data.repo.RestoreImpact
import com.nekotoon.app.data.repo.RestoreMode
import com.nekotoon.app.data.repo.RestorePreview
import com.nekotoon.app.ui.common.AppCheckbox
import com.nekotoon.app.ui.common.AppDialog
import com.nekotoon.app.ui.common.AppTextButton
import com.nekotoon.app.ui.common.EmptyBox
import com.nekotoon.app.ui.common.ErrorBox
import com.nekotoon.app.ui.common.GroupSheetHint
import com.nekotoon.app.ui.common.LoadingBox
import com.nekotoon.app.ui.common.SettingsCard
import com.nekotoon.app.ui.common.SettingsCardPosition
import com.nekotoon.app.ui.common.SettingsHeaderCard
import com.nekotoon.app.ui.common.SettingsOptionRow
import com.nekotoon.app.ui.common.SettingsRow
import com.nekotoon.app.ui.common.SettingsTopBar
import com.nekotoon.app.ui.common.formatClock
import com.nekotoon.app.ui.common.settingsCardPosition
import com.nekotoon.app.ui.common.toUiError
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.diffAddedColor
import com.nekotoon.app.ui.theme.diffRemovedColor
import java.time.LocalDate
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** 按日期展示新旧备份，仅在打开某一天时下载文件内容。 */
@Composable
fun WebdavRestoreScreen(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val preview by viewModel.restorePreview.collectAsStateWithLifecycle()
    val notice by viewModel.webdavNotice.collectAsStateWithLifecycle()
    val running by viewModel.webdavRunning.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val mode by viewModel.shelfMode.collectAsStateWithLifecycle()
    val official = mode == ShelfMode.OFFICIAL
    val labels = remember(mode) { mutableStateMapOf<LocalDate, String>() }
    val requests = remember { Semaphore(3) }

    var loading by remember { mutableStateOf(true) }
    // 存异常本身而不是它的 message：主句 / 详情两层要分开展示，见 `UiError`
    var failure by remember { mutableStateOf<Throwable?>(null) }
    var backups by remember { mutableStateOf<List<BackupDay>>(emptyList()) }
    /** 正在拉取并解析的备份名；解析完成后才弹出确认框。 */
    var reading by remember { mutableStateOf<LocalDate?>(null) }

    suspend fun reload() {
        loading = true
        failure = null
        viewModel.listBackups().fold(
            onSuccess = { backups = it },
            onFailure = { failure = it },
        )
        loading = false
    }

    LaunchedEffect(Unit) { reload() }

    fun open(day: BackupDay, legacyOnly: Boolean = false) {
        if (reading != null) return
        reading = day.date
        scope.launch {
            try {
                viewModel.previewBackup(day, legacyOnly)
            } finally {
                reading = null
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        SettingsTopBar(onBack = onBack, title = SettingsSection.WEBDAV_RESTORE.title)

        Box(Modifier.fillMaxSize()) {
            val error = failure
            when {
                loading -> LoadingBox()

                error != null -> ErrorBox(error.toUiError(), onRetry = { scope.launch { reload() } })

                backups.isEmpty() -> EmptyBox(
                    icon = Icons.Outlined.Backup,
                    title = "还没有备份",
                    description = "在「书架与同步」页进行 WebDAV 备份。",
                )

                else -> LazyColumn(
                    Modifier.fillMaxSize().padding(horizontal = Spacing.lg),
                ) {
                    item {
                        SettingsHeaderCard(
                            position = SettingsCardPosition.FIRST,
                            title = "选择日期",
                            subtitle = if (official) "官方书架只恢复标签。" else "选择备份后可完整恢复或合并到本机。",
                        )
                    }
                    val today = LocalDate.now()
                    itemsIndexed(backups, key = { _, day -> day.date.toString() }) { index, day ->
                        // 只查可见行的目录，旧版文件的实际内容留到预览时确认。
                        LaunchedEffect(day, mode) {
                            if (day.hasFolder && day.date !in labels) {
                                requests.withPermit {
                                    labels[day.date] = viewModel.listBackupParts(day.date).fold(
                                        onSuccess = { parts ->
                                            parts.joinToString(" · ") { it.label }.ifEmpty {
                                                if (official) "目录中无标签" else "目录中无备份"
                                            }
                                        },
                                        onFailure = { "点按查看备份" },
                                    )
                                }
                            }
                        }
                        val title = backupNameLabel(backupFileName(day.date), today)
                        SettingsCard(settingsCardPosition(index + 1, backups.size + 1)) {
                            SettingsRow(
                                title = if (title == day.date.toString()) title else "$title · ${day.date}",
                                subtitle = buildList {
                                    if (day.hasFolder) add(labels[day.date] ?: "正在查看目录…")
                                    if (day.hasLegacy) add("旧版备份")
                                }.joinToString(" · "),
                                valueText = if (reading == day.date) "读取中…" else null,
                                enabled = reading == null && running == null,
                                onClick = { open(day) },
                            )
                        }
                    }
                }
            }
        }
    }

    preview?.let { pending ->
        RestoreConfirmDialog(
            preview = pending,
            busy = running != null || reading != null,
            official = official,
            onLegacy = { open(pending.day, !pending.legacyOnly) },
            onConfirm = viewModel::confirmRestore,
            onDismiss = viewModel::dismissRestorePreview,
        )
    }

    notice?.let { text ->
        AppDialog(
            onDismissRequest = viewModel::consumeWebdavNotice,
            title = "从备份恢复",
            confirmText = "知道了",
            onConfirm = viewModel::consumeWebdavNotice,
            dismissText = null,
            onDismiss = null,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RestoreConfirmDialog(
    preview: RestorePreview,
    busy: Boolean,
    official: Boolean,
    onLegacy: () -> Unit,
    onConfirm: (RestorePreview, Set<BackupPart>, RestoreMode, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val remote = preview.remote
    val available = remote.files.keys.filterTo(linkedSetOf()) { !official || it == BackupPart.TAGS }
    val sources = available.associateWith { part ->
        val time = remote.files.getValue(part).exportedAt
        val source = if (part in remote.legacy) "旧版" else "新版"
        if (time > 0) "${formatClock(time)} · $source" else source
    }
    val sharedSource = sources.values.distinct().singleOrNull()
    var selected by remember(preview, official) { mutableStateOf<Set<BackupPart>>(available) }
    val mergeOnly = remote.requiresMerge(selected)
    var mode by remember(preview, official) {
        mutableStateOf(if (mergeOnly) RestoreMode.MERGE else RestoreMode.FULL)
    }
    var confirming by remember(preview, official) { mutableStateOf(false) }
    val needsConfirmation = preview.needsConfirmation(selected, mode)
    if (confirming && needsConfirmation) {
        AppDialog(
            onDismissRequest = { confirming = false },
            title = "确认移除本机数据？",
            confirmText = "完整恢复",
            confirmEnabled = !busy,
            destructive = true,
            onConfirm = { onConfirm(preview, selected, mode, true) },
            dismissText = "返回",
        ) {
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Text("恢复到 ${preview.day.date} 的备份后，以下本机数据将被移除，无法撤销。")
                selected.forEach { part ->
                    val impact = preview.impacts.getValue(part)
                    if (impact.hasRemovals) {
                        Text(removalMessage(part, impact), color = MaterialTheme.colorScheme.error)
                    }
                }
                GroupSheetHint("如需保留本机数据，请返回选择「合并恢复」。")
            }
        }
        return
    }
    AppDialog(
        onDismissRequest = onDismiss,
        title = "选择恢复内容",
        confirmText = if (needsConfirmation) "下一步" else "恢复",
        confirmEnabled = !busy && selected.isNotEmpty(),
        onConfirm = {
            if (needsConfirmation) confirming = true else onConfirm(preview, selected, mode, false)
        },
        dismissText = "取消",
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            GroupSheetHint(listOfNotNull(preview.day.date.toString(), sharedSource).joinToString(" · "))
            BackupPart.entries.forEach { part ->
                if (official && part == BackupPart.FAVORITES) return@forEach
                remote.errors[part]?.let { error ->
                    Text(
                        "${part.label}读取失败，$error",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (part !in available) return@forEach
                RestoreOption(
                    part = part,
                    source = sources[part].takeIf { sharedSource == null },
                    summary = restoreSummary(
                        part, remote.files.getValue(part).counts(), preview.counts,
                        if (mode == RestoreMode.FULL) preview.impacts.getValue(part) else null,
                    ),
                    checked = part in selected,
                    enabled = !busy,
                ) { checked ->
                    selected = if (checked) selected + part else selected - part
                    if (remote.requiresMerge(selected)) mode = RestoreMode.MERGE
                }
            }
            if (remote.errors.isEmpty() && BackupPart.TAGS !in available && preview.day.hasLegacy) {
                GroupSheetHint("这份备份不包含标签数据。")
            } else if (available.isEmpty() && remote.errors.isEmpty()) {
                GroupSheetHint(if (official) "这一天没有标签备份。" else "这一天没有可恢复的内容。")
            }
            if (preview.day.hasFolder && preview.day.hasLegacy) {
                AppTextButton(onClick = onLegacy, enabled = !busy, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text(if (preview.legacyOnly) "返回当天备份" else "单独查看旧版备份")
                }
            }
            if (available.isNotEmpty()) {
                SettingsOptionRow(
                    title = "完整恢复",
                    description = if (mergeOnly) "旧版仅含分组，只能合并" else "还原到备份时，移除本机多出的内容",
                    selected = mode == RestoreMode.FULL,
                    onClick = { mode = RestoreMode.FULL },
                    enabled = !busy && !mergeOnly,
                )
                SettingsOptionRow(
                    title = "合并恢复",
                    description = "只补充缺失内容，保留本机数据",
                    selected = mode == RestoreMode.MERGE,
                    onClick = { mode = RestoreMode.MERGE },
                    enabled = !busy,
                )
            }
        }
    }
}

internal data class RestoreSummary(
    val total: String,
    val change: String? = null,
    val rows: List<RestoreChangeRow> = emptyList(),
)

internal data class RestoreChangeRow(val label: String, val changes: RestoreChanges)

internal fun removalMessage(part: BackupPart, impact: RestoreImpact): String = buildList {
    val unit = if (part == BackupPart.FAVORITES) "本" else "个"
    if (impact.items.removed > 0) add("${impact.items.removed} $unit${part.label}")
    if (impact.groups.removed > 0) add("${impact.groups.removed} 个${part.label}分组")
}.joinToString("、")

internal fun restoreSummary(
    part: BackupPart,
    totals: BackupCounts,
    added: ImportCounts,
    impact: RestoreImpact? = null,
): RestoreSummary {
    val favorites = part == BackupPart.FAVORITES
    val items = if (favorites) totals.favorites else totals.tags
    val groups = if (favorites) totals.groups else totals.tagGroups
    val newItems = if (favorites) added.newFavorites else added.newTags
    val newGroups = if (favorites) added.newGroups else added.newTagGroups
    val unit = if (favorites) "本" else "个"
    val total = "$items $unit · $groups 个分组"
    if (impact != null) {
        if (impact.unchanged) return RestoreSummary(total, "无变化")
        val rows = buildList {
            if (!impact.items.unchanged) add(RestoreChangeRow(if (favorites) "作品" else "标签", impact.items))
            if (!impact.groups.unchanged) add(RestoreChangeRow("分组", impact.groups))
        }
        return RestoreSummary(total, rows = rows)
    }
    val change = when {
        newItems == 0 && newGroups == 0 -> "无新增"
        newItems == items && newGroups == groups -> "全部新增"
        else -> buildList {
            if (newItems > 0) add("$newItems $unit")
            if (newGroups > 0) add("$newGroups 个分组")
        }.joinToString("、", prefix = "预计新增 ")
    }
    return RestoreSummary(total, change)
}

@Composable
private fun RestoreOption(
    part: BackupPart,
    source: String?,
    summary: RestoreSummary,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val tint = if (checked) colors.primary else colors.onSurfaceVariant
    Surface(
        modifier = Modifier.fillMaxWidth().clip(AppShapes.Card)
            .toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = onCheckedChange),
        shape = AppShapes.Card,
        color = if (checked) colors.primary.copy(alpha = 0.08f) else colors.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Icon(
                    imageVector = if (part == BackupPart.FAVORITES) Icons.Outlined.FavoriteBorder else Icons.Outlined.Sell,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(Sizes.IconBar),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        Text(
                            text = part.label,
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.onSurface,
                            modifier = Modifier.align(Alignment.CenterVertically),
                        )
                        GroupSheetHint(summary.total, Modifier.align(Alignment.CenterVertically))
                    }
                    if (source != null) GroupSheetHint(source)
                    summary.change?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = tint) }
                }
                AppCheckbox(checked = checked)
            }
            if (summary.rows.isNotEmpty()) {
                HorizontalDivider(thickness = Spacing.divider, color = colors.outlineVariant)
                RestoreChangeTable(summary.rows, checked)
            }
        }
    }
}

@Composable
private fun RestoreChangeTable(rows: List<RestoreChangeRow>, checked: Boolean) {
    val colors = MaterialTheme.colorScheme
    val muted = colors.onSurfaceVariant
    val headings = listOf("新增", "变更", "移除")
    val accents = listOf(diffAddedColor(), colors.onSurface, diffRemovedColor())
    Row(Modifier.fillMaxWidth().clearAndSetSemantics { }) {
        Box(Modifier.weight(1f))
        headings.forEach { heading ->
            Text(
                text = heading,
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.labelMedium,
                color = muted,
            )
        }
    }
    rows.forEach { row ->
        val counts = with(row.changes) { listOf(added, changed, removed) }
        val description = headings.zip(counts).joinToString("，") { (label, value) -> "$label$value" }
        Row(
            modifier = Modifier.fillMaxWidth().clearAndSetSemantics {
                contentDescription = "${row.label}，$description"
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GroupSheetHint(row.label, Modifier.weight(1f))
            counts.forEachIndexed { index, count ->
                Text(
                    text = if (count == 0) "—" else count.toString(),
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleSmall,
                    color = when {
                        count == 0 -> colors.outline
                        !checked -> muted
                        else -> accents[index]
                    },
                )
            }
        }
    }
}
