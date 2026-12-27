package com.nekotoon.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.nekotoon.app.data.backup.BackupPart
import com.nekotoon.app.data.backup.combineBackup
import com.nekotoon.app.data.repo.BackupPreview
import com.nekotoon.app.ui.common.AppDialog
import com.nekotoon.app.ui.common.formatClock
import com.nekotoon.app.ui.theme.Spacing

internal fun backupTimeLabel(date: String, times: Map<BackupPart, String>): String {
    val sharedTime = times.values.distinct().singleOrNull()
    val title = "云端备份 · $date"
    if (sharedTime != null) return "$title $sharedTime"
    return times.entries.joinToString(" · ", prefix = "$title\n") { (part, time) -> "${part.label} $time" }
}

/** 对比即将覆盖的文件，单独说明本次新增或跳过的文件。 */
@Composable
internal fun BackupOverwriteDialog(
    preview: BackupPreview,
    busy: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val parts = preview.cloud.keys
    if (parts.isEmpty()) return
    val cloud = combineBackup(preview.cloud)
    val local = combineBackup(preview.local.filterKeys { it in parts })
    val added = preview.local.keys - parts - preview.errors.keys
    val diff = preview.diff
    val times = preview.cloud.mapValues { (_, file) -> formatClock(file.exportedAt) }

    AppDialog(
        onDismissRequest = onDismiss,
        title = "覆盖${parts.joinToString("和") { it.label }}备份？",
        confirmText = "确认覆盖",
        confirmEnabled = !busy,
        destructive = diff.losesAnything,
        onConfirm = onConfirm,
        dismissText = "取消",
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Text(
                text = backupTimeLabel(preview.date.toString(), times),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            BackupComparison(overwriteRows(parts, cloud.counts(), local.counts(), diff))

            if (added.isNotEmpty()) {
                Text("同时新增${added.joinToString("和") { it.label }}备份。", style = MaterialTheme.typography.bodySmall)
            }
            preview.errors.forEach { (part, error) ->
                Text("${part.label}备份已跳过，$error", color = MaterialTheme.colorScheme.error)
            }
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                if (diff.losesAnything) {
                    Text(
                        text = "覆盖后将从云端移除 ${cloudOnlyLabel(diff)}。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Text(
                    text = if (diff.losesAnything) "本机数据和其他日期的备份不受影响。" else
                        "将用本机数据更新这份备份，其他日期不受影响。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
