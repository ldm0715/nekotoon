package com.nekotoon.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nekotoon.app.data.net.RemoteBackup
import com.nekotoon.app.data.repo.RestorePreview
import com.nekotoon.app.ui.common.AppTopBar
import com.nekotoon.app.ui.common.EmptyBox
import com.nekotoon.app.ui.common.ErrorBox
import com.nekotoon.app.ui.common.LoadingBox
import com.nekotoon.app.ui.common.SettingsCard
import com.nekotoon.app.ui.common.SettingsCardPosition
import com.nekotoon.app.ui.common.SettingsGroup
import com.nekotoon.app.ui.common.SettingsHeaderCard
import com.nekotoon.app.ui.common.SettingsRow
import com.nekotoon.app.ui.common.formatBytes
import com.nekotoon.app.ui.common.settingsCardPosition
import com.nekotoon.app.ui.common.toUiError
import com.nekotoon.app.ui.theme.Spacing
import java.time.LocalDate
import kotlinx.coroutines.launch

/**
 * 从服务器上选择一份备份恢复，**本页是恢复的唯一入口**：不提供「恢复最新那份」的
 * 快捷路径，必须点选具体行 —— 合并**只增不删**，但会引入旧快照中的收藏与分组，且
 * 顺序随之改变，不应由误触触发。
 *
 * 点选后先 GET 并解码，**以真实内容计算完毕才弹出确认框**：文件损坏时在此之前中止，
 * 本地不做任何改动。
 */
@Composable
fun WebdavRestoreScreen(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val preview by viewModel.restorePreview.collectAsStateWithLifecycle()
    val notice by viewModel.webdavNotice.collectAsStateWithLifecycle()
    val running by viewModel.webdavRunning.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var loading by remember { mutableStateOf(true) }
    // 存异常本身而不是它的 message：主句 / 详情两层要分开展示，见 `UiError`
    var failure by remember { mutableStateOf<Throwable?>(null) }
    var backups by remember { mutableStateOf<List<RemoteBackup>>(emptyList()) }
    /** 正在拉取并解析的备份名；解析完成后才弹出确认框。 */
    var reading by remember { mutableStateOf<String?>(null) }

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

    Column(Modifier.fillMaxSize()) {
        AppTopBar(onBack = onBack, title = SettingsSection.WEBDAV_RESTORE.title)

        Box(Modifier.fillMaxSize()) {
            val error = failure
            when {
                loading -> LoadingBox()

                error != null -> ErrorBox(error.toUiError(), onRetry = { scope.launch { reload() } })

                backups.isEmpty() -> EmptyBox(
                    icon = Icons.Outlined.Backup,
                    title = "还没有备份",
                    description = "在「WebDAV 备份」页把收藏传上去。",
                )

                // 与其余二级页同一骨架：左右 16dp 由页面提供、组间 28dp。
                else -> Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = Spacing.lg)
                        .padding(bottom = Spacing.xl),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xxl),
                ) {
                    SettingsGroup {
                        SettingsHeaderCard(
                            position = SettingsCardPosition.FIRST,
                            title = "选择一份",
                            // ⚠️ 保留「只增不删」：这是恢复的数据后果，用户点之前必须知道。
                            subtitle = "恢复只增不删，不动本地已有的收藏。",
                        )
                        val today = LocalDate.now()
                        backups.forEachIndexed { index, backup ->
                            val busy = reading == backup.name || running != null
                            SettingsCard(settingsCardPosition(index + 1, backups.size + 1)) {
                                // 每份备份一行：标题是相对日期，副标题是文件名与大小。
                                // 读取中把右侧尖括号换成「读取中…」，由 valueText 表达。
                                SettingsRow(
                                    title = backupNameLabel(backup.name, today),
                                    subtitle = buildString {
                                        append(backup.name)
                                        backup.sizeBytes?.let { append(" · ${formatBytes(it)}") }
                                    },
                                    valueText = if (busy) "读取中…" else null,
                                    enabled = !busy,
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
                    }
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

/**
 * 恢复确认框。各行数字**全部来自该文件的真实内容**（[RestorePreview]），不由文件名推断。
 *
 * 版式与覆盖确认框同构：两边存量 → 方向箭头 → 「恢复后」差异表。
 * ⚠️ 恢复是**合并（只增不删）**，所以差异表里本机独有的那部分是中性的「保留」，
 * 不是红色减少 —— 把它画成红色等于说了一句不会发生的事。
 */
@Composable
private fun RestoreConfirmDialog(
    preview: RestorePreview,
    busy: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("从这份备份恢复？") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Text(
                    text = "${preview.name}（${formatBytes(preview.sizeBytes)}）",
                    style = MaterialTheme.typography.bodyMedium,
                )
                BackupSnapshotCard(
                    title = "本机现在",
                    note = null,
                    counts = preview.local.counts(),
                    deltas = restoreDeltas(preview.diff),
                )
                BackupDirectionArrow(label = "恢复", upward = true)
                BackupSnapshotCard(
                    title = "云端这份",
                    note = null,
                    counts = preview.file.counts(),
                )
                Text(
                    // ⚠️ 不得省略：用户真正关心的是「会不会删我的东西」。
                    text = "恢复只增不删：云端多出来的会加进本机，本机独有的内容会保留。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = !busy) { Text("恢复") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
