package com.nekotoon.app.ui.update

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import com.nekotoon.app.data.repo.ReleaseInfo
import com.nekotoon.app.ui.common.AppTextButton
import com.nekotoon.app.ui.common.GroupScroll
import com.nekotoon.app.ui.common.MarkdownBody
import com.nekotoon.app.ui.common.PrimaryButton
import com.nekotoon.app.ui.common.SecondaryButton
import com.nekotoon.app.ui.common.SHEET_PADDING
import com.nekotoon.app.ui.common.TonalButton
import com.nekotoon.app.ui.common.formatDate
import com.nekotoon.app.ui.common.sheetAlign
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.cardContainer

/**
 * 发现新版时的弹层：头部（版本变化 + 日期）+ 更新说明（Markdown）+ 四个动作。
 *
 * ## 为什么是 `ModalBottomSheet` 而不是 `AlertDialog`
 *
 * 说明可能很长。本项目所有 `AlertDialog` 的 `text` 槽都是短文本，**没有塞过长正文的先例**；
 * 而弹层这一侧已经有现成的「限高可滚区」零件 [GroupScroll]，直接复用。
 *
 * ⚠️ 所以正文**必须**包在 [GroupScroll] 里 —— `ModalBottomSheet` 给内容的是**无限高约束**，
 * 裸的 `verticalScroll` / `LazyColumn` 会直接崩（`GroupScroll` 的 KDoc 记了这条）。
 *
 * ## 头部是**一块**，不是散在各处的三样东西
 *
 * 两行、左对齐、间距只有 [Spacing.xs]：上行是「发现新版本 · 日期」，下行是版本变化。
 * 三样信息（有新版 / 从哪到哪 / 什么时候发的）挤在同一块里，扫一眼就读完。
 *
 * ⚠️ **不要把日期推到右边去**（`SpaceBetween`）—— 弹层是通栏宽，两端一撑开，
 * 标签和日期看着就是两条互不相干的信息，而不是同一句话。
 *
 * 主视觉是 **新版本号**：`headlineSmall` + 主色，旧版本号退成小字弱色。整个弹层就是
 * 「升到哪个版本」这一件事，「新版本」三个字本身是废话 —— 所以不重复写版本号，
 * 也不另做一枚胶囊（早先那版是「标题带版本 + 胶囊再来一遍」，同一个号出现两次）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateSheet(
    info: ReleaseInfo,
    localVersion: String,
    /** 非空 = 正在下载。负值 = 服务器没给长度（不确定态）。 */
    progress: Float?,
    /** 已下好、等安装。 */
    ready: Boolean,
    onDismiss: () -> Unit,
    onOpenBrowser: () -> Unit,
    onUpdate: () -> Unit,
    onInstall: () -> Unit,
    onCancelDownload: () -> Unit,
    onSkipVersion: () -> Unit,
    onSnoozeToday: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // 说明是几十 KB 级别的文本，解析 + 掐头一次就够 —— 每次重组重跑纯属浪费
    val blocks = remember(info.notes, info.version) { releaseNotesBlocks(info.notes, info.version) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.sheetAlign(),
        sheetState = sheetState,
        // 同 SettingsOptionSheet：面板走页面底色，避免和卡片色撞在一起
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = Spacing.lg),
        ) {
            UpdateHeader(localVersion = localVersion, info = info)

            if (blocks.isNotEmpty()) {
                GroupScroll {
                    MarkdownBody(
                        blocks = blocks,
                        modifier = Modifier.padding(horizontal = SHEET_PADDING, vertical = Spacing.sm),
                    )
                }
            }

            // 下载 / 待安装时那两组「更新说明之下」的动作整块换掉 —— 三态互斥
            when {
                progress != null -> DownloadProgress(progress, onCancel = onCancelDownload)
                ready -> ReadyAction(onInstall = onInstall)
                else -> {
                    UpdateActions(
                        hasApk = info.apkUrl != null,
                        onOpenBrowser = onOpenBrowser,
                        onUpdate = onUpdate,
                    )
                    TextActions(onSkipVersion = onSkipVersion, onSnoozeToday = onSnoozeToday)
                }
            }
        }
    }
}

/**
 * 头部：标题（带日期）+ 一枚「从哪到哪」的胶囊。
 *
 * ⚠️ 标题必须**明显大于正文**（正文 `bodyMedium` 是 14）。这里给的是 `titleLarge`(18/26 SemiBold) ——
 * 它在本项目里的角色就是「二级页顶栏标题、卡片大标题」；早先试过 `labelLarge`(14)，
 * 跟正文同字号，看着比正文里的粗体还弱。
 *
 * ⚠️ 版本号**只出现在胶囊里**，标题上不再写一遍。「新版本」三个字本身是废话
 * （整个弹层就是更新提示），真正有信息量的是「从哪个版本到哪个版本」。
 *
 * @param localVersion 本机正在跑的版本，胶囊的起点。
 */
@Composable
private fun UpdateHeader(localVersion: String, info: ReleaseInfo) {
    val date = info.publishedAt.takeIf { it > 0L }?.let { formatDate(it) }

    Column(
        modifier = Modifier.padding(
            start = SHEET_PADDING,
            end = SHEET_PADDING,
            top = Spacing.xs,
            bottom = Spacing.md,
        ),
    ) {
        Text(
            // 日期跟标题同一句，中间是项目惯用的 ` · `
            text = if (date != null) "新版本 · $date" else "新版本",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )

        VersionChip(
            from = localVersion,
            to = info.version,
            modifier = Modifier.padding(top = Spacing.sm),
        )
    }
}

/**
 * 「从哪个版本到哪个版本」。
 *
 * 底色 `cardContainer` + `outlineVariant` 描边 —— 同 ui-design 那条「药丸的底色恒有、
 * 恒中性」；这是个**取值显示**，不是选中态，所以不上 `secondaryContainer`。
 *
 * 新版本那端压主色 + SemiBold：这一屏要传达的就是「后面那个是新的」。
 * 中间用 `ArrowForward` 图标而不是 `→` 字符 —— 它跟着字号走，字符不会。
 */
@Composable
private fun VersionChip(from: String, to: String, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val label = MaterialTheme.typography.labelLarge

    Surface(
        shape = CircleShape,
        color = scheme.cardContainer,
        contentColor = scheme.onSurfaceVariant,
        border = BorderStroke(Sizes.Stroke, scheme.outlineVariant),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                .height(Sizes.ChipHeight)
                .padding(horizontal = Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = from, style = label)
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(horizontal = Spacing.sm)
                    .size(Sizes.IconInline),
            )
            Text(
                text = to,
                style = label.copy(fontWeight = FontWeight.SemiBold),
                color = scheme.primary,
            )
        }
    }
}

@Composable
private fun UpdateActions(
    hasApk: Boolean,
    onOpenBrowser: () -> Unit,
    onUpdate: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SHEET_PADDING, vertical = Spacing.md),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        // 两个都 `weight(1f)`：只给一个加权重会做出「通栏大按钮旁边挤着一个小字按钮」，
        // 读不出层级（`GroupSheetActions` 的 KDoc 原话）
        SecondaryButton(onClick = onOpenBrowser, modifier = Modifier.weight(1f)) { Text("前往下载") }

        if (hasApk) {
            PrimaryButton(onClick = onUpdate, modifier = Modifier.weight(1f)) { Text("更新") }
        }
    }
}

@Composable
private fun TextActions(onSkipVersion: () -> Unit, onSnoozeToday: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SHEET_PADDING),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        AppTextButton(onClick = onSkipVersion, modifier = Modifier.weight(1f)) { Text("跳过此版本") }
        AppTextButton(onClick = onSnoozeToday, modifier = Modifier.weight(1f)) { Text("今日不再提醒") }
    }
}

/**
 * 下载中那一行 + 一枚「取消下载」。
 *
 * ⚠️ 轨道色必须显式给 `outlineVariant` —— M3 默认是 `surfaceVariant`，而本主题把它
 * 映射成了卡片色（浅色下与面板底几乎同色，进度条会「隐形」）。同 `DownloadsScreen`。
 *
 * 取消键用 `TonalButton`（不是描边）：那是本项目对「破坏性 / 中途取消」的定义，
 * 见 `ui/common/Buttons.kt`。
 */
@Composable
private fun DownloadProgress(progress: Float, onCancel: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SHEET_PADDING, vertical = Spacing.md),
    ) {
        Text(
            text = if (progress < 0f) "正在下载…" else "正在下载 ${(progress * 100).toInt()}%",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val barModifier = Modifier
            .fillMaxWidth()
            .padding(top = Spacing.sm)
            .height(Sizes.ProgressSlot)
        // 服务器没给长度时走不确定态，别挂一条停住的实心条
        if (progress < 0f) {
            LinearProgressIndicator(
                modifier = barModifier,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                trackColor = MaterialTheme.colorScheme.outlineVariant,
            )
        } else {
            LinearProgressIndicator(
                progress = { progress },
                modifier = barModifier,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                trackColor = MaterialTheme.colorScheme.outlineVariant,
            )
        }
        TonalButton(
            onClick = onCancel,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = Spacing.md),
        ) {
            Text("取消下载")
        }
    }
}

/** 已下好那一格：装，或者（没授「安装未知应用」时）被支去系统设置。 */
@Composable
private fun ReadyAction(onInstall: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SHEET_PADDING, vertical = Spacing.md),
    ) {
        Text(
            text = "已下载完成",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        PrimaryButton(
            onClick = onInstall,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = Spacing.sm),
        ) {
            Text("安装")
        }
    }
}
