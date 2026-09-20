package com.wnacgreader.app.ui.downloads

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wnacgreader.app.data.api.coverUrl
import com.wnacgreader.app.data.db.DownloadEntity
import com.wnacgreader.app.data.db.DownloadStatus
import com.wnacgreader.app.ui.common.AlbumCover
import com.wnacgreader.app.ui.common.EmptyBox
import com.wnacgreader.app.ui.common.LocalWorkMode
import com.wnacgreader.app.ui.common.PrimaryButton
import com.wnacgreader.app.ui.common.TonalButton
import com.wnacgreader.app.ui.common.SelectionActionBar
import com.wnacgreader.app.ui.common.SelectionToolbar
import com.wnacgreader.app.ui.common.TOOLBAR_HEIGHT
import com.wnacgreader.app.ui.common.maskedTitle
import com.wnacgreader.app.ui.common.sizeText
import com.wnacgreader.app.ui.common.statusIcon
import com.wnacgreader.app.ui.common.statusText
import com.wnacgreader.app.ui.common.ListCardCorner
import com.wnacgreader.app.ui.common.ListCardInnerCorner
import com.wnacgreader.app.ui.common.SettingsCardPosition
import com.wnacgreader.app.ui.common.groupedCardShape
import com.wnacgreader.app.ui.common.settingsCardPosition
import com.wnacgreader.app.ui.theme.AppShapes
import com.wnacgreader.app.ui.theme.Sizes
import com.wnacgreader.app.ui.theme.Spacing

/**
 * 下载页。底部导航的第三个 tab。
 *
 * ## 这一页只有队列
 *
 * 列表 = **所有还没下完的**（`observeQueue()`）。下完的会自己从这里消失，
 * 去书架「已缓存」那一栏（`observeDone()`）—— 队列会排空。
 * 所以这里没有「已下载 / 未下载」的分栏：**能出现在这一页的本来就是未下载的**，
 * 分栏等于给自己出一个永远空一半的选择题。
 *
 * ## 加入队列 ≠ 开始下载
 *
 * 详情页那个开关只把书写进队列（状态 `PAUSED`），要在这里点「开始」才真跑。
 * 头部那行说明就是在讲这件事 —— 不写的话用户会以为点了下载没反应。
 */
@Composable
fun DownloadsScreen(
    viewModel: DownloadsViewModel,
    imgDomains: List<String>,
    /** 队列里点一下就是去看这本的详情 —— 下完的已经不在这一页了。 */
    onOpenDetail: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    // null = 没有待确认的删除；非空 = 要删的那几个（单条删除就是只有一个元素的列表）
    var pendingDelete by remember { mutableStateOf<List<Long>?>(null) }

    Column(modifier.fillMaxSize()) {
        DownloadsHeader()

        DownloadsToolbar(
            selecting = state.selecting,
            selectedCount = state.selectedCount,
            allSelected = state.allSelected,
            // 两个谓词就是 DAO 那两条 UPDATE 的 WHERE，见 `DownloadStatus.canStart` / `canPause`
            canStartAll = state.queue.any { it.download.status.canStart },
            canPauseAll = state.queue.any { it.download.status.canPause },
            onStartAll = viewModel::startAll,
            onPauseAll = viewModel::pauseAll,
            onToggleSelecting = { viewModel.setSelecting(!state.selecting) },
            onToggleSelectAll = viewModel::toggleSelectAll,
        )

        Box(Modifier.weight(1f)) {
            if (state.queue.isEmpty()) {
                EmptyBox(
                    "队列是空的。\n\n在作品详情页右上角点「下载」把书加进队列，" +
                        "下完的会出现在书架的「已缓存」里。",
                    Modifier.fillMaxSize(),
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    // 和 `AlbumList` 一致：整列的每一行是**同一张卡的一个分段**，
                    // 靠 `Spacing.hairline`(2dp) 缝隙分隔；页面边距也统一到 `Spacing.lg`。
                    contentPadding = PaddingValues(Spacing.lg),
                    verticalArrangement = Arrangement.spacedBy(Spacing.hairline),
                ) {
                    itemsIndexed(state.queue, key = { _, row -> row.download.aid }) { index, item ->
                        DownloadRow(
                            // 分段的圆角按位置算。下载页没有分页，`size` 就是总数。
                            position = settingsCardPosition(index, state.queue.size),
                            item = item.download,
                            // 类别只存在 `albums`，靠 `observeQueue()` 的 LEFT JOIN 带过来。
                            // `null` = 取不到，那时封面上的胶囊**整块不显示**（不是「未分类」）
                            category = item.category,
                            imgDomains = imgDomains,
                            selecting = state.selecting,
                            selected = item.download.aid in state.selected,
                            // ⚠️ `animateItem()` 不是装饰。
                            // 队列的 SQL 按状态排（RUNNING 在最前），所以点一下「开始」
                            // 这一行会**直接跳到列表最上方**——没有动画的话它就是凭空
                            // 闪走、上面几行凭空挪位，用户会以为点错了或者列表乱了。
                            // 有 key（`aid`）才能在重排时认得出「是同一行挪了位置」。
                            modifier = Modifier.animateItem(),
                            onClick = {
                                // 队列里点一下就是看这本 —— 下完了才可能进阅读器，
                                // 但下完的已经不在这一页了，所以这里统一去详情页
                                if (state.selecting) {
                                    viewModel.toggleSelection(item.download.aid)
                                } else {
                                    onOpenDetail(item.download.aid)
                                }
                            },
                            onStart = { viewModel.start(item.download.aid) },
                            onPause = { viewModel.pause(item.download.aid) },
                            onDelete = { pendingDelete = listOf(item.download.aid) },
                        )
                    }
                }
            }
        }

        if (state.selecting) {
            SelectionActions(
                selectedCount = state.selectedCount,
                startableCount = state.startableCount,
                onStart = viewModel::startSelected,
                onDelete = { pendingDelete = state.selected.toList() },
            )
        }
    }

    pendingDelete?.let { aids ->
        DeleteDialog(
            aids = aids,
            items = state.queue.map { it.download },
            onConfirm = {
                viewModel.removeMany(aids)
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null },
        )
    }
}

@Composable
private fun DownloadsHeader() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        // 页面大标题：全 App 唯一一档，直接画在页面底色上（原来是 titleLarge + 卡片头 + 分割线）
        Text("下载", style = MaterialTheme.typography.headlineSmall)
        Text(
            text = "在详情页加进队列只是排队，这里点「开始」才会真下。下完的会去书架的「已缓存」。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * 全局操作 + 多选键。
 *
 * 「全部开始 / 全部暂停」占的就是**原来那两个筛选按钮的位置** —— 筛选没了之后
 * 左半边空出来，正好是两个全页操作该待的地方：它们管的是整条队列，
 * 和列表项的层级不一样，塞进头部块会和标题抢。
 *
 * 多选态下整行换成「已选 N 项 + 全选 + 退出」—— 这时全局按钮先让位，
 * 用户正在做的是一次具体的选择，不是整页操作。
 */
@Composable
private fun DownloadsToolbar(
    selecting: Boolean,
    selectedCount: Int,
    allSelected: Boolean,
    /** 有「被暂停 / 失败 / 取消」的条目可开始。见 `DownloadStatus.isPending`。 */
    canStartAll: Boolean,
    /** 有「排队中 / 正在跑」的条目可暂停。见 `DownloadStatus.isActive`。 */
    canPauseAll: Boolean,
    onStartAll: () -> Unit,
    onPauseAll: () -> Unit,
    onToggleSelecting: () -> Unit,
    onToggleSelectAll: () -> Unit,
) {
    // 多选态整条换成共享件 —— 书架两列用的是同一个，
    // 「已选 N 项 · 全选 · ✕」在全 App 只有一副长相。
    if (selecting) {
        SelectionToolbar(
            selectedCount = selectedCount,
            allSelected = allSelected,
            onToggleSelectAll = onToggleSelectAll,
            onExit = onToggleSelecting,
        )
        return
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(TOOLBAR_HEIGHT)
            .padding(horizontal = Spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 两个**动作按钮**，不是筛选胶囊。
        //
        // ⚠️ 原来它们用的是 `ChipButton`（筛选控件的壳，`selected` 恒为 false）。
        // 那是筛选控件撤走之后「左半边空出来，正好放两个全页操作」的将就 ——
        // 抄了形状和触达高度，没抄语义。后果是它们长得像两个**没在生效的筛选项**，
        // 而不是能按的动作：筛选胶囊的未选中态就是中性灰底、不上色。
        //
        // 按项目的按钮语言（`Buttons.kt`）：主动作用 `PrimaryButton`，
        // 不抢主色的用 `TonalButton`（**实心**，不是描边 —— 描边会被读成「不能点」）。
        // 「全部开始」是这一页的主动作（队列存在的意义就是下载），所以给它主色。
        //
        // ⚠️ **不可用时置灰，不隐藏** —— 同一组里的按钮忽隐忽现会让旁边那个跳位。
        // 这也是列表页多选操作条早就定下的做法（「禁用比点了没反应诚实」）。
        PrimaryButton(
            onClick = onStartAll,
            enabled = canStartAll,
            contentPadding = PaddingValues(horizontal = Spacing.md),
        ) {
            Icon(
                imageVector = Icons.Filled.PlayArrow,
                contentDescription = null,
                modifier = Modifier.size(Sizes.IconInline),
            )
            Spacer(Modifier.width(Spacing.xs))
            Text("全部开始", maxLines = 1)
        }

        TonalButton(
            onClick = onPauseAll,
            enabled = canPauseAll,
            contentPadding = PaddingValues(horizontal = Spacing.md),
        ) {
            Icon(
                imageVector = Icons.Filled.Pause,
                contentDescription = null,
                modifier = Modifier.size(Sizes.IconInline),
            )
            Spacer(Modifier.width(Spacing.xs))
            Text("全部暂停", maxLines = 1)
        }

        Spacer(Modifier.weight(1f))

        IconButton(onClick = onToggleSelecting) {
            Icon(
                imageVector = Icons.Filled.Checklist,
                contentDescription = "多选",
            )
        }
    }
}

@Composable
private fun SelectionActions(
    selectedCount: Int,
    startableCount: Int,
    onStart: () -> Unit,
    onDelete: () -> Unit,
) {
    // 容器和书架两列共用 `SelectionActionBar`，差别只在里面放哪几个按钮
    SelectionActionBar {
        // 选中的都是已经在排队 / 正在下的时它没东西可做 —— 禁用比点了没反应诚实
        PrimaryButton(
            onClick = onStart,
            modifier = Modifier.weight(1f),
            enabled = startableCount > 0,
        ) { Text("开始下载") }

        TonalButton(
            onClick = onDelete,
            modifier = Modifier.weight(1f),
            enabled = selectedCount > 0,
        ) { Text("删除") }
    }
}

@Composable
private fun DownloadRow(
    item: DownloadEntity,
    /** 作品类别，见 `QueueRow.category`。`null` = 库里没有，封面上的胶囊整块不显示。 */
    category: String?,
    imgDomains: List<String>,
    selecting: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    /** 这一行在整列里的位置，见 `AlbumRow` 的同名参数。 */
    position: SettingsCardPosition = SettingsCardPosition.SINGLE,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = groupedCardShape(position, ListCardCorner, ListCardInnerCorner),
        // 多选态给选中项换个底 —— 只靠左边那个勾选框，滚起来很容易看漏
        color = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
    ) {
        // ⚠️ 进度条和按钮都在**封面右边那一列里**，不是铺在整行下面。
        // 早先它们是 `Column` 里并排的兄弟：封面上一行、进度条一行、按钮一行 ——
        // 每一行都只有左半边有内容，右半边全空，而封面反而成了这一块里最小的东西。
        // 收进文字列之后，右边那一列自成一块（标题 → 状态 → 进度 → 操作），
        // 封面回到「这一块的配图」的位置。
        Row(
            modifier = Modifier.fillMaxWidth().padding(Spacing.md),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            // Top 而不是 Center：这一列的高度由文字和按钮决定，封面和标题的**上沿**
            // 对齐比「封面在行里居中」更重要。
            verticalAlignment = Alignment.Top,
        ) {
            AlbumCover(
                coverUrl = coverUrl(item.cover, imgDomains),
                albumId = item.aid,
                iconSize = Sizes.IconRow,
                // ⚠️ 多选标记画在**封面左上角**，不在行首另开一列 —— 同 `AlbumRow`。
                // 原来这里是行首一个 `Checkbox`，它把封面整体右推：
                // 多选态和平时是两种行布局，切换时整行会横移一下。
                // `AlbumCover` 里的标记和角标一样是自绘的小圆，不带 48dp 触达热区
                // （整行已经是点击目标，勾选框自己不接事件）。
                selected = if (selecting) selected else null,
                badgeSize = Sizes.BadgeList,
                // 类别压在缩略图底部 —— **和网格卡片、别的列表行是同一套语言**
                // （半透明黑胶囊 + 底部渐变）。取不到就整块不显示，见参数说明。
                captionStart = category?.takeIf { it.isNotBlank() },
                // 和 AlbumCard 一样用竖版封面比例，避免不同条目高度参差
                modifier = Modifier
                    .width(Sizes.ThumbRowTall)
                    .aspectRatio(Sizes.CoverAspect)
                    .clip(AppShapes.Cover),
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                // 标题排版**与列表行 `AlbumRow` 同一档**（`bodyLarge` + SemiBold + 两行固定）：
                // 同一个 App 里「作品标题」不该因为页面不同而大一号小一号。
                // ⚠️ `minLines = 2` 让行高恒定，否则一行标题的行会比两行标题的矮一截 ——
                // 那正是「有的卡片大有的卡片小」在列表形态下的版本。
                // 实测这一档让右栏正好 132dp = 缩略图高度（88 / 2:3），不多不少。
                Text(
                    text = maskedTitle(item.title, item.aid, LocalWorkMode.current),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    minLines = 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                // 状态行：**图标 + 文案 + 体积**。
                //
                // 图标随状态变（见 `DownloadEntity.statusIcon`）—— 光靠文字的话
                // 「排队中 / 等待下载 / 下载中」三个词扫过去是一片，而这一页最常见的
                // 动作恰恰是「扫一眼看哪本在跑」。
                //
                // 体积跟在后面而不是单开一行：这一列再加一行就又要回头放大封面
                // （见 `Sizes.ThumbRowTall` 的说明），而这里右边本来就有富余。
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // 16dp（`Sizes.IconInline`）：和 `labelSmall`（11sp）配着看不会喧宾夺主 ——
                    // 它是给「扫一眼」用的，不需要和按钮图标一样重。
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
                        text = "${item.statusText()} · ${item.sizeText()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (item.status == DownloadStatus.FAILED) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                // 「等待下载」不画进度条 —— 它没在动，画一条停住的条会让人以为卡住了。
                // 但已经下了一部分的（暂停时）画出来是有意义的：知道进度到哪了。
                if (item.status == DownloadStatus.RUNNING ||
                    (item.status == DownloadStatus.PAUSED && item.doneCount > 0)
                ) {
                    LinearProgressIndicator(
                        progress = { item.progress },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                // 多选态下整屏只该有一套操作 —— 每行再挂一排按钮会打乱「点行 = 勾选」
                if (!selecting) {
                    // 两个按钮走**两套**样式，不再是一对长得一样的描边按钮：
                    //
                    // - 左边那个是这一行的主动作，用填充的主色。图标跟着状态走 ——
                    //   在跑的给 ⏸（按下去是暂停），等着的给 ▶（按下去是开始）。
                    //   只靠「暂停 / 开始」两个字区分，扫一眼分不出这行在不在跑。
                    // - 右边是删除，是个**破坏性**动作，保持描边 + 中性色。
                    //   给它主色会和「开始」抢；给它红色则在队列里太扎眼。
                    //   和底部多选那一对（`SelectionActions`）是同一套分工。
                    val running = item.status == DownloadStatus.RUNNING ||
                        item.status == DownloadStatus.QUEUED

                    // 两个按钮里的图标都走 `Sizes.IconInline`（16dp）而不是默认的 24dp：
                    // 两个按钮挤在文字列里，每个只分到约 104dp 宽，而按钮自带的左右内边距
                    // 加起来就有 48dp —— 留给「图标 + 间隔 + 两个字」的只剩 50dp 出头。
                    // 图标再大就要把「暂停」两个字挤断行了。
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        PrimaryButton(
                            onClick = if (running) onPause else onStart,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = Spacing.md),
                        ) {
                            Icon(
                                imageVector = if (running) {
                                    Icons.Filled.Pause
                                } else {
                                    Icons.Filled.PlayArrow
                                },
                                contentDescription = null,
                                modifier = Modifier.size(Sizes.IconInline),
                            )
                            Spacer(Modifier.width(Spacing.xs))
                            Text(if (running) "暂停" else "开始", maxLines = 1)
                        }

                        TonalButton(
                            onClick = onDelete,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = Spacing.md),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = null,
                                modifier = Modifier.size(Sizes.IconInline),
                            )
                            Spacer(Modifier.width(Spacing.xs))
                            Text("删除", maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DeleteDialog(
    aids: List<Long>,
    items: List<DownloadEntity>,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    // ⚠️ 不可逆 —— 这可能是用户唯一留存的一份内容
    val titles = aids.mapNotNull { aid -> items.firstOrNull { it.aid == aid }?.title }
    val mode = LocalWorkMode.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (aids.size == 1) "删除这条下载？" else "删除这 ${aids.size} 条？") },
        text = {
            Text(
                when {
                    aids.size == 1 && titles.size == 1 ->
                        "会把《${maskedTitle(titles.first(), aids.first(), mode)}》移出队列，" +
                            "已下好的页图一起删掉，删了要重新下。"

                    else -> "会把选中的移出队列，已下好的页图一起删掉，删了要重新下。"
                },
            )
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("删除") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
