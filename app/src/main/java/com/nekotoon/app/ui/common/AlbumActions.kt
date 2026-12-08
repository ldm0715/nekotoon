package com.nekotoon.app.ui.common

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.HeartBroken
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.data.db.DownloadEntity
import com.nekotoon.app.data.db.DownloadStatus
import com.nekotoon.app.ui.theme.Sizes


/**
 * 作品级操作的顶栏开关：收藏与下载。
 *
 * **详情页和阅读器共用同一对** —— 同一件事在两个页面表现成两样（图标不一样、
 * 点了以后行为不一样、删缓存的措辞不一样），用户就该怀疑它们是不是同一件事了。
 * 这和 `DownloadFormat.statusText` 抽出下载状态文案是同一条原则。
 *
 * 两个开关都是**纯开关**：只负责「加了没有 / 点了就加」，进度和控制全在下载页。
 * 阅读器和详情页都只留一行只读状态，不在顶栏做控制。
 */

/**
 * 收藏开关。状态由调用方从 `LibraryRepo.observeFavorite(aid)` 推过来。
 *
 * ⚠️ 调用方负责**乐观更新**（先翻本地状态再落库），见 `DetailViewModel.toggleFavorite`。
 *
 * [onLongClick] = 打开分组选择弹层，**详情页 / 阅读器 / 书架三处都传**，
 * 因为它们共用同一个 `FavoriteGroupPickerSheet`：
 * 同一件事在不同页面表现成两样，用户就该怀疑它们是不是同一件事了。
 *
 * ⚠️ 实现**不能**在 `IconButton` 外面再套一个 `combinedClickable` ——
 * 内层 `clickable` 会先把事件吃掉，长按要么不触发、要么和点击一起触发两次。
 * 换成没有 `onClick` 的 `Box` + 自己挂 `combinedClickable` 才可靠；
 * `clip` 必须在 `combinedClickable` **之前**，否则方形水波纹会盖在圆形外面
 * （同 `SearchHistoryBlock.HistoryChip`，那条路径已真机验过）。
 *
 * @param container 套一层 [IconButtonSurface] 的圆形底（`cardContainer` + `outlineVariant`）。
 *   详情页顶栏传 `true` —— 那条顶栏是普通 `Row`，按钮需要自己的底；
 *   **阅读器不传** —— 它顶栏本身已经是一条浮起胶囊，里面再放圆底就是一层底套一层底。
 */
@Composable
fun FavoriteToggle(
    favorite: Boolean,
    onToggle: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    container: Boolean = false,
    containerSize: Dp = Sizes.ChipHeight,
    containerIconSize: Dp = Sizes.IconRow,
    /** 未收藏时的图标色。 */
    idleTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    val active = MaterialTheme.colorScheme.primary
    val idle = idleTint

    // ⚠️ **取消**收藏要先确认（它会连带丢掉分组归属，而那一条在界面上看不见）；
    //    **加**收藏是纯增量，不拦。挡在开关内部，所以详情页 / 阅读器 / 书架…… 一起生效。
    var confirming by remember { mutableStateOf(false) }
    val toggle: () -> Unit = { if (favorite) confirming = true else onToggle() }

    if (container) {
        IconButtonSurface(
            icon = if (favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
            contentDescription = if (favorite) "取消收藏" else "收藏",
            onClick = toggle,
            size = containerSize,
            iconSize = containerIconSize,
            iconTint = if (favorite) active else idle,
            onLongClick = onLongClick,
        )
    } else {
        Box(
            modifier = Modifier
                // 48dp = `IconButton` 的默认触达尺寸，和旁边的 `DownloadToggle` 对齐
                .size(48.dp)
                .clip(CircleShape)
                .combinedClickable(
                    onClick = toggle,
                    onLongClickLabel = onLongClick?.let { "选择分组" },
                    onLongClick = onLongClick,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                contentDescription = if (favorite) "取消收藏" else "收藏",
                tint = if (favorite) active else idle,
            )
        }
    }

    if (confirming) {
        RemoveFavoriteDialog(
            onDismiss = { confirming = false },
            onConfirm = {
                confirming = false
                onToggle()
            },
        )
    }
}

/** 超过这个页数就先弹体积确认。495 页的样本实测约 280MB。 */
internal const val BIG_ALBUM_PAGES = 200

/**
 * 作品列表行 / 网格卡片的长按菜单动作。
 * 非空项才会渲染，全部为空时卡片不挂长按。
 */
data class AlbumMenuActions(
    val onOpenDetail: ((AlbumBrief) -> Unit)? = null,
    val onManageGroups: ((AlbumBrief) -> Unit)? = null,
    val onAddFavorite: ((AlbumBrief) -> Unit)? = null,
    val onRemoveFavorite: ((AlbumBrief) -> Unit)? = null,
    val onAddDownload: ((AlbumBrief) -> Unit)? = null,
) {
    /** 当前作品在这套动作下是否至少有一项可展示的菜单项。 */
    fun hasAnyFor(album: AlbumBrief, favorite: Boolean): Boolean =
        onOpenDetail != null ||
            onManageGroups != null ||
            (favorite && onRemoveFavorite != null) ||
            (!favorite && onAddFavorite != null) ||
            (!album.is_series && onAddDownload != null)
}

/**
 * 非 State 的按压坐标容器：滑动浏览时不触发重组或重新布局，只在真正长按时读取。
 */
internal class PressPoint(var offset: Offset = Offset.Zero)

/**
 * 只观察按下坐标、不消费任何事件（不碰 MOVE），用于给长按菜单提供精确锚点。
 */
internal fun Modifier.trackPressPoint(point: PressPoint): Modifier = pointerInput(point) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        point.offset = down.position
    }
}

/**
 * 将 0x0 锚点放到按压坐标处，让 Material 3 的 DropdownMenuPositionProvider
 * 以手指位置为基准展开，并在靠近屏幕右边缘或底边缘时自动向左或向上翻转。
 */
@Composable
internal fun AnchoredMenuBox(
    anchor: IntOffset,
    content: @Composable () -> Unit,
) {
    Box(modifier = Modifier.offset { anchor }) {
        content()
    }
}

@Composable
internal fun MenuLeadingIcon(icon: ImageVector) {
    Icon(
        imageVector = icon,
        contentDescription = null,
        modifier = Modifier.size(Sizes.IconRow),
    )
}

/**
 * 作品列表行与网格卡片共用的长按操作菜单（含取消收藏与大体积下载确认框）。
 *
 * @param onBeforeOpenDetail 打开详情前触发，供调用方提交封面形变起飞矩形。
 */
@Composable
internal fun AlbumContextMenu(
    album: AlbumBrief,
    expanded: Boolean,
    actions: AlbumMenuActions,
    onDismiss: () -> Unit,
    onBeforeOpenDetail: () -> Unit = {},
) {
    val ids = LocalLibraryIds.current
    val notify = LocalNotifier.current
    val favorite = album.id in ids.favorites
    val cached = album.id in ids.cached
    val queued = album.id in ids.queued

    var confirmRemoveFavorite by remember { mutableStateOf(false) }
    var confirmBigDownload by remember { mutableStateOf(false) }

    AppDropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        var hasItem = false

        actions.onOpenDetail?.let { openDetail ->
            if (hasItem) AppDropdownDivider()
            hasItem = true
            AppDropdownMenuItem(
                label = "查看详情",
                leadingIcon = Icons.Outlined.Info,
                onClick = {
                    onDismiss()
                    onBeforeOpenDetail()
                    openDetail(album)
                },
            )
        }

        actions.onManageGroups?.let { manageGroups ->
            if (hasItem) AppDropdownDivider()
            hasItem = true
            AppDropdownMenuItem(
                label = "分组管理",
                leadingIcon = Icons.Outlined.Folder,
                onClick = {
                    onDismiss()
                    manageGroups(album)
                },
            )
        }

        if (!favorite) {
            actions.onAddFavorite?.let { addFavorite ->
                if (hasItem) AppDropdownDivider()
                hasItem = true
                AppDropdownMenuItem(
                    label = "收藏",
                    leadingIcon = Icons.Filled.FavoriteBorder,
                    onClick = {
                        onDismiss()
                        addFavorite(album)
                        notify("已收藏")
                    },
                )
            }
        }

        if (!album.is_series) {
            actions.onAddDownload?.let { addDownload ->
                if (hasItem) AppDropdownDivider()
                hasItem = true
                when {
                    cached -> AppDropdownMenuItem(
                        label = "已下载",
                        leadingIcon = Icons.Filled.DownloadDone,
                        enabled = false,
                        onClick = {},
                    )

                    queued -> AppDropdownMenuItem(
                        label = "已加入队列",
                        leadingIcon = Icons.Outlined.HourglassEmpty,
                        enabled = false,
                        onClick = {},
                    )

                    else -> AppDropdownMenuItem(
                        label = "加入下载",
                        leadingIcon = Icons.Outlined.Download,
                        onClick = {
                            onDismiss()
                            if (album.pages > BIG_ALBUM_PAGES) {
                                confirmBigDownload = true
                            } else {
                                addDownload(album)
                                notify("已加入下载队列")
                            }
                        },
                    )
                }
            }
        }

        if (favorite) {
            actions.onRemoveFavorite?.let {
                if (hasItem) AppDropdownDivider()
                hasItem = true
                AppDropdownMenuItem(
                    label = "取消收藏",
                    leadingIcon = Icons.Filled.HeartBroken,
                    destructive = true,
                    onClick = {
                        onDismiss()
                        confirmRemoveFavorite = true
                    },
                )
            }
        }
    }

    if (confirmRemoveFavorite) {
        RemoveFavoriteDialog(
            onDismiss = { confirmRemoveFavorite = false },
            onConfirm = {
                confirmRemoveFavorite = false
                actions.onRemoveFavorite?.invoke(album)
                notify("已取消收藏")
            },
        )
    }

    if (confirmBigDownload) {
        ConfirmAddDownload(
            pageCount = album.pages,
            onConfirm = {
                confirmBigDownload = false
                actions.onAddDownload?.invoke(album)
                notify("已加入下载队列")
            },
            onDismiss = { confirmBigDownload = false },
        )
    }
}

/**
 * 下载开关，**连同它需要的两个确认框**。
 *
 * 按下时的分支：
 * - 还没有条目 → 页数超阈值先确认体积，否则直接入队
 * - 刚入队、一个字节都没下 → **直接移除**，不弹框。没有东西可删，
 *   拿「会删掉全部页图」的破坏性弹窗吓人是不诚实的
 * - 其余 → 弹「移除 / 删除缓存」确认
 *
 * ⚠️ 入队**不会立刻开始下** —— 用户要到下载页点「开始」才真跑。所以「加入队列」
 * 之后必须给反馈（详情页是那一行只读状态），否则用户会以为点了没反应。
 *
 * @param pageCount 作品总页数。详情没读出来时传 0，此时按钮也不该被渲染。
 * @param container 同 [FavoriteToggle]：套一层 [IconButtonSurface] 的圆形底。
 *   详情页顶栏传 `true`，阅读器不传（它顶栏自己已经是浮起胶囊）。
 */
@Composable
fun DownloadToggle(
    download: DownloadEntity?,
    pageCount: Int,
    onAdd: () -> Unit,
    onRemove: () -> Unit,
    container: Boolean = false,
    containerSize: Dp = Sizes.ChipHeight,
    containerIconSize: Dp = Sizes.IconRow,
    /** 未加入下载时的图标色。理由同 [FavoriteToggle] 的 `idleTint`。 */
    idleTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    var confirmBig by remember { mutableStateOf(false) }
    var pendingRemove by remember { mutableStateOf<DownloadEntity?>(null) }
    val active = MaterialTheme.colorScheme.primary
    val idle = idleTint

    val onPress = {
        when {
            download == null ->
                if (pageCount > BIG_ALBUM_PAGES) confirmBig = true else onAdd()

            // 一个字节都还没下 —— 没什么可删的，直接移除更顺手
            download.status == DownloadStatus.PAUSED && download.doneCount == 0 -> onRemove()

            else -> pendingRemove = download
        }
    }

    if (container) {
        IconButtonSurface(
            icon = if (download == null) Icons.Outlined.Download else Icons.Filled.DownloadDone,
            contentDescription = if (download == null) "加入下载队列" else "从下载队列移除",
            onClick = onPress,
            size = containerSize,
            iconSize = containerIconSize,
            iconTint = if (download == null) idle else active,
        )
    } else {
        IconButton(
            onClick = onPress,
        ) {
            Icon(
                imageVector = if (download == null) {
                    Icons.Outlined.Download
                } else {
                    Icons.Filled.DownloadDone
                },
                contentDescription = if (download == null) "加入下载队列" else "从下载队列移除",
                tint = if (download == null) idle else active,
            )
        }
    }

    if (confirmBig) {
        ConfirmAddDownload(
            pageCount = pageCount,
            onConfirm = {
                confirmBig = false
                onAdd()
            },
            onDismiss = { confirmBig = false },
        )
    }

    pendingRemove?.let { item ->
        ConfirmRemoveDownload(
            item = item,
            onConfirm = {
                onRemove()
                pendingRemove = null
            },
            onDismiss = { pendingRemove = null },
        )
    }
}

/**
 * 加入下载队列前的体积确认。
 *
 * 495 页的样本实测约 280MB，写进应用私有目录之前该让用户知道自己在干什么。
 */
@Composable
internal fun ConfirmAddDownload(
    pageCount: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AppDialog(
        onDismissRequest = onDismiss,
        title = "加入下载队列？",
        confirmText = "加入队列",
        onConfirm = onConfirm,
        dismissText = "取消",
        onDismiss = onDismiss,
    ) {
        ImmersiveDialogWindow()
        Text(
            text = "共 $pageCount 页，估算约 ${formatBytes(estimatedBytes(pageCount))}。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ConfirmRemoveDownload(
    item: DownloadEntity,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val downloaded = item.status == DownloadStatus.DONE
    AppDialog(
        onDismissRequest = onDismiss,
        title = if (downloaded) "删除已下载内容？" else "移出下载队列？",
        confirmText = "删除",
        destructive = true,
        onConfirm = onConfirm,
        dismissText = "取消",
        onDismiss = onDismiss,
    ) {
        ImmersiveDialogWindow()
        Text(
            text = if (downloaded) {
                "将删除本机 ${item.pageCount} 页图片，删后需重新下载。"
            } else {
                "已下载的 ${item.doneCount} 页图片会一并删除。"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
