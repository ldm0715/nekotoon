package com.wnacgreader.app.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import com.wnacgreader.app.ui.common.PageActionButton
import com.wnacgreader.app.ui.common.SettingsCard
import com.wnacgreader.app.ui.common.SettingsCardPosition
import com.wnacgreader.app.ui.common.SettingsContentCard
import com.wnacgreader.app.ui.common.SettingsGroup
import com.wnacgreader.app.ui.common.SettingsHeaderCard
import com.wnacgreader.app.ui.common.SettingsRow
import com.wnacgreader.app.ui.common.WarningBanner
import com.wnacgreader.app.ui.theme.Spacing

/**
 * 下载位置：当前位置与切换目标文件夹的入口。
 *
 * 独立成页 —— 本页需在运行中修改路径、弹确认框并展示可失败的迁移，并入只读的「存储管理」
 * 会使其承担状态机职责；迁移进度仅在本页展示，可中断续跑，被系统终止不构成数据事故。
 */
@Composable
fun DownloadLocationScreen(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val location by viewModel.downloadLocation.collectAsStateWithLifecycle()
    val label by viewModel.downloadLocationLabel.collectAsStateWithLifecycle()
    val work by viewModel.migration.collectAsStateWithLifecycle()

    var pickerFailed by remember { mutableStateOf(false) }
    var confirmTo by remember { mutableStateOf<PendingChoice?>(null) }
    var confirmingAbandon by remember { mutableStateOf(false) }

    // ⚠️ 参数传 `null`：`EXTRA_INITIAL_URI` 在多数 ROM 上不生效，为其增设分支不会被触发。
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let { viewModel.chooseDownloadTree(it) { pickerFailed = true } }
    }

    val migrat = location.migration

    Column(Modifier.fillMaxSize()) {
        AppTopBar(onBack = onBack, title = SettingsSection.DOWNLOAD_LOCATION.title)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                // 左右 16dp 由**页面**提供，卡片自身不带
                .padding(horizontal = Spacing.lg)
                .padding(bottom = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.xxl),
        ) {
            if (pickerFailed) {
                WarningBanner(
                    text = "该文件夹不可写，请更换。若位于外置存储，请确认存储卡已挂载。",
                )
            }

            // ⚠️ 分组与它的主动作按钮之间用 12dp，**比组间距 28dp 紧**：两者若同为 28dp，
            // 按钮夹在两组之间会看不出属于上面还是下面那一组。
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                SettingsGroup {
                    SettingsHeaderCard(
                        position = SettingsCardPosition.FIRST,
                        title = "当前位置",
                        subtitle = "更改位置会把已下载内容一并迁走，原位置不留副本。",
                        // 「恢复默认」是次级动作，放头卡右侧；主动作「选择文件夹」在组下方通栏。
                        // ⚠️ 始终显示、已是默认时置灰 —— 与线路页的 ResetButton 同一条约定：
                        // 「按钮不存在」和「当前已是默认」两种状态无法区分。
                        action = {
                            AppTextButton(
                                enabled = migrat == null && location.treeUri != null,
                                onClick = { confirmTo = PendingChoice.ToPrivate },
                            ) { Text("恢复默认") }
                        },
                    )
                    SettingsCard(SettingsCardPosition.MIDDLE) {
                        // 只读行：`onClick = null`，不显示尖括号且不可点击；「位置」以
                        // `valueEmphasis` 强调，它是本页的主项。
                        SettingsRow(
                            title = "位置",
                            valueText = label,
                            valueEmphasis = true,
                            onClick = null,
                        )
                    }
                    SettingsCard(
                        // 私有目录档位末尾另有一张说明卡，故「类型」不是末行
                        if (location.treeUri == null) {
                            SettingsCardPosition.MIDDLE
                        } else {
                            SettingsCardPosition.LAST
                        },
                    ) {
                        SettingsRow(
                            title = "类型",
                            valueText = if (location.treeUri == null) {
                                "应用私有目录"
                            } else {
                                "自定义文件夹"
                            },
                            onClick = null,
                        )
                    }
                    if (location.treeUri == null) {
                        SettingsCard(SettingsCardPosition.LAST) {
                            Text(
                                // ⚠️ 保留：卸载即删除是数据后果，从「应用私有目录」这个名字看不出来。
                                text = "卸载应用会一并删除这些内容。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(Spacing.lg),
                            )
                        }
                    }
                }

                // 页面级主动作：通栏、直接铺在页面底上，不再包一层卡片（见 `PageActionButton`）。
                // ⚠️ 迁移结束前不允许修改：pending 保存的是**一对**（源, 目标），
                // 中途更换目标会使已迁移条目的来源无法判定；退出路径是先「放弃迁移」。
                PageActionButton(
                    text = "选择文件夹",
                    enabled = migrat == null,
                    onClick = { confirmTo = PendingChoice.ToFolder },
                )
            }

            if (migrat != null) {
                val failed = work?.state == WorkInfo.State.FAILED
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                    SettingsGroup {
                        SettingsHeaderCard(
                            position = SettingsCardPosition.FIRST,
                            title = "迁移",
                            subtitle = "迁移期间下载暂停，中断后下次启动会继续。",
                            // 失败时的「重试」是次级动作，与其他页的头卡动作同一位置
                            action = if (failed) {
                                { AppTextButton(onClick = viewModel::retryMigration) { Text("重试") } }
                            } else {
                                null
                            },
                        )

                        SettingsContentCard(position = SettingsCardPosition.LAST) {
                            MigrationProgress(
                                work = work,
                                source = migrat.fromTreeUri,
                                target = migrat.toTreeUri,
                            )
                        }
                    }

                    // 破坏性动作用描边按钮，不用主色（同存储页的「清除图片缓存」）。
                    PageActionButton(
                        text = "放弃迁移",
                        primary = false,
                        onClick = { confirmingAbandon = true },
                    )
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
                // ⚠️ 两条数据后果必须保留：选到相册会污染系统相册；同盘迁移会临时占两份空间。
                Text(
                    "已下载的作品会复制到$targetLabel，核对无误后删除原副本。\n\n" +
                        "请选空文件夹，别选相册目录。同一块存储上复制期间会占两份空间。",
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
            text = { Text("已搬过去的部分会删掉，原位置不受影响。") },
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

/**
 * 迁移进度块：状态行 + 进度条 + 计数 + 来源/目标。
 *
 * ⚠️ 自身**不设左右内边距**：置于 [SettingsContentCard] 内，卡片已提供 16/12。
 * 改造前这里各元素自带 `padding(lg)`，与卡片的内边距叠成两层，是「样式不统一」的一处。
 */
@Composable
private fun MigrationProgress(work: WorkInfo?, source: String?, target: String?) {
    val state = work?.state
    val done = work?.progress?.getInt(DownloadMigrationWorker.KEY_DONE, 0) ?: 0
    val total = work?.progress?.getInt(DownloadMigrationWorker.KEY_TOTAL, 0) ?: 0
    val title = work?.progress?.getString(DownloadMigrationWorker.KEY_TITLE).orEmpty()
    val error = work?.outputData?.getString(DownloadMigrationWorker.KEY_ERROR)

    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Text(
            text = when (state) {
                WorkInfo.State.FAILED -> "迁移失败"
                WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> "等待开始…"
                else -> "正在迁移"
            },
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
        )

        if (state != WorkInfo.State.FAILED) {
            LinearProgressIndicator(
                progress = { if (total > 0) done.toFloat() / total else 0f },
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = buildString {
                    append("$done / $total 本")
                    if (title.isNotBlank()) append(" · $title")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (!error.isNullOrBlank()) {
            WarningBanner(text = error)
        }

        Text(
            text = "${sourceLabel(source)} → ${sourceLabel(target)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun sourceLabel(treeUri: String?): String = if (treeUri == null) "应用私有目录" else "原来的文件夹"

private enum class PendingChoice { ToFolder, ToPrivate }
