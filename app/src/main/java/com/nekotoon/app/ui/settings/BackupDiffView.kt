package com.nekotoon.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.nekotoon.app.data.backup.BackupFile
import com.nekotoon.app.data.repo.BackupDiff
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.cardContainer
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

private fun BackupDiff.localOnly() = BackupCounts(
    favorites = localOnlyFavorites,
    groups = localOnlyGroups,
    tags = localOnlyTags,
    tagGroups = localOnlyTagGroups,
)

private fun BackupDiff.cloudOnly() = BackupCounts(
    favorites = cloudOnlyFavorites,
    groups = cloudOnlyGroups,
    tags = cloudOnlyTags,
    tagGroups = cloudOnlyTagGroups,
)

/**
 * 一组行内差值。[removedIsLoss] 跟着方向走：覆盖是**真的删掉**（红），
 * 恢复是**本机独有、会保留**（中性「保留」）—— 同一个数在两种操作里后果不同。
 */
internal data class BackupDeltas(
    val added: BackupCounts,
    val removed: BackupCounts,
    val removedIsLoss: Boolean,
)

/** 本机 → 云端：本机独有的会写上去，云端独有的会被替换掉。 */
internal fun overwriteDeltas(diff: BackupDiff) = BackupDeltas(
    added = diff.localOnly(),
    removed = diff.cloudOnly(),
    removedIsLoss = true,
)

/** 云端 → 本机：云端独有的会新增，本机独有的一份都不会动。 */
internal fun restoreDeltas(diff: BackupDiff) = BackupDeltas(
    added = diff.cloudOnly(),
    removed = diff.localOnly(),
    removedIsLoss = false,
)

/**
 * 一侧的快照：标题（+ 副注）+ 四行读数。
 *
 * [deltas] 只给**即将被改写的那一侧**传：上传时是云端卡，拉取时是本机卡。
 * 差值直接画在对应数据行的右边，不再另起一块表。
 */
@Composable
internal fun BackupSnapshotCard(
    title: String,
    note: String?,
    counts: BackupCounts,
    modifier: Modifier = Modifier,
    deltas: BackupDeltas? = null,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = AppShapes.Card,
        color = MaterialTheme.colorScheme.cardContainer,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                note?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            SnapshotLine("收藏", counts.favorites, "本", deltas?.added?.favorites ?: 0, deltas?.removed?.favorites ?: 0, deltas?.removedIsLoss ?: true)
            SnapshotLine("分组", counts.groups, "个", deltas?.added?.groups ?: 0, deltas?.removed?.groups ?: 0, deltas?.removedIsLoss ?: true)
            SnapshotLine("标签", counts.tags, "个", deltas?.added?.tags ?: 0, deltas?.removed?.tags ?: 0, deltas?.removedIsLoss ?: true)
            SnapshotLine("标签分组", counts.tagGroups, "个", deltas?.added?.tagGroups ?: 0, deltas?.removed?.tagGroups ?: 0, deltas?.removedIsLoss ?: true)
        }
    }
}

/**
 * 一行读数。右侧是变化量：`+N` 绿、`-N` 红（覆盖）或 `N 保留`（恢复）。
 *
 * 两边都为 0 时不画任何东西 —— 行本身已经在左边的读数里。
 */
@Composable
private fun SnapshotLine(
    label: String,
    value: Int,
    unit: String,
    added: Int,
    removed: Int,
    removedIsLoss: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = "$label $value $unit", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.weight(1f))
        if (added > 0) {
            Text(
                text = "+$added $unit",
                style = MaterialTheme.typography.labelMedium,
                color = diffAddedColor(),
            )
        }
        if (removed > 0) {
            Spacer(Modifier.width(Spacing.md))
            if (removedIsLoss) {
                Text(
                    text = "-$removed $unit",
                    style = MaterialTheme.typography.labelMedium,
                    color = diffRemovedColor(),
                )
            } else {
                Text(
                    text = "$removed ${unit}保留",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * 两张卡之间的方向箭头。**箭头指着写入方向**：
 * 备份是本机盖到云端（向下），恢复是云端写进本机（向上）。
 */
@Composable
internal fun BackupDirectionArrow(label: String, upward: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = if (upward) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(Sizes.IconRow),
        )
        Spacer(Modifier.width(Spacing.xs))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
