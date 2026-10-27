package com.nekotoon.app.ui.downloads

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nekotoon.app.data.api.coverUrl
import com.nekotoon.app.data.db.DownloadEntity
import com.nekotoon.app.data.db.DownloadStatus
import com.nekotoon.app.data.db.QueueRow
import com.nekotoon.app.ui.common.SeriesGroup
import com.nekotoon.app.ui.common.groupBySeries
import com.nekotoon.app.data.download.needsNotificationAsk
import com.nekotoon.app.ui.common.AlbumCover
import com.nekotoon.app.ui.common.EmptyBox
import com.nekotoon.app.ui.common.LocalActiveTab
import com.nekotoon.app.ui.common.LocalBottomBarOverlap
import com.nekotoon.app.ui.common.LocalWorkMode
import com.nekotoon.app.ui.common.LocalGoCached
import com.nekotoon.app.ui.common.LocalGoHome
import com.nekotoon.app.ui.common.LocalLibraryIds
import com.nekotoon.app.ui.common.LocalMorphFlight
import com.nekotoon.app.ui.common.LocalNotifier
import com.nekotoon.app.ui.common.listColumns
import com.nekotoon.app.ui.common.PrimaryButton
import com.nekotoon.app.ui.common.RowActionButton
import com.nekotoon.app.ui.common.SelectionActionCluster
import com.nekotoon.app.ui.common.SelectionIconAction
import com.nekotoon.app.ui.common.SelectionToolbar
import com.nekotoon.app.ui.common.maskedTitle
import com.nekotoon.app.ui.common.sizeText
import com.nekotoon.app.ui.common.statusIcon
import com.nekotoon.app.ui.common.statusText
import com.nekotoon.app.ui.common.takeCoverOff
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import kotlinx.coroutines.flow.filter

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
 * ## 没有页面标题，但顶部有一条常驻的读数
 *
 * 大标题去掉了：底部导航的胶囊已经写着「下载」。整页操作（全部开始 / 全部暂停 / 多选）
 * 收进右下角的 `QueueActionsMenu`，队列为空时整舱不出现。
 *
 * 顶端那一条（`DownloadsSummaryBar`：队列读数 + 已缓存入口）**常驻**，理由不是「多显示点信息」，
 * 而是**多选态要能在同一个槽位原地替换**：`SelectionToolbar` 与它同高（56dp），
 * 互斥显示时整页零位移。队列空了它也不撤（那时右边那枚恰恰最有用）。
 *
 * ⚠️ 「加入队列 ≠ 开始下载」那句说明**也一起删了**。详情页那个开关只把书写进队列
 * （状态 `PAUSED`），要在这里点「开始」才真跑。现在靠列表里逐行的开始 / 暂停按钮
 * 自证；若真出现「点了下载没反应」的反馈，正解是改**详情页那个开关**的文案，
 * 不是把标题块加回来。
 */
@Composable
fun DownloadsScreen(
    viewModel: DownloadsViewModel,
    imgDomains: List<String>,
    /** 队列里点一下就是去看这本的详情 —— 下完的已经不在这一页了。 */
    onOpenDetail: (Long) -> Unit,
    /** 点合集卡：进这个合集的下载管理 */
    onOpenSeries: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // 同一合集的各话收成一张卡，点进去逐话管理；多选仍按单话走，合集卡不参与多选
    val cards = remember(state.queue) { queueCards(state.queue) }

    // 空队列那一屏唯一的去处。二级页（「设置 → 存储 → 去下载页管理」压上来的那个）
    // 拿到的是 AppNav 覆写过的那一份，会先 pop 掉二级页再切 tab —— 见 `LocalGoHome`。
    val goHome = LocalGoHome.current
    val notify = LocalNotifier.current

    // 顶部那条右边的入口。与 `goHome` 同一形态 —— 两件事（切 tab、弹掉二级页）
    // 都收在 `AppNavHost` 的那一处实现里，本页签名不用多一个参数（它有两个调用点）。
    val goCached = LocalGoCached.current

    // null = 没有待确认的删除；非空 = 要删的那几个（单条删除就是只有一个元素的列表）
    var pendingDelete by remember { mutableStateOf<List<Long>?>(null) }

    // ---- 「开始下载」的统一入口 ----
    //
    // 全 App **只有这一页真正启动下载**（详情页 / 阅读器 / 列表页的入口只 addToQueue，
    // 写的是 PAUSED，不启动），所以通知权限就挂在这里，三处动作（单条 / 全部 / 多选）共用一个包装。
    //
    // ⚠️ **下载先跑、权限后问，顺序不能反。** 反过来的话，「拒绝一次通知权限」会被读成
    // 「点开始没反应」—— 而通知本来就是附加物，拒绝它不该影响下载本身。
    //
    // 一次停留只问一次。用 `remember` 而**不是** `rememberSaveable`：后者会把「问过了」
    // 带过进程重建，等于记了一个持久化标记，与 `reader-page-export.md` 那条
    // 「拒绝后不记标记，下次照系统默认再弹」相反。
    // （四个 tab 全部常驻组合，所以 `remember` 也能扛住切 tab 来回。）
    var notifyAsked by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val notifyPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        // 同意的话什么都不用说 —— 下一次进度更新通知就出来了。
        if (!granted) notify("没有通知权限，下载进度不会显示在通知栏")
    }
    val startDownload: (() -> Unit) -> Unit = { action ->
        action()
        if (!notifyAsked && needsNotificationAsk(context)) {
            notifyAsked = true
            notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // 浮起舱的展开态。临时态归屏幕本地状态，不进 ViewModel —— 同全 App 惯例
    var menuOpen by remember { mutableStateOf(false) }

    // ⚠️ 声明在 `if (queue.isEmpty())` 分支**之外**：列表清空再填满时滚动位置不该丢，
    // 而且下面要用它读「有没有在滚」。
    val listState = rememberLazyListState()

    // 队列里已经没有「能开始」的了 = 都在跑。
    // `DownloadStatus.canStart` / `canPause` 在队列范围内正好互补（前者 PAUSED/FAILED/CANCELLED、
    // 后者 QUEUED/RUNNING，DONE 不会留在队列里），所以「队列开没开」不用另存一个字段 ——
    // 那个谓词同时就是 DAO 里「全部开始」那条 UPDATE 的 WHERE。
    val allRunning = !state.queue.any { it.download.status.canStart }

    // 队列空（三个动作全无意义）或多选态（工具条 + 操作条已经接管整页）时整舱不出现
    val showMenu = state.queue.isNotEmpty() && !state.selecting

    // 舱不出现之后把状态也归零，否则退出多选时它会自己又开着
    LaunchedEffect(showMenu) { if (!showMenu) menuOpen = false }

    // 列表一开始滚就收起 —— 这是唯一不抢手势的「点外面收起」。
    // ⚠️ 全屏透明遮罩那条路走不通：它是盖在列表之上的**兄弟节点**，命中测试会停在
    // 它身上，列表再也收不到 DOWN（同 `PageChrome` 里记的那类坑）。
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }
            .filter { it }
            .collect { menuOpen = false }
    }

    // 多选态的返回键出口。⚠️ `LocalActiveTab` 不能省 —— 这一页常驻组合，
    // 且 `selecting` 在 ViewModel 里（切 tab 不会重置），不判断就会去抢别的 tab 的返回键。
    BackHandler(enabled = LocalActiveTab.current && state.selecting) {
        viewModel.setSelecting(false)
    }

    Column(modifier.fillMaxSize()) {
        // 顶端这一格**恒占 56dp**：平时是队列读数 + 已缓存入口，多选态换成下面这条工具栏。
        //
        // ⚠️ **两个形态互斥、共用这一个槽位，不许叠起来**：叠起来 = 进多选时下面的列表整条
        // 下移 56dp（`Box(weight(1f))` 的上沿就是列表的基准），而且空态会被 `StateLayout` 的
        // 窗口居中补偿再顶一下，两头都在动。互斥则槽位高度一字不变，列表和空态一个像素都不动。
        // 这也是 `SelectionToolbar` 那句「同构替换」唯一正确的用法。
        if (state.selecting) {
            SelectionToolbar(
                selectedCount = state.selectedCount,
                allSelected = state.allSelected,
                onToggleSelectAll = viewModel::toggleSelectAll,
                onExit = { viewModel.setSelecting(false) },
            )
        } else {
            DownloadsSummaryBar(
                runningCount = state.runningCount,
                waitingCount = state.waitingCount,
                onGoCached = goCached,
            )
        }

        Box(Modifier.weight(1f)) {
            if (state.queue.isEmpty()) {
                // ⚠️ 必须仍然直接挂在这个 `Box` 下：`StateLayout` 靠 `positionInWindow()`
                // 把自己补成**窗口居中**（见它的注释），中间多一层容器测量基准就变了。
                EmptyBox(
                    icon = Icons.Outlined.CloudDownload,
                    title = "队列是空的",
                    description = "在作品详情页点「下载」把书加进队列。",
                    modifier = Modifier.fillMaxSize(),
                    action = { PrimaryButton(onClick = goHome) { Text("去首页逛逛") } },
                )
            } else {
                // 按可用宽度分列（见 `listColumns`）—— 手机上是一列、平板竖持 / 横屏是两列。
                BoxWithConstraints(Modifier.fillMaxSize()) {
                val columns = listColumns(maxWidth)
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    // 和 `AlbumList` 一致：每行是一张**独立**的 12dp 圆角卡，行间 8dp。
                    // 底部留的不是页面边距，是浮起舱**塌缩态**占掉的那一条：
                    // 钮离底 12 + 钮高 48 + 一点呼吸。展开态会盖住最后两行 —— 浮层的正常行为，
                    // 那时用户在操作菜单，不在看那两行；按展开态留会让底部常年空掉一大块。
                    // 再加一层底栏浮层压住的高度（二级页里是 0）。
                    //
                    // 顶部 8 而不是 16：上面那条读数自己下面已留了 8dp（它 48dp 的行里
                    // 32dp 的胶囊上下各 8），合起来才是「胶囊上 16 / 下 16」—— 同 `ListToolbar`。
                    contentPadding = PaddingValues(
                        start = Spacing.lg,
                        top = Spacing.sm,
                        end = Spacing.lg,
                        bottom = Spacing.md + Sizes.TouchTarget + Spacing.sm +
                            LocalBottomBarOverlap.current,
                    ),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    // 每 [columns] 条一行。`key` 取该行第一条的 aid —— 与网格一样按 id 记账。
                    items(
                        count = (cards.size + columns - 1) / columns,
                        key = { row -> cards[row * columns].download.aid },
                    ) { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        ) {
                            for (column in 0 until columns) {
                                val index = row * columns + column
                                if (index >= cards.size) {
                                    // 末行只剩一条时补个空位，剩下那条才不会被拉成整行宽
                                    Spacer(Modifier.weight(1f))
                                    continue
                                }
                                val item = cards[index]
                                val seriesCard = item.download.seriesId == SERIES_CARD
                                // ⚠️ `key` 不能省：循环次数会随档位变（单列 ↔ 两列）。
                                key(item.download.aid) {
                                    DownloadRow(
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
                                        modifier = Modifier.weight(1f).animateItem(),
                                        onClick = {
                                            // 要离开（去详情 / 要开始选了），舱没必要还开着
                                            menuOpen = false
                                            // 队列里点一下就是看这本 —— 下完了才可能进阅读器，
                                            // 但下完的已经不在这一页了，所以这里统一去详情页
                                            when {
                                                seriesCard -> onOpenSeries(item.download.aid)
                                                state.selecting -> viewModel.toggleSelection(item.download.aid)
                                                else -> onOpenDetail(item.download.aid)
                                            }
                                        },
                                        onStart = { startDownload { viewModel.start(item.download.aid) } },
                                        onPause = { viewModel.pause(item.download.aid) },
                                        onDelete = { pendingDelete = listOf(item.download.aid) },
                                        seriesCard = seriesCard,
                                    )
                                }
                            }
                        }
                    }
                }
                }
            }

            if (showMenu) {
                QueueActionsMenu(
                    expanded = menuOpen,
                    onExpandedChange = { menuOpen = it },
                    allRunning = allRunning,
                    onToggleQueue = {
                        // ⚠️ 这里**不收起**：图标要当场从 ▶ 翻成 ⏸。收起来的话用户就看不见
                        // 这枚按钮现在处于哪个状态了 —— 那正是「一个按钮两种状态」的全部意义。
                        // 暂停那条不包 `startDownload`：它不会产生通知。
                        if (allRunning) viewModel.pauseAll() else startDownload(viewModel::startAll)
                    },
                    onSelectMode = {
                        // 模式开关不是动作：点完整舱收起来，交给下面的多选态
                        menuOpen = false
                        viewModel.setSelecting(true)
                    },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        // 右 16 与底栏胶囊右缘齐；底距 = 胶囊自己离屏幕底的距离 + 胶囊高，
                        // 也就是让它停在**胶囊上方**同样的 12dp 处（二级页里这一项是 0）。
                        .padding(
                            end = Spacing.lg,
                            bottom = Spacing.md + LocalBottomBarOverlap.current,
                        ),
                )
            }

            // 多选态的批量操作簇。它和浮起舱**占同一个位置**（`showMenu` 在 selecting
            // 时本来就是 false），换进换出时锚点不动 —— 同书架两列。
            //
            // ⚠️ 这一簇是**浮层**，会压住最后一行右下角。以前那条横条是占布局的、
            // 一点不遮；换成竖排圆钮之后遮一点，和浮起舱展开态一样是浮层的正常行为。
            if (state.selecting) {
                SelectionActions(
                    selectedCount = state.selectedCount,
                    startableCount = state.startableCount,
                    onStart = { startDownload(viewModel::startSelected) },
                    onDelete = { pendingDelete = state.selected.toList() },
                    modifier = Modifier.align(Alignment.BottomEnd),
                )
            }
        }
    }

    pendingDelete?.let { aids ->
        // 合集卡不进多选、没有删除键，这里拿到的都是单话
        DeleteDialog(
            aids = aids,
            items = state.queue.map { it.download },
            onConfirm = {
                viewModel.removeMany(aids)
                pendingDelete = null
                notify("已删除 ${aids.size} 本的下载")
            },
            onDismiss = { pendingDelete = null },
        )
    }
}

@Composable
private fun SelectionActions(
    selectedCount: Int,
    startableCount: Int,
    onStart: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 竖排图标圆钮簇，书架两列用的是同一套（`SelectionActionCluster`）。
    // 全 App 只有这一种多选操作簇 —— 以前这里是横排文字胶囊，和书架的形态不同，
    // 也和本页行内那个浮起舱（`QueueActionsMenu` 的圆钮）不同，一个页面里两种长相。
    //
    // ⚠️ 顺序：**破坏性的放最上**（离拇指最远），**主动作放最下**（贴着拇指）。
    SelectionActionCluster(modifier) {
        // 选中的都是已经在排队 / 正在下的时它没东西可做 —— 禁用比点了没反应诚实
        SelectionIconAction(
            icon = Icons.Outlined.DeleteOutline,
            // 没有文字了，无障碍读到的就是这一句
            contentDescription = "删除",
            onClick = onDelete,
            enabled = selectedCount > 0,
        )

        SelectionIconAction(
            icon = Icons.Filled.PlayArrow,
            contentDescription = "开始下载",
            onClick = onStart,
            enabled = startableCount > 0,
            // 这一簇里**唯一**那个主动作
            emphasized = true,
        )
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
    /** 合集卡：只显示汇总状态，操作进二级页做 */
    seriesCard: Boolean = false,
    modifier: Modifier = Modifier,
) {
    // 收藏角标。**下载 ≠ 收藏** —— 这个 ♥ 说的是「这本也在我的收藏里」，
    // 是这一页别处看不到的信息，不是冗余。
    // ⚠️ 不带 `cached` / `queued`：这一页每一条都是队列里的东西，
    // 再挂一个 ⬇✓ / ⬇ 才是纯噪声（这一行自己的状态行 + 进度条已经说得很清楚）。
    val favorites = LocalLibraryIds.current.favorites

    // 封面形变用：这一格在屏幕上的位置，点的那一刻交给 `MorphFlight`
    var coverRect by remember { mutableStateOf<Rect?>(null) }
    val flight = LocalMorphFlight.current

    Surface(
        onClick = {
            // 先交出「缩略图从哪儿起飞」**再**导航（顺序不能反，见 `takeCoverOff`）
            flight.takeCoverOff(coverRect, coverUrl(item.cover, imgDomains), item.aid)
            onClick()
        },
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
        // 早先它们是 `Column` 里并排的兄弟：封面上一行、进度条一行、按钮一行 ——
        // 每一行都只有左半边有内容，右半边全空，而封面反而成了这一块里最小的东西。
        // 收进文字列之后，右边那一列自成一块（标题 → 状态 → 操作），
        // 封面回到「这一块的配图」的位置；进度条横铺在整张卡片的底边上。
        //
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
                    // 原来这里是行首一个 `Checkbox`，它把封面整体右推：
                    // 多选态和平时是两种行布局，切换时整行会横移一下。
                    // `AlbumCover` 里的标记和角标一样是自绘的小圆，不带 48dp 触达热区
                    // （整行已经是点击目标，勾选框自己不接事件）。
                    selected = if (selecting) selected else null,
                    badgeSize = Sizes.BadgeList,
                    // 收藏角标（右下角），见上面 `favorites` 那条说明。
                    favorite = item.aid in favorites,
                    // 类别压在缩略图底部 —— **和网格卡片、别的列表行是同一套语言**。
                    // 取不到就整块不显示，见参数说明。
                    topEnd = category?.takeIf { it.isNotBlank() },
                    // 体积压在缩略图**左下角**。原来它跟在状态文案后面
                    // （「下载中 5 / 20 · 12.3 MB」）—— 状态那句本身就会随进度变长，
                    // 后面再挂一个只会把「扫一眼看哪本在跑」要读的那半句先挤掉。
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
                    // 标题排版**与列表行 `AlbumRow` 同一档**（`bodyMedium` + SemiBold + 两行固定）：
                    // 同一个 App 里「作品标题」不该因为页面不同而大一号小一号。
                    // ⚠️ `minLines = 2` 让行高恒定，否则一行标题的行会比两行标题的矮一截。
                    Text(
                        text = maskedTitle(item.title, item.aid, LocalWorkMode.current),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        minLines = 2,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    // 状态行：**图标 + 文案 + 体积**。
                    //
                    // 图标随状态变（见 `DownloadEntity.statusIcon`）—— 光靠文字的话
                    // 「排队中 / 等待下载 / 下载中」三个词扫过去是一片，而这一页最常见的
                    // 动作恰恰是「扫一眼看哪本在跑」。**这个图标是状态而不是装饰，
                    // 所以不跟着别处的元信息一起去掉。**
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
                            // 只剩状态。体积搬到封面左下角了（见上面的 `bottomStartText`）。
                            text = if (seriesCard) "${item.pageCount} 话在队列中" else item.statusText(),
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
                    if (!selecting && !seriesCard) {
                        // 左边是主动作（主色实心 + 跟随状态的 ▶/⏸），右边删除降权成浅描边。
                        // 形态见 `RowActionButton`。
                        val running = item.status == DownloadStatus.RUNNING ||
                            item.status == DownloadStatus.QUEUED

                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                            RowActionButton(
                                text = if (running) "暂停" else "开始",
                                onClick = if (running) onPause else onStart,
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
                LinearProgressIndicator(
                    progress = { item.progress },
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(start = Sizes.ThumbRowTall)
                        .height(Sizes.ProgressSlot),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    // 默认轨道色是 `surfaceVariant`，本主题把它映射成了卡片色（等于隐形）
                    trackColor = MaterialTheme.colorScheme.outlineVariant,
                )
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

/** 合集卡的标记：借用 `seriesId` 这一格，真实数据里不会出现这个值。 */
private const val SERIES_CARD = -1L

/**
 * 队列 → 卡片：同一合集的各话收成一张，aid 换成 sid，标题 / 封面取合集，
 * `pageCount` 写成这一组在队列里的话数（下完的已离开队列，不在这里）。
 */
private fun queueCards(queue: List<QueueRow>): List<QueueRow> =
    groupBySeries(queue, { it.download.aid }, { it.download.seriesId }).map { group ->
        when (group) {
            is SeriesGroup.Single -> group.row
            is SeriesGroup.Series -> {
                val first = group.rows.first()
                first.copy(
                    download = first.download.copy(
                        aid = group.key,
                        title = first.seriesTitle ?: first.download.title,
                        cover = first.seriesCover ?: first.download.cover,
                        doneCount = 0,
                        pageCount = group.rows.size,
                        bytes = group.rows.sumOf { it.download.bytes },
                        seriesId = SERIES_CARD,
                    ),
                )
            }
        }
    }
