package com.nekotoon.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import com.nekotoon.app.data.backup.BackupFile
import com.nekotoon.app.data.backup.BackupPart
import com.nekotoon.app.data.repo.BackupDiff
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.diffAddedColor
import com.nekotoon.app.ui.theme.diffRemovedColor

/** 一份备份的四个读数。 */
internal data class BackupCounts(
    val favorites: Int,
    val groups: Int,
    val tags: Int,
    val tagGroups: Int,
)

internal fun BackupFile.counts() = BackupCounts(
    favorites = favorites.size,
    groups = groups.size,
    tags = tags.size,
    tagGroups = tagGroups.size,
)

internal data class OverwriteRow(
    val label: String,
    val before: Int,
    val after: Int,
    val added: Int,
    val removed: Int,
) {
    val values = listOf(before.toString(), after.toString(), added.deltaText(), removed.deltaText())

    private fun Int.deltaText() = if (this == 0) "—" else toString()
}

/** 同一行可能同时有新增和移除，不能只算总数差。 */
internal fun overwriteRows(
    parts: Set<BackupPart>,
    cloud: BackupCounts,
    local: BackupCounts,
    diff: BackupDiff,
): List<OverwriteRow> = buildList {
    if (BackupPart.FAVORITES in parts) {
        add(OverwriteRow("收藏", cloud.favorites, local.favorites, diff.localOnlyFavorites, diff.cloudOnlyFavorites))
        add(OverwriteRow("收藏分组", cloud.groups, local.groups, diff.localOnlyGroups, diff.cloudOnlyGroups))
    }
    if (BackupPart.TAGS in parts) {
        add(OverwriteRow("标签", cloud.tags, local.tags, diff.localOnlyTags, diff.cloudOnlyTags))
        add(OverwriteRow("标签分组", cloud.tagGroups, local.tagGroups, diff.localOnlyTagGroups, diff.cloudOnlyTagGroups))
    }
}

private val headings = listOf("云端", "覆盖后", "新增", "移除")

@Composable
internal fun BackupComparison(rows: List<OverwriteRow>) {
    val colors = MaterialTheme.colorScheme
    val muted = colors.onSurfaceVariant
    val accents = listOf(muted, colors.onSurface, diffAddedColor(), diffRemovedColor())
    val heading = MaterialTheme.typography.labelMedium
    val body = MaterialTheme.typography.bodySmall
    val number = body.copy(fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum")
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val labelWidth = rows.maxOf { measurer.measure(it.label, body).size.width }
    val valueWidth = maxOf(
        headings.maxOf { measurer.measure(it, heading).size.width },
        rows.maxOf { row -> row.values.maxOf { measurer.measure(it, number).size.width } },
    )
    val spacing = with(density) { Spacing.xs.roundToPx() }
    val labelSize = with(density) { (labelWidth + spacing).toDp() }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = AppShapes.Card,
        color = colors.surfaceContainerLow,
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(Spacing.md)) {
            // 大字体或长数字放不下时，让每个数值带上列名，按可用宽度换行。
            val compact = constraints.maxWidth < labelWidth + spacing + (valueWidth + spacing) * headings.size
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                if (!compact) {
                    Row(Modifier.fillMaxWidth().clearAndSetSemantics { }) {
                        Text("内容", Modifier.width(labelSize), style = heading, color = muted)
                        headings.forEach {
                            Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, style = heading, color = muted)
                        }
                    }
                    HorizontalDivider(thickness = Spacing.divider, color = colors.outlineVariant)
                }
                rows.forEachIndexed { index, row ->
                    if (index > 0 && (compact || index == 2)) {
                        HorizontalDivider(thickness = Spacing.divider, color = colors.outlineVariant)
                    }
                    val description = "${row.label}，云端${row.before}，覆盖后${row.after}，新增${row.added}，移除${row.removed}"
                    val modifier = Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = description }
                    if (compact) {
                        Column(modifier, verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                            Text(row.label, style = MaterialTheme.typography.titleSmall)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                            ) {
                                row.values.forEachIndexed { column, value ->
                                    if (value != "—") Text("${headings[column]} $value", style = number, color = accents[column])
                                }
                            }
                        }
                    } else {
                        Row(modifier) {
                            Text(row.label, Modifier.width(labelSize), style = body)
                            row.values.forEachIndexed { column, value ->
                                Text(
                                    text = value,
                                    modifier = Modifier.weight(1f),
                                    textAlign = TextAlign.Center,
                                    style = number,
                                    color = if (value == "—") colors.outline else accents[column],
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
