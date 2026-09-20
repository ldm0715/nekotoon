package com.wnacgreader.app.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.WorkInfo
import com.wnacgreader.app.data.download.DownloadMigrationWorker
import com.wnacgreader.app.ui.common.AppTextButton
import com.wnacgreader.app.ui.common.AppTopBar
import com.wnacgreader.app.ui.common.NoticeTone
import com.wnacgreader.app.ui.common.PrimaryButton
import com.wnacgreader.app.ui.common.SecondaryButton
import com.wnacgreader.app.ui.common.SettingSection
import com.wnacgreader.app.ui.common.WarningBanner
import com.wnacgreader.app.ui.theme.Spacing

/**
 * 下载位置。
 *
 * ## 为什么单独一页，不塞进「存储管理」
 *
 * 存储管理是**只读诊断页**（量一遍占用、改个缓存上限、清个缓存）。这里要在运行中
 * 改路径、要弹确认框、要显示一个可能失败要重试的迁移 —— 塞进去会把一个干净的页面
 * 变成状态机。而且那一页的 `LaunchedEffect(Unit) { remeasure() }` 会连带把
 * SAF 目录也遍历一遍，每次进页都跑。
 *
 * ## 迁移的进度只在这一页上
 *
 * **没有通知、没有前台服务**（理由见 `docs/changes/download-location-saf.md`）。
 * 迁移是可中断续跑的（判据全在磁盘上），被系统停掉不是数据事故 ——
 * 所以这里如实写「请保持应用在前台」，而不是去做一套通知基建。
 */
@Composable
fun DownloadLocationScreen(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val location by viewModel.downloadLocation.collectAsStateWithLifecycle()
    val label by viewModel.downloadLocationLabel.collectAsStateWithLifecycle()
    val work by viewModel.migration.collectAsStateWithLifecycle()

    var pickerFailed by remember { mutableStateOf(false) }
    var confirmTo by remember { mutableStateOf<PendingChoice?>(null) }
    var confirmingAbandon by remember { mutableStateOf(false) }

    // ⚠️ 输入传 `null`：`EXTRA_INITIAL_URI` 在多数 ROM 上**不生效**，
    // 为它写代码只是白白增加一个不工作的分支。
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let { viewModel.chooseDownloadTree(it) { pickerFailed = true } }
    }

    val migrat = location.migration

    Column(Modifier.fillMaxSize()) {
        AppTopBar(onBack = onBack, title = SettingsSection.DOWNLOAD_LOCATION.title)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            if (pickerFailed) {
                WarningBanner(
                    text = "这个文件夹拿不到写入权限，换一个再试。" +
                        "如果它在外置存储上，先确认存储卡还在。",
                    modifier = Modifier.padding(top = Spacing.sm),
                )
            }

            SettingSection(
                title = "当前位置",
                modifier = Modifier.padding(top = Spacing.sm),
                hint = "新下载的作品会存在这里。改到别的文件夹时，" +
                    "已经下好的内容也会一起搬过去 —— 原位置不留副本。",
            ) {
                LabeledRow(label = "位置", value = label, valueEmphasis = true)
                LabeledRow(label = "类型", value = if (location.treeUri == null) "应用私有目录" else "自定义文件夹")
                if (location.treeUri == null) {
                    HintRow("卸载应用会连同这些内容一起删除，也不会被系统备份。想留住就换到自己的文件夹。")
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.lg, vertical = Spacing.md),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                PrimaryButton(
                    // ⚠️ 迁移没结束之前不让改 —— pending 存的是**一对** (源, 目标)，
                    // 中途改目标会让「搬了一半的那本到底从哪来」变得说不清。
                    // 出口是先「放弃迁移」。
                    enabled = migrat == null,
                    onClick = { confirmTo = PendingChoice.ToFolder },
                ) { Text("选择文件夹") }

                SecondaryButton(
                    enabled = migrat == null && location.treeUri != null,
                    onClick = { confirmTo = PendingChoice.ToPrivate },
                ) { Text("恢复默认") }
            }

            if (migrat != null) {
                SettingSection(
                    title = "迁移",
                    modifier = Modifier.padding(top = Spacing.lg),
                    hint = "迁移期间下载队列会暂停，结束后自动继续。" +
                        "中途退出应用没关系 —— 下次打开会接着搬。",
                ) {
                    MigrationProgress(work = work, source = migrat.fromTreeUri, target = migrat.toTreeUri)

                    val failed = work?.state == WorkInfo.State.FAILED
                    if (failed) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
                            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                        ) {
                            AppTextButton(onClick = viewModel::retryMigration) { Text("重试") }
                            AppTextButton(onClick = { confirmingAbandon = true }) { Text("放弃迁移") }
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
                        ) {
                            AppTextButton(onClick = { confirmingAbandon = true }) { Text("放弃迁移") }
                        }
                    }
                }
            }
        }
    }

    confirmTo?.let { choice ->
        val targetLabel = when (choice) {
            PendingChoice.ToFolder -> "你选中的文件夹"
            PendingChoice.ToPrivate -> "应用私有目录"
        }
        AlertDialog(
            onDismissRequest = { confirmTo = null },
            title = { Text("把下载位置改到这里？") },
            text = {
                Text(
                    "已下载的作品会**复制**到$targetLabel，逐本核对无误之后才删除原位置的副本。" +
                        "所以过程中请保持应用在前台。\n\n" +
                        "⚠️ 请选一个**空文件夹** —— 应用的内容会直接铺在里面。" +
                        "要是选到相册目录，几百张页图会一起出现在系统相册里。\n\n" +
                        "⚠️ 新位置和原位置在同一块存储上时，复制期间会**同时**占着两份空间。",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmTo = null
                        when (choice) {
                            PendingChoice.ToFolder -> picker.launch(null)
                            PendingChoice.ToPrivate -> viewModel.resetDownloadTree()
                        }
                    },
                ) { Text("开始") }
            },
            dismissButton = { TextButton(onClick = { confirmTo = null }) { Text("取消") } },
        )
    }

    if (confirmingAbandon) {
        AlertDialog(
            onDismissRequest = { confirmingAbandon = false },
            title = { Text("放弃这次迁移？") },
            text = {
                Text(
                    "已经搬过去的部分会被删掉，原位置的内容保持不动，" +
                        "下载位置也还是原来那个。这个文件夹里你自己的文件不受影响。",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmingAbandon = false
                        viewModel.abandonMigration()
                    },
                ) { Text("放弃") }
            },
            dismissButton = { TextButton(onClick = { confirmingAbandon = false }) { Text("继续迁移") } },
        )
    }
}

@Composable
private fun MigrationProgress(work: WorkInfo?, source: String?, target: String?) {
    val state = work?.state
    val done = work?.progress?.getInt(DownloadMigrationWorker.KEY_DONE, 0) ?: 0
    val total = work?.progress?.getInt(DownloadMigrationWorker.KEY_TOTAL, 0) ?: 0
    val title = work?.progress?.getString(DownloadMigrationWorker.KEY_TITLE).orEmpty()
    val error = work?.outputData?.getString(DownloadMigrationWorker.KEY_ERROR)

    Text(
        text = when (state) {
            WorkInfo.State.FAILED -> "迁移失败"
            WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> "等待开始…"
            else -> "正在迁移"
        },
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(start = Spacing.lg, end = Spacing.lg, top = Spacing.md),
    )

    if (state != WorkInfo.State.FAILED) {
        LinearProgressIndicator(
            progress = { if (total > 0) done.toFloat() / total else 0f },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        )
        Text(
            text = buildString {
                append("$done / $total 本")
                if (title.isNotBlank()) append(" · $title")
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = Spacing.lg),
        )
    }

    if (!error.isNullOrBlank()) {
        WarningBanner(text = error, modifier = Modifier.padding(top = Spacing.sm))
    }

    HintRow(
        "从 ${sourceLabel(source)} 搬到 ${sourceLabel(target)}。" +
            "迁移期间请保持应用在前台；被打断也没关系，下次打开会接着搬。",
    )
}

private fun sourceLabel(treeUri: String?): String = if (treeUri == null) "应用私有目录" else "原来的文件夹"

private enum class PendingChoice { ToFolder, ToPrivate }

@Composable
private fun LabeledRow(label: String, value: String, valueEmphasis: Boolean = false) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = Spacing.md),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = if (valueEmphasis) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurface
            },
        )
    }
}

/** 卡片里的一段说明小字。同 `StorageScreen` 里那种"讲清楚代价"的写法。 */
@Composable
private fun HintRow(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(
            start = Spacing.lg,
            end = Spacing.lg,
            top = Spacing.sm,
            bottom = Spacing.md,
        ),
    )
}
