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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import com.nekotoon.app.data.repo.BackupPreview
import com.nekotoon.app.ui.common.formatClock
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.cardContainer

/**
 * 覆盖确认框：**今天那份已经存在时**，写上去之前先让用户看清两边各有什么。
 *
 * 备份是「今天一份」，覆盖的就是今天那一份 —— 而云端那份可能来自**另一台设备**
 * （今天早些时候传的），它的收藏这台机器上根本没有。不拦一道的话，按一下按钮
 * 那些收藏在今天的文件里就没了。
 *
 * ⚠️ 设置页与书架「收藏」列的同步键共用这一个框 —— 别在页面里另画一份。
 *
 * ## 版式：上面那份 → 下面那份
 *
 * 两边各一张卡、读数左右对齐，中间一支向下的箭头 —— **箭头指的方向就是写入方向**
 * （本机那份盖到云端那份上）。云端多的那几项在右边标出来，方向也不用猜：
 * 用户扫一眼就知道自己会丢掉什么，不必去比两个数哪个大。
 *
 * ⚠️ 数字全部来自真实内容（[BackupPreview]）：云端那份是刚从服务器读回来解出来的，
 * 本地那份是按**点下去那一刻**的本地状态算出来的。不靠文件名或时间戳推断。
 *
 * ⚠️ **今天还没有那份时不弹这个框**（新增一份不丢东西），所以 [BackupPreview.cloud]
 * 在这里必然非空 —— `?: return` 只是把这条前提写在代码里。
 */
@Composable
internal fun BackupOverwriteDialog(
    preview: BackupPreview,
    busy: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val cloud = preview.cloud ?: return
    val diff = preview.diff

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("覆盖今天那份备份？") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                SnapshotCard(
                    title = "本机现在",
                    note = null,
                    favorites = preview.local.favorites.size,
                    groups = preview.local.groups.size,
                    tags = preview.local.tags.size,
                    tagGroups = preview.local.tagGroups.size,
                    lostFavorites = 0,
                    lostGroups = 0,
                    lostTags = 0,
                    lostTagGroups = 0,
                )

                OverwriteArrow()

                SnapshotCard(
                    title = "云端今天那份",
                    // 只给时分：文件名就是今天，日期是重复的；它此刻的意义是
                    // 「今天几点写上去的」—— 一眼看出那是今天早些时候、可能来自另一台设备
                    note = "${formatClock(cloud.exportedAt)} 写入",
                    favorites = cloud.favorites.size,
                    groups = cloud.groups.size,
                    tags = cloud.tags.size,
                    tagGroups = cloud.tagGroups.size,
                    lostFavorites = diff.cloudOnlyFavorites,
                    lostGroups = diff.cloudOnlyGroups,
                    lostTags = diff.cloudOnlyTags,
                    lostTagGroups = diff.cloudOnlyTagGroups,
                )

                Text(
                    text = if (diff.losesAnything) {
                        // 用户真正关心的：会丢什么。第一句说丢了什么，第二句说丢的范围
                        "云端有 ${cloudOnlyLabel(diff)}不在本机，覆盖后今天这份就没有它们了。" +
                            "其他日期的备份不受影响。"
                    } else {
                        // ⚠️ **只能说比对过的这几项。** 云端那份**会被覆盖掉**，这一点
                        // 不会因为它比本机少而变化；而且收藏的元数据快照、addedAt 这些
                        // 都没进比对 —— 写「不会丢东西」是把没验过的事说成验过了。
                        "云端那份的收藏、分组、标签与标签分组，本机都有。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (diff.losesAnything) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    textAlign = TextAlign.Center,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = !busy) { Text("覆盖") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/**
 * 一边的快照：标题（+ 副注）+ 两行读数。
 *
 * 底取 `cardContainer`，与对话框自己的容器色（M3 的 `surfaceContainerHigh`）差一档明度 ——
 * 这就是本项目里「卡在页面上」的层次手法，零阴影。
 *
 * @param lostFavorites / [lostGroups] / [lostTags] / [lostTagGroups] 这一边**多出来**的量，`0` = 不画。
 *   只给云端那一边传：用户要判断的是「云端有没有本机缺的东西」。
 */
@Composable
private fun SnapshotCard(
    title: String,
    note: String?,
    favorites: Int,
    groups: Int,
    tags: Int,
    tagGroups: Int,
    lostFavorites: Int,
    lostGroups: Int,
    lostTags: Int,
    lostTagGroups: Int,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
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
            SnapshotLine(label = "收藏", value = favorites, unit = "本", lost = lostFavorites)
            SnapshotLine(label = "分组", value = groups, unit = "个", lost = lostGroups)
            SnapshotLine(label = "标签", value = tags, unit = "个", lost = lostTags)
            SnapshotLine(label = "标签分组", value = tagGroups, unit = "个", lost = lostTagGroups)
        }
    }
}

/** 快照里的一行读数。右边那半只有真的多出来时才出现。 */
@Composable
private fun SnapshotLine(label: String, value: Int, unit: String, lost: Int) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "$label $value $unit",
            style = MaterialTheme.typography.bodyMedium,
        )
        if (lost > 0) {
            Text(
                text = "多 $lost $unit",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

/** 两张卡之间那支箭：**指向写入方向**（本机那份盖到云端那份上）。 */
@Composable
private fun OverwriteArrow() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = Icons.Filled.ArrowDownward,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(Sizes.IconRow),
        )
        Spacer(Modifier.width(Spacing.xs))
        Text(
            text = "覆盖",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
