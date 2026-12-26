package com.nekotoon.app.ui.downloads

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.nekotoon.app.data.api.coverUrl
import com.nekotoon.app.data.db.DownloadEntity
import com.nekotoon.app.data.db.DownloadStatus
import com.nekotoon.app.ui.common.AlbumCover
import com.nekotoon.app.ui.common.LocalWorkMode
import com.nekotoon.app.ui.common.RowActionButton
import com.nekotoon.app.ui.common.maskedTitle
import com.nekotoon.app.ui.common.sizeText
import com.nekotoon.app.ui.common.statusIcon
import com.nekotoon.app.ui.common.statusText
import com.nekotoon.app.ui.common.savingAi
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing

/**
 * 下载队列的一行：封面 + 标题 / 状态 / 动作，进度条横铺在卡片底边。
 *
 * **下载页与合集下载详情共用这一份** —— 合集的每一话就是一条普通下载，
 * 显示逻辑不该在二级页里另长一套（封面、状态图标、进度条、开始 / 暂停 / 删除）。
 *
 * @param favorite 是否同时收藏着这一本。合集里的「话」不是作品，传 `false`。
 * @param onClick 点卡片。参数是封面在窗口里的矩形，给入口形变用（不需要就忽略）。
 * @param onRead 已完成时的主动作。下载页队列里不会出现 `DONE`，那边传空即可。
 */
@Composable
internal fun DownloadRow(
    item: DownloadEntity,
    /** 作品类别，见 `QueueRow.category`。`null` = 库里没有，封面上的胶囊整块不显示。 */
    category: String?,
    imgDomains: List<String>,
    selecting: Boolean,
    selected: Boolean,
    favorite: Boolean,
    onClick: (Rect?) -> Unit,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onDelete: () -> Unit,
    onRead: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 封面形变用：这一格在屏幕上的位置。用不用由调用方的 `onClick` 决定。
    var coverRect by remember { mutableStateOf<Rect?>(null) }

    Surface(
        onClick = { onClick(coverRect) },
        modifier = modifier.fillMaxWidth(),
        shape = AppShapes.Card,
        // 多选态给选中项换个底 —— 只靠左边那个勾选框，滚起来很容易看漏
        color = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
    ) {
        // 进度条挂在**卡片这一层**（不在右栏里）—— 它要横跨整张卡片的底边，
        // 两端由卡片自己的 `clip` 收口。见 `AlbumRow` 的说明。
        //
        // ⚠️ 按钮在**封面右边那一列里**，不是铺在整行下面。
        // 缩略图出血贴死卡片左上角，行内没有左 / 上 / 下内边距 ——
        // 高度预算见 `AlbumRow` 的 KDoc，三处列表行是同一个形状。
        Box {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                verticalAlignment = Alignment.Top,
            ) {
                AlbumCover(
                    coverUrl = coverUrl(item.cover, imgDomains),
                    albumId = item.aid,
                    iconSize = Sizes.IconRow,
                    // ⚠️ 多选标记画在**封面左上角**，不在行首另开一列 —— 同 `AlbumRow`。
                    selected = if (selecting) selected else null,
                    badgeSize = Sizes.BadgeList,
                    // 收藏角标（右下角）。
                    favorite = favorite,
                    // 类别压在缩略图右上角 —— 取不到就整块不显示。
                    topEnd = category?.takeIf { it.isNotBlank() },
                    // 体积压在缩略图**左下角**。
                    bottomStartText = item.sizeText(),
                    // ⚠️ 不自己 `clip`：圆角唯一来源是卡片的 `clip(shape)`。
                    modifier = Modifier
                        .width(Sizes.ThumbRowTall)
                        .aspectRatio(Sizes.CoverAspect)
                        .onGloballyPositioned { coverRect = it.boundsInWindow() },
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = Spacing.sm, bottom = Spacing.sm, end = Spacing.md),
                    // 8dp：进度条搬出内容流之后放得下的间隙，见 `AlbumRow` 的高度预算。
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    // 标题排版**与列表行 `AlbumRow` 同一档**（`bodyMedium` + SemiBold + 两行固定）。
                    // ⚠️ `minLines = 2` 让行高恒定，否则一行标题的行会比两行标题的矮一截。
                    Text(
                        text = maskedTitle(item.title, item.aid, LocalWorkMode.current),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        minLines = 2,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    // 状态行：**图标 + 文案**。
                    //
                    // 图标随状态变（见 `DownloadEntity.statusIcon`）—— 光靠文字的话
                    // 「排队中 / 等待下载 / 下载中」三个词扫过去是一片，而这一页最常见的
                    // 动作恰恰是「扫一眼看哪本在跑」。
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = item.statusIcon(),
                            contentDescription = null,
                            tint = if (item.status == DownloadStatus.FAILED) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier
                                .padding(end = Spacing.xs)
                                .size(Sizes.IconInline),
                        )
                        Text(
                            text = item.statusText(),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (item.status == DownloadStatus.FAILED) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    // 多选态下整屏只该有一套操作 —— 每行再挂一排按钮会打乱「点行 = 勾选」
                    if (!selecting) {
                        val done = item.status == DownloadStatus.DONE
                        val running = item.status == DownloadStatus.RUNNING ||
                            item.status == DownloadStatus.QUEUED

                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                            RowActionButton(
                                text = when {
                                    done -> "阅读"
                                    running -> "暂停"
                                    else -> "开始"
                                },
                                onClick = when {
                                    done -> onRead
                                    running -> onPause
                                    else -> onStart
                                },
                                modifier = Modifier.weight(1f),
                                primary = true,
                                icon = if (running) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            )
                            RowActionButton(
                                text = "删除",
                                onClick = onDelete,
                                modifier = Modifier.weight(1f),
                                icon = Icons.Outlined.DeleteOutline,
                            )
                        }
                    }
                }
            }

            // 下载进度。**不占内容流**：横铺在卡片底边上，起点贴封面的右缘
            // （不是卡片左缘），右端铺到卡片右缘由圆角收口 —— 两端理由见 `AlbumRow`。
            //
            // 「等待下载」不画进度条 —— 它没在动，画一条停住的条会让人以为卡住了。
            // 但已经下了一部分的（暂停时）画出来是有意义的：知道进度到哪了。
            if (item.status == DownloadStatus.RUNNING ||
                (item.status == DownloadStatus.PAUSED && item.doneCount > 0)
            ) {
                DownloadProgress(
                    item = item,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(start = Sizes.ThumbRowTall)
                        .height(Sizes.ProgressSlot),
                )
            }
        }
    }
}

@Composable
internal fun DownloadProgress(item: DownloadEntity, modifier: Modifier) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    val track = MaterialTheme.colorScheme.outlineVariant
    if (item.savingAi) {
        LinearProgressIndicator(modifier = modifier, color = color, trackColor = track)
    } else {
        LinearProgressIndicator(progress = { item.progress }, modifier = modifier, color = color, trackColor = track)
    }
}
