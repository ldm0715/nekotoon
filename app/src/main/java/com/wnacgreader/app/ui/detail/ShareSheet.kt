package com.wnacgreader.app.ui.detail

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.wnacgreader.app.ui.common.RowTitle
import com.wnacgreader.app.ui.common.SettingsCard
import com.wnacgreader.app.ui.common.SettingsGroup
import com.wnacgreader.app.ui.common.SettingsRowShell
import com.wnacgreader.app.ui.common.settingsCardPosition
import com.wnacgreader.app.ui.theme.Sizes
import com.wnacgreader.app.ui.theme.Spacing

/**
 * 分享面板：把一本作品的几样信息拆开，各给一行，点哪行复制哪行。
 *
 * ## 为什么是复制面板而不是系统分享
 *
 * 要分享的目标形态不固定（有时只要编号、有时要「标题 - 链接」整条），
 * 交给系统 `ACTION_SEND` 就只能挑一个预设文本。拆成几项由用户自己挑，
 * 复制到哪儿由他决定 —— 也省掉一个 Intent 出口。
 *
 * ## 版式
 *
 * 骨架照 `SettingsOptionSheet`：面板底 `background`、内容走 `SettingsGroup` +
 * `SettingsCard`（`cardContainer` 比页面底亮，在 2dp 卡缝处浮起），
 * 行组件用 `SettingsRowShell`。**不用 `LazyColumn`** —— 本项目的 `ModalBottomSheet`
 * 给它的是无限高约束，会崩。
 *
 * 每行的第二行是**预览**不是说明，所以单行省略：长标题很常见，
 * 让它换行会把面板撑到半屏以上（`RowSubtitle` 那条「不设 maxLines」的规矩不适用）。
 *
 * @param onCopy 点某一行。调用方负责写剪贴板、收起面板并给出反馈。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShareSheet(
    items: List<ShareItem>,
    onCopy: (ShareItem) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = Spacing.lg),
        ) {
            Text(
                text = "分享",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(
                    start = Spacing.lg,
                    end = Spacing.lg,
                    top = Spacing.xs,
                    bottom = Spacing.md,
                ),
            )

            SettingsGroup(modifier = Modifier.padding(horizontal = Spacing.lg)) {
                items.forEachIndexed { index, item ->
                    SettingsCard(position = settingsCardPosition(index, items.size)) {
                        SettingsRowShell(
                            onClick = { onCopy(item) },
                            enabled = true,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                RowTitle(title = item.label, enabled = true)
                                Text(
                                    text = item.text,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = Spacing.xs),
                                )
                            }
                            Icon(
                                imageVector = Icons.Outlined.ContentCopy,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .padding(start = Spacing.md)
                                    .size(Sizes.IconRow),
                            )
                        }
                    }
                }
            }

            Text(
                text = "点任意一项复制到剪贴板",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(
                    start = Spacing.lg,
                    end = Spacing.lg,
                    top = Spacing.lg,
                ),
            )
        }
    }
}
