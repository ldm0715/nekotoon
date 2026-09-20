package com.wnacgreader.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wnacgreader.app.data.net.RemoteBackup
import com.wnacgreader.app.data.repo.RestorePreview
import com.wnacgreader.app.ui.common.AppTopBar
import com.wnacgreader.app.ui.common.EmptyBox
import com.wnacgreader.app.ui.common.ErrorBox
import com.wnacgreader.app.ui.common.LoadingBox
import com.wnacgreader.app.ui.common.SettingsCard
import com.wnacgreader.app.ui.common.formatBytes
import com.wnacgreader.app.ui.theme.Spacing
import java.time.LocalDate
import kotlinx.coroutines.launch

/**
 * 从服务器上选一份备份恢复。**这里是恢复的唯一入口。**
 *
 * ## 为什么必须有这一页
 *
 * 恢复会往本地写东西。虽然合并**只增不删**，但它会带进一份旧快照里才有的收藏和分组，
 * 而 `addedAt` 用的是备份里的原值 —— 收藏列表的顺序也会跟着变。一次误触不该触发这件事。
 *
 * 所以页面上**没有任何「恢复最新那份」的快捷路径**：进「立即备份」那页只能找到一个
 * 「从备份恢复」的入口，跳到这里之后还得**自己点中某一行的某一天**。
 *
 * ## 确认框在「拉下来之后」才弹
 *
 * 点中一份 → 先 GET + 解码 → 用真实内容算出这次会改什么 → **然后**才弹确认框。
 * 这样框里那几行数字是这份文件的真实内容，而不是靠文件名猜的；文件坏了也在这之前
 * 就停下，本地一个字节都没动。
 */
@Composable
fun WebdavRestoreScreen(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val preview by viewModel.restorePreview.collectAsStateWithLifecycle()
    val notice by viewModel.webdavNotice.collectAsStateWithLifecycle()
    val running by viewModel.webdavRunning.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var loading by remember { mutableStateOf(true) }
    var failure by remember { mutableStateOf<String?>(null) }
    var backups by remember { mutableStateOf<List<RemoteBackup>>(emptyList()) }
    /** 正在拉取并解析哪一份（拉完才弹确认框）。 */
    var reading by remember { mutableStateOf<String?>(null) }

    suspend fun reload() {
        loading = true
        failure = null
        viewModel.listBackups().fold(
            onSuccess = { backups = it },
            onFailure = { failure = it.message ?: it.javaClass.simpleName },
        )
        loading = false
    }

    LaunchedEffect(Unit) { reload() }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(onBack = onBack, title = SettingsSection.WEBDAV_RESTORE.title)

        Box(Modifier.fillMaxSize()) {
            val error = failure
            when {
                loading -> LoadingBox()

                error != null -> ErrorBox(error, onRetry = { scope.launch { reload() } })

                backups.isEmpty() -> EmptyBox("服务器上还没有备份。先回上一页点「立即备份」。")

                else -> Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        text = "点一份开始恢复。恢复是**合并** —— 本地已有的收藏和分组不会被动，" +
                            "只往里补缺的。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(
                            start = Spacing.lg,
                            end = Spacing.lg,
                            top = Spacing.md,
                            bottom = Spacing.sm,
                        ),
                    )
                    SettingsCard(modifier = Modifier.padding(horizontal = Spacing.lg)) {
                        val today = LocalDate.now()
                        backups.forEachIndexed { index, backup ->
                            BackupRow(
                                backup = backup,
                                today = today,
                                busy = reading == backup.name || running != null,
                                showDivider = index != backups.lastIndex,
                                onClick = {
                                    reading = backup.name
                                    scope.launch {
                                        viewModel.previewBackup(backup.name)
                                        reading = null
                                    }
                                },
                            )
                        }
                    }
                    Text(
                        text = "备份一份都不删，一天一份 —— 攒得多了这一页会长，" +
                            "自己到网盘界面清理就行。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(Spacing.lg),
                    )
                }
            }
        }
    }

    preview?.let { pending ->
        RestoreConfirmDialog(
            preview = pending,
            busy = running != null,
            onConfirm = viewModel::confirmRestore,
            onDismiss = viewModel::dismissRestorePreview,
        )
    }

    notice?.let { text ->
        AlertDialog(
            onDismissRequest = viewModel::consumeWebdavNotice,
            title = { Text("从备份恢复") },
            text = { Text(text) },
            confirmButton = {
                TextButton(onClick = viewModel::consumeWebdavNotice) { Text("知道了") }
            },
        )
    }
}

@Composable
private fun BackupRow(
    backup: RemoteBackup,
    today: LocalDate,
    busy: Boolean,
    showDivider: Boolean,
    onClick: () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Surface(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy,
            color = Color.Transparent,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.lg, vertical = Spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = backupNameLabel(backup.name, today),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = buildString {
                            append(backup.name)
                            backup.sizeBytes?.let { append(" · ${formatBytes(it)}") }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (busy) {
                    Text(
                        text = "读取中…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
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
 * 恢复确认框。
 *
 * 四行数字**全部来自这份文件的真实内容**（[RestorePreview]），不是靠文件名猜的。
 * 最后一行必须写全：用户真正在赌的是「会不会删东西」，不说清楚他没法决定。
 */
@Composable
private fun RestoreConfirmDialog(
    preview: RestorePreview,
    busy: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val counts = preview.counts
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("从这份备份恢复？") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Text(
                    text = "${preview.name}（${formatBytes(preview.sizeBytes)}）",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = buildString {
                        append("这份备份里有收藏 ${preview.file.favorites.size} 本")
                        append("、分组 ${preview.file.groups.size} 个。\n")
                        append("· 新增收藏 ${counts.newFavorites} 本")
                        if (counts.existingFavorites > 0) {
                            append("，本地已有的 ${counts.existingFavorites} 本**不动**")
                        }
                        append("\n")
                        if (counts.newGroups > 0) append("· 新建分组 ${counts.newGroups} 个\n")
                        if (counts.reusedGroups > 0) {
                            append("· 有 ${counts.reusedGroups} 个同名分组会**合并**进去\n")
                        }
                        append("· **不会删除**任何现有的收藏或分组")
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = !busy) { Text("恢复") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
