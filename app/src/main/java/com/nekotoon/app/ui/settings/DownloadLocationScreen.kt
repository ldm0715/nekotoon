package com.nekotoon.app.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.WorkInfo
import com.nekotoon.app.data.download.DownloadMigrationWorker
import com.nekotoon.app.ui.common.AppTextButton
import com.nekotoon.app.ui.common.AppTopBar
import com.nekotoon.app.ui.common.LocalNotifier
import com.nekotoon.app.ui.common.PageActionButton
import com.nekotoon.app.ui.common.RowChevron
import com.nekotoon.app.ui.common.SettingsActionRow
import com.nekotoon.app.ui.common.SettingsCard
import com.nekotoon.app.ui.common.SettingsCardPosition
import com.nekotoon.app.ui.common.SettingsContentCard
import com.nekotoon.app.ui.common.SettingsGroup
import com.nekotoon.app.ui.common.SettingsHeaderCard
import com.nekotoon.app.ui.common.SettingsValueBadge
import com.nekotoon.app.ui.common.WarningBanner
import com.nekotoon.app.ui.theme.Spacing

/**
 * 下载位置。两行：**恢复默认位置**（上）与**选择文件夹**（下）。
 *
 * 「文件到底放哪儿」由「选择文件夹」那一行的副标题直接回答（就是路径本身），
 * 「哪一档」则由标题行右端的小标记给出 —— 原先这两件事各占一整行。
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
    val notify = LocalNotifier.current

    /**
     * 本次由**本页**发起的迁移，完成时要报的那句话。
     *
     * 判据只能用「`migration` 从非空落回 `null`」：迁移在 Worker 里跑，成功与否本页看不到
     * 返回值。失败时 `migration` **保持非空**（失败横幅就画在 `migrat != null` 那一支里，
     * 还挂着「重试」），所以那种情况落不到这里。放弃迁移要**先清掉它**，否则会被报成成功。
     *
     * 文案不带目标名：目标名要等 DataStore 回流，与 `migrat` 落回 `null` 不保证同帧，
     * 读到的可能还是旧位置。位置那一行的副标题本来就写着新路径。
     */
    var pendingDone by remember { mutableStateOf<String?>(null) }

    // ⚠️ 参数传 `null`：`EXTRA_INITIAL_URI` 在多数 ROM 上不生效，为其增设分支不会被触发。
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let {
            pendingDone = "已迁移到新位置"
            viewModel.chooseDownloadTree(it) {
                // 取不到写权限时迁移根本没开始，把上面那句一起撤掉
                pendingDone = null
                pickerFailed = true
            }
        }
    }

    val migrat = location.migration
    val isPrivate = location.treeUri == null

    LaunchedEffect(migrat) {
        val done = pendingDone ?: return@LaunchedEffect
        if (migrat == null) {
            pendingDone = null
            notify(done)
        }
    }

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

            SettingsGroup {
                SettingsCard(SettingsCardPosition.FIRST) {
                    // ⚠️ 始终显示、已在私有目录时置灰 —— 与线路页的 ResetButton 同一条约定：
                    // 「按钮不存在」和「当前已是默认」两种状态无法区分。
                    // ⚠️ 迁移结束前不允许修改：pending 保存的是**一对**（源, 目标），
                    // 中途更换会使已迁移条目的来源无法判定；退出路径是先「放弃迁移」。
                    SettingsActionRow(
                        title = "恢复默认位置",
                        icon = Icons.Outlined.Restore,
                        // ⚠️ 保留：卸载即删除是数据后果，从「应用私有目录」这个名字看不出来。
                        // 挂在**这一行**上而不是另起一张说明卡：这一行就是「搬去私有目录」
                        // 这个动作本身。
                        subtitle = "卸载应用会一并删除已下载的作品。",
                        enabled = migrat == null && !isPrivate,
                        trailing = { RowChevron(enabled = migrat == null && !isPrivate) },
                        onClick = { confirmTo = PendingChoice.ToPrivate },
                    )
                }
                SettingsCard(SettingsCardPosition.LAST) {
                    SettingsActionRow(
                        title = "选择文件夹",
                        icon = Icons.Outlined.FolderOpen,
                        // 副标题就是路径本身 —— 这一行要回答的就是「文件放在哪儿」
                        subtitle = label,
                        titleTrailing = {
                            SettingsValueBadge(downloadKindLabel(location.treeUri))
                        },
                        enabled = migrat == null,
                        trailing = { RowChevron(enabled = migrat == null) },
                        onClick = { confirmTo = PendingChoice.ToFolder },
                    )
                }
            }

            if (migrat != null) {
                val failed = work?.state == WorkInfo.State.FAILED
                // 破坏性动作与它所属的分组之间用 12dp，比组间距 28dp 紧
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

                    // 不用主色（破坏性动作不抢主色），但要是**实心**的 ——
                    // 描边按钮在设置页会被读成「不能点」，同存储页的「清除图片缓存」。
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
                            PendingChoice.ToPrivate -> {
                                pendingDone = "已迁回应用私有目录"
                                viewModel.resetDownloadTree()
                            }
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
                        // 先清掉「完成时要报的那句话」，否则 migration 落回 null 时
                        // 上面那个 `LaunchedEffect` 会把放弃报成迁移成功
                        pendingDone = null
                        viewModel.abandonMigration()
                        notify("已放弃迁移")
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

/**
 * 下载位置的「档位」文案。**全项目唯一一份** —— 设置主页那一行的取值与
 * 本页「选择文件夹」行右端的小标记共用它，两边各写一遍迟早会不一致。
 *
 * ⚠️ 路径（`内部存储 / Documents / wnacg`）**不进主页那一行**：长字符串会把标题挤没，
 * 而它只有在这一页的副标题上才读得懂。
 */
internal fun downloadKindLabel(treeUri: String?): String =
    if (treeUri == null) "应用私有目录" else "自定义文件夹"
