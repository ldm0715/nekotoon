package com.wnacgreader.app.ui.shelf

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wnacgreader.app.data.api.dto.AlbumBrief
import com.wnacgreader.app.data.db.ShelfRow
import com.wnacgreader.app.data.prefs.AlbumViewMode
import com.wnacgreader.app.data.repo.DEFAULT_GROUP_NAME
import com.wnacgreader.app.data.repo.toBrief
import com.wnacgreader.app.ui.common.AlbumGrid
import com.wnacgreader.app.ui.common.AlbumList
import com.wnacgreader.app.ui.common.EmptyBox
import com.wnacgreader.app.ui.common.FavoriteGroupPickerSheet
import com.wnacgreader.app.ui.common.ListToolbar
import com.wnacgreader.app.ui.theme.Spacing

private val SHELF_TABS = listOf("收藏", "浏览记录", "已缓存")

/**
 * 书架。
 *
 * - **收藏**：手动标记的，点卡片进详情页（这是内容管理，不是续读）
 * - **浏览记录**：读过的和看过的，点卡片**直接进阅读器**（这是「继续阅读」的主入口）
 * - **已缓存**：下完的书，可断网阅读。**下载的任务管理不在这里** ——
 *   排队、开始、暂停、删任务全在底部导航的「下载」tab，两边数据源都不同
 *   （这里是 `observeDone()`，那里是 `observeQueue()`；两边正好互补、不重叠）。
 *
 * ## 为什么有说明头，以及它为什么有独立底色
 *
 * 这是全 App 唯一一个顶部直接就是 tab 条的页面（首页有搜索栏，设置页有区块标题），
 * 从状态栏直接切到三个 tab 显得很突兀。所以补一个页面标题，
 * 外加一行说明 —— 说明写的是**三个 tab 点开行为不一样**这件事：
 * 「收藏」点开是作品详情（内容管理），「浏览记录」点开直接接着读。
 * 这个区别光看标签看不出来，比写「这里放收藏和记录」有信息量，
 * 也不会和空状态的文案重复。
 *
 * 层次靠**底色明度差**做（这套主题的分层手法，见 `Colors.kt`）：
 * 整个头部块 —— 标题、说明、tab 条 —— 坐在 `surfaceContainerLow`（卡片面）上，
 * 内容留在页面底色 `GroupedBg` 上。之前三者同底，标题、说明、tab、网格
 * 全都糊在一层平面里，读不出哪里是「页头」哪里是「内容」。
 *
 * ⚠️ `PrimaryTabRow` **必须**显式传 `containerColor` —— 它的默认值是 `surface`
 * （页面底色），不传就会在头部块中间横切出一条异色带。
 * `divider = {}` 则是去掉它默认那条通栏分割线。
 *
 * ⚠️ tab 内容必须包在 `Box(Modifier.weight(1f))` 里。`Column` 给非 weighted 子项的
 * 高度约束是「剩余高度之外的全部」，`fillMaxSize` 的列表会溢出到屏幕外。
 */
@Composable
fun ShelfScreen(
    viewModel: ShelfViewModel,
    imgDomains: List<String>,
    onOpenDetail: (Long) -> Unit,
    onContinueReading: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val cached by viewModel.cached.collectAsStateWithLifecycle()
    val viewMode by viewModel.viewMode.collectAsStateWithLifecycle()
    val groups by viewModel.groups.collectAsStateWithLifecycle()
    val selectedGroupId by viewModel.selectedGroupId.collectAsStateWithLifecycle()
    val memberships by viewModel.memberships.collectAsStateWithLifecycle()

    // 弹层的可见性归屏幕本地状态，不进 ViewModel —— 全 App 惯例（见 `DownloadsScreen` 的删除确认）
    var groupSheetOpen by rememberSaveable { mutableStateOf(false) }
    var groupTarget by remember { mutableStateOf<AlbumBrief?>(null) }

    Column(modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerLow),
        ) {
            Column(
                modifier = Modifier.padding(
                    start = Spacing.lg,
                    end = Spacing.lg,
                    top = Spacing.lg,
                    bottom = Spacing.md,
                ),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                Text("书架", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "收藏点开是作品详情，浏览记录点开直接接着读。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            PrimaryTabRow(
                selectedTabIndex = tab,
                divider = {},
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                SHELF_TABS.forEachIndexed { index, label ->
                    Tab(
                        selected = tab == index,
                        onClick = { tab = index },
                        text = { Text(label) },
                        // 同 HomeScreen：不显式传的话三个标签全是主色
                        selectedContentColor = MaterialTheme.colorScheme.primary,
                        unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // 头部块与内容区的分界。深色下 `surfaceContainerLow`(#1A1C1E) 和页面底
        // (#101112) 只差一点，光靠明度差不够，补一条细线把边界钉住。
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // 视图切换键。放在分割线**下面**（内容这一侧，页面底色上）——
        // 上面那块是「页头」，坐在 `surfaceContainerLow` 上，工具栏不属于页头。
        //
        // 「已缓存」不给：那一列每条只有封面、标题和一排文字按钮，
        // 网格形态装不下、摆一个只有单向的切换键是假的。
        if (tab < 2) {
            ListToolbar(
                viewMode = viewMode,
                onViewModeChange = viewModel::setViewMode,
                // 只有「收藏」有可筛的维度。浏览记录传 null = 不摆一个点了没用的按钮
                // （同 `SearchScreen`，见 `ListToolbar` 的 KDoc）。
                filterLabel = if (tab == 0) {
                    groups.firstOrNull { it.id == selectedGroupId }?.name ?: DEFAULT_GROUP_NAME
                } else {
                    null
                },
                // 「默认」是默认条件，不高亮 —— 沿用分类页那条规矩
                filterActive = tab == 0 && selectedGroupId != null,
                onFilterClick = { groupSheetOpen = true },
            )
        }

        Box(Modifier.weight(1f)) {
            when (tab) {
                0 -> ShelfTab(
                    rows = favorites,
                    imgDomains = imgDomains,
                    viewMode = viewMode,
                    emptyText = if (selectedGroupId == null) {
                        "还没有收藏。\n\n在作品详情页点 ♥ 就加进来了。"
                    } else {
                        "这个分组还没有作品。\n\n长按收藏里的作品可以把它加进来。"
                    },
                    onClick = onOpenDetail,
                    onAlbumLongClick = { groupTarget = it },
                    // 换分组 = 换条件，两个滚动 state 必须重建（见 ShelfTab 里的说明）
                    scrollKey = selectedGroupId,
                )

                1 -> ShelfTab(
                    rows = history,
                    imgDomains = imgDomains,
                    viewMode = viewMode,
                    emptyText = "还没有浏览记录。\n\n看过的作品会自动出现在这里。",
                    onClick = onContinueReading,
                )

                else -> CachedTab(
                    items = cached,
                    imgDomains = imgDomains,
                    onOpen = onContinueReading,
                    onDelete = viewModel::deleteDownload,
                )
            }
        }
    }

    if (groupSheetOpen) {
        FavoriteGroupSheet(
            groups = groups,
            selectedId = selectedGroupId,
            onDismiss = { groupSheetOpen = false },
            onSelect = { id ->
                viewModel.selectGroup(id)
                groupSheetOpen = false
            },
            onCreate = viewModel::createGroup,
            onRename = viewModel::renameGroup,
            onDelete = viewModel::deleteGroup,
        )
    }

    groupTarget?.let { album ->
        FavoriteGroupPickerSheet(
            groups = groups,
            checked = memberships[album.id].orEmpty(),
            // 「收藏」tab 里的每一行都是收藏过的，所以「默认」那行恒为已勾选
            favorited = true,
            onDismiss = { groupTarget = null },
            onConfirm = { ids, newNames ->
                viewModel.setGroups(album.id, ids, newNames)
                groupTarget = null
            },
        )
    }
}

@Composable
private fun ShelfTab(
    rows: List<ShelfRow>,
    imgDomains: List<String>,
    viewMode: AlbumViewMode,
    emptyText: String,
    onClick: (Long) -> Unit,
    onAlbumLongClick: ((AlbumBrief) -> Unit)? = null,
    /**
     * 变这个值表示「换了筛选条件」，两个滚动 state 会跟着重建。
     *
     * ⚠️ 不重建的话，从「默认」（可能几百条）切到某个只有 3 条的分组时，
     * `firstVisibleItemIndex` 还是旧分组的 —— 新列表一进去就被顶到中段甚至直接触发加载更多。
     * 同一件事在 `AlbumListPane` 里也是显式回顶处理的。传 `null`（浏览记录）则不重建，
     * 换视图模式时的位置保持不受影响。
     */
    scrollKey: Any? = null,
) {
    if (rows.isEmpty()) {
        EmptyBox(emptyText)
        return
    }

    // 「读到 12/67」。AlbumGrid 只吃 AlbumBrief，进度得靠 aid 反查。
    // 建一次 map，别在每张卡片里线性扫。
    val progressByAid = remember(rows) { rows.associateBy { it.album.aid } }
    val progressOf: (AlbumBrief) -> String? = { brief ->
        progressByAid[brief.id]
            ?.takeIf { it.hasProgress }
            ?.let { "读到 ${(it.pageIndex ?: 0) + 1} / ${it.pageCount ?: it.album.pages}" }
    }

    val albums = rows.map { it.album.toBrief() }

    // 两个滚动 state 挂在**这里**：换 viewMode 会把下面分支的整棵子树销毁重建，
    // state 若留在组件内部就一起没了，翻到后面再切一下会被丢回第一条。
    //
    // ⚠️ 和 `AlbumListPane` 同一套做法，同一套局限：**只是 index 近似对齐**，
    // 网格一行 ≈ 列表三条，行高差三倍，做不到像素级一致。取舍的理由见那边。
    val gridState = remember(scrollKey) { LazyGridState() }
    val listState = remember(scrollKey) { LazyListState() }
    LaunchedEffect(viewMode) {
        when (viewMode) {
            AlbumViewMode.LIST -> listState.requestScrollToItem(gridState.firstVisibleItemIndex)
            AlbumViewMode.GRID -> gridState.requestScrollToItem(listState.firstVisibleItemIndex)
        }
    }

    if (viewMode == AlbumViewMode.LIST) {
        AlbumList(
            albums = albums,
            imgDomains = imgDomains,
            onAlbumClick = { onClick(it.id) },
            state = listState,
            metaOf = progressOf,
            onAlbumLongClick = onAlbumLongClick,
        )
    } else {
        AlbumGrid(
            albums = albums,
            imgDomains = imgDomains,
            onAlbumClick = { onClick(it.id) },
            state = gridState,
            subtitleOf = progressOf,
            onAlbumLongClick = onAlbumLongClick,
        )
    }
}
