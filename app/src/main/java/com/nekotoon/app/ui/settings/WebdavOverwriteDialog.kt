package com.nekotoon.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import com.nekotoon.app.data.repo.BackupPreview
import com.nekotoon.app.ui.common.formatClock
import com.nekotoon.app.ui.theme.Spacing

/**
 * 覆盖确认框：**今天那份已经存在时**，写上去之前先让用户看清两边各有什么、会变多少。
 *
 * 备份是「今天一份」，覆盖的就是今天那一份 —— 而云端那份可能来自**另一台设备**
 * （今天早些时候传的），它的收藏这台机器上根本没有。不拦一道的话，按一下按钮
 * 那些收藏在今天的文件里就没了。
 *
 * ⚠️ 设置页与书架「收藏」列的同步键共用这一个框 —— 别在页面里另画一份。
 *
 * ## 版式：上面那份 → 下面那份 → 差异表
 *
 * 两张卡各看一边的存量；中间箭头指向写入方向；下面那张表把**这一次会加多少、减多少**
 * 直接写出来（绿加红减）。用户不用自己去比两边的数。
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
                BackupSnapshotCard(
                    title = "本机现在",
                    note = null,
                    counts = preview.local.counts(),
                )

                BackupDirectionArrow(label = "覆盖", upward = false)

                BackupSnapshotCard(
                    title = "云端今天那份",
                    // 只给时分：文件名就是今天，日期是重复的；它此刻的意义是
                    // 「今天几点写上去的」—— 一眼看出那是今天早些时候、可能来自另一台设备
                    note = "${formatClock(cloud.exportedAt)} 写入",
                    counts = cloud.counts(),
                    deltas = overwriteDeltas(diff),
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
