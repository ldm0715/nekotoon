package com.nekotoon.app.ui.update

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nekotoon.app.data.repo.ReleaseInfo
import com.nekotoon.app.ui.common.AppDialogShell
import com.nekotoon.app.ui.common.AppTextButton
import com.nekotoon.app.ui.common.MarkdownBody
import com.nekotoon.app.ui.common.PrimaryButton
import com.nekotoon.app.ui.common.TonalButton
import com.nekotoon.app.ui.common.formatDate
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing

private const val NOTES_MAX_HEIGHT_RATIO = 0.44f

/**
 * 发现新版本时的居中更新弹窗：版本头部 + 可滚更新说明 + 三态操作区。
 */
@Composable
fun UpdateSheet(
    info: ReleaseInfo,
    history: List<ReleaseSection>,
    localVersion: String,
    /** 非空 = 正在下载，负值表示未知总长度。 */
    progress: Float?,
    /** 已下载完成、等待安装。 */
    ready: Boolean,
    onDismiss: () -> Unit,
    onOpenBrowser: () -> Unit,
    onUpdate: () -> Unit,
    onInstall: () -> Unit,
    onCancelDownload: () -> Unit,
    onSkipVersion: () -> Unit,
    onSnoozeToday: () -> Unit,
) {
    val latest = remember(info) {
        ReleaseSection(info.version, info.publishedAt, releaseNotesBlocks(info.notes, info.version))
    }

    AppDialogShell(
        onDismissRequest = onDismiss,
        maxWidth = Sizes.UpdateDialogWidth,
    ) {
        UpdateHeader(localVersion = localVersion, info = info, count = history.size + 1)

        if (latest.blocks.isNotEmpty() || history.isNotEmpty()) {
            Spacer(Modifier.height(Spacing.md))
            ReleaseNotesBox(latest, history, Modifier.weight(1f, fill = false))
        }

        Spacer(Modifier.height(Spacing.lg))

        when {
            progress != null -> DownloadProgress(progress = progress, onCancel = onCancelDownload)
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

@Composable
private fun UpdateHeader(localVersion: String, info: ReleaseInfo, count: Int) {
    val date = info.publishedAt.takeIf { it > 0L }?.let { formatDate(it) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Text(
            text = "发现新版本",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VersionChip(from = localVersion, to = info.version)
            val label = if (count > 1) "本次更新包含 $count 个版本" else date
            if (label != null) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun VersionChip(from: String, to: String, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val label = MaterialTheme.typography.labelMedium

    Surface(
        shape = CircleShape,
        color = scheme.background,
        contentColor = scheme.onSurfaceVariant,
        border = BorderStroke(Spacing.divider, scheme.outlineVariant),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                .height(Sizes.ChipSmall)
                .padding(horizontal = Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = from, style = label)
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(horizontal = Spacing.xs)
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

/**
 * 限高可滚动的更新说明容器，上下边缘在可滚时叠加柔和羽化遮罩。
 */
@Composable
private fun ReleaseNotesBox(
    latest: ReleaseSection,
    history: List<ReleaseSection>,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val scrollState = rememberScrollState()
    val maxHeight = (LocalConfiguration.current.screenHeightDp * NOTES_MAX_HEIGHT_RATIO).dp
    val surfaceColor = scheme.background

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = AppShapes.Card,
        color = surfaceColor,
        border = BorderStroke(Spacing.divider, scheme.outlineVariant),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxHeight),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
                    .padding(horizontal = Spacing.lg, vertical = Spacing.md),
            ) {
                if (history.isEmpty()) {
                    MarkdownBody(blocks = latest.blocks)
                } else {
                    VersionNotes(latest, initiallyExpanded = true)
                    history.forEach { section ->
                        key(section.version) {
                            HorizontalDivider(thickness = Spacing.divider, color = scheme.outlineVariant)
                            VersionNotes(section, initiallyExpanded = false)
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = scrollState.canScrollBackward,
                enter = fadeIn(Motion.fade(Motion.Duration.Fast)),
                exit = fadeOut(Motion.fade(Motion.Duration.Fast)),
                modifier = Modifier.align(Alignment.TopCenter),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(Spacing.xl)
                        .background(Brush.verticalGradient(listOf(surfaceColor, Color.Transparent))),
                )
            }

            AnimatedVisibility(
                visible = scrollState.canScrollForward,
                enter = fadeIn(Motion.fade(Motion.Duration.Fast)),
                exit = fadeOut(Motion.fade(Motion.Duration.Fast)),
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(Spacing.xl)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, surfaceColor))),
                )
            }
        }
    }
}

@Composable
private fun VersionNotes(section: ReleaseSection, initiallyExpanded: Boolean) {
    var expanded by rememberSaveable(section.version) { mutableStateOf(initiallyExpanded) }
    val scheme = MaterialTheme.colorScheme
    val hasNotes = section.blocks.isNotEmpty()
    val toggle = if (hasNotes) {
        Modifier
            .semantics { stateDescription = if (expanded) "已展开" else "已收起" }
            .clickable(
                role = Role.Button,
                onClickLabel = if (expanded) "收起更新说明" else "展开更新说明",
            ) { expanded = !expanded }
    } else Modifier

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Sizes.TouchTarget)
            .then(toggle)
            .padding(vertical = Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs, Alignment.CenterVertically),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Text(
                text = section.version,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                color = if (initiallyExpanded) scheme.primary else scheme.onSurface,
            )
            if (section.publishedAt > 0) {
                Text(
                    text = formatDate(section.publishedAt),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
            if (hasNotes) {
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(Sizes.IconRow),
                )
            }
        }
        if (!hasNotes || (!expanded && section.summary.isNotEmpty())) {
            Text(
                text = if (hasNotes) section.summary else "暂无更新说明",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
    if (expanded && hasNotes) {
        MarkdownBody(section.blocks, Modifier.padding(bottom = Spacing.md))
    }
}

@Composable
private fun UpdateActions(
    hasApk: Boolean,
    onOpenBrowser: () -> Unit,
    onUpdate: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        if (hasApk) {
            TonalButton(onClick = onOpenBrowser, modifier = Modifier.weight(1f)) {
                Text("前往下载")
            }
            PrimaryButton(onClick = onUpdate, modifier = Modifier.weight(1f)) {
                Text("立即更新")
            }
        } else {
            PrimaryButton(onClick = onOpenBrowser, modifier = Modifier.fillMaxWidth()) {
                Text("前往下载")
            }
        }
    }
}

@Composable
private fun TextActions(onSkipVersion: () -> Unit, onSnoozeToday: () -> Unit) {
    val mutedColors = ButtonDefaults.textButtonColors(
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        AppTextButton(
            onClick = onSkipVersion,
            modifier = Modifier.weight(1f),
            colors = mutedColors,
        ) {
            Text(text = "跳过此版本", style = MaterialTheme.typography.labelMedium)
        }
        AppTextButton(
            onClick = onSnoozeToday,
            modifier = Modifier.weight(1f),
            colors = mutedColors,
        ) {
            Text(text = "今日不再提醒", style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun DownloadProgress(progress: Float, onCancel: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (progress < 0f) "正在下载…" else "正在下载",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
            if (progress >= 0f) {
                Text(
                    text = "${(progress * 100).toInt().coerceIn(0, 100)}%",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = scheme.onSurface,
                )
            }
        }
        val barModifier = Modifier
            .fillMaxWidth()
            .padding(top = Spacing.sm)
            .height(Sizes.ProgressSlot)
            .clip(AppShapes.Button)
        if (progress < 0f) {
            LinearProgressIndicator(
                modifier = barModifier,
                color = scheme.primary,
                trackColor = scheme.outlineVariant,
            )
        } else {
            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = barModifier,
                color = scheme.primary,
                trackColor = scheme.outlineVariant,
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

@Composable
private fun ReadyAction(onInstall: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "安装包已下载完成",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        PrimaryButton(
            onClick = onInstall,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = Spacing.sm),
        ) {
            Text("立即安装")
        }
    }
}
