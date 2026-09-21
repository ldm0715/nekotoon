package com.wnacgreader.app.ui.shelf

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wnacgreader.app.data.api.dto.AlbumBrief
import com.wnacgreader.app.data.db.ShelfRow
import com.wnacgreader.app.data.prefs.AlbumViewMode
import com.wnacgreader.app.data.repo.DEFAULT_GROUP_NAME
import com.wnacgreader.app.data.repo.FavoriteGroupItem
import com.wnacgreader.app.data.repo.toBrief
import com.wnacgreader.app.ui.common.AlbumGrid
import com.wnacgreader.app.ui.common.AlbumList
import com.wnacgreader.app.ui.common.EmptyBox
import com.wnacgreader.app.ui.common.FavoriteGroupPickerSheet
import com.wnacgreader.app.ui.common.GroupNameDialog
import com.wnacgreader.app.ui.common.ListToolbar
import com.wnacgreader.app.ui.common.SearchBar
import com.wnacgreader.app.ui.common.TonalButton
import com.wnacgreader.app.ui.common.SelectionActionBar
import com.wnacgreader.app.ui.common.SelectionToolbar
import com.wnacgreader.app.ui.common.formatDate
import com.wnacgreader.app.ui.common.rememberTabPager
import com.wnacgreader.app.ui.theme.Spacing

private val SHELF_TABS = listOf("收藏", "浏览记录", "已缓存")

/**
 * 待确认的批量操作。
 *
 * 三种动作的确认文案差别很大（一个是删本机文件、一个是删记录 + 进度、
 * 一个是移出分组、一个是取消收藏），所以带上是哪一种。
 * **共用一个对话框**，按 `kind` 分岔 —— 比开四个对话框少四分之三的重复。
 */
private enum class DeleteKind { HISTORY, CACHED, REMOVE_FROM_GROUP, UNFAVORITE }

private fun DeleteKind.title(count: Int): String = when (this) {
    DeleteKind.REMOVE_FROM_GROUP -> if (count == 1) "移出这一条？" else "移出这 $count 条？"
    DeleteKind.UNFAVORITE -> if (count == 1) "取消收藏这一条？" else "取消这 $count 条的收藏？"
    else -> if (count == 1) "删除这一条？" else "删除这 $count 条？"
}

/** 确认键上写的是**动作**，不是笼统的「确定」—— 四个动作差别很大，写清楚才防误触。 */
private fun DeleteKind.confirmLabel(): String = when (this) {
    DeleteKind.CACHED, DeleteKind.HISTORY -> "删除"
    DeleteKind.REMOVE_FROM_GROUP -> "移出"
    DeleteKind.UNFAVORITE -> "取消收藏"
}

private data class PendingDelete(val kind: DeleteKind, val aids: List<Long>)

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
 * ## 三个 tab 顶上那条不叫「页头」
 *
 * 分割线**下面**才是内容这一侧的控件，坐在页面底色上：
 *
 * - 「收藏」：`FavoriteGroupBar` —— 换分组是这里的最高频动作，摊成一条常驻的
 *   分组条，一步就切，而且当前在哪个分组一直看得见。左边的 `⌕` 是给分组多到
 *   条里扫不完时用的（带搜索的完整列表）。
 * - 「浏览记录」：通用 `ListToolbar`，只有右边的视图切换 —— 这一列没有可筛的维度。
 * - 「已缓存」：通用 `ListToolbar`，也只有右边的视图切换。它现在是和另外两列
 *   同一套行 / 卡片了（见 `CachedTab`），网格形态装得下。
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
    // 内部三个 tab 的载体。`index` 只是镜像（供 tab 行高亮），pager 才是事实来源 ——
    // 点 tab、手滑、`visited` 门禁三件事全收在 `TabPager` 里，首页用的是同一套。
    val tabPager = rememberTabPager(SHELF_TABS.size)

    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val cached by viewModel.cached.collectAsStateWithLifecycle()
    val viewMode by viewModel.viewMode.collectAsStateWithLifecycle()
    val groups by viewModel.groups.collectAsStateWithLifecycle()
    val selectedGroupId by viewModel.selectedGroupId.collectAsStateWithLifecycle()
    val memberships by viewModel.memberships.collectAsStateWithLifecycle()

    // 收藏分组名，卡片左下角那个胶囊用它。
    //
    // ⚠️ **一本可以同时属于多个分组**，卡片上放不下全部 —— 取 `groups` 顺序里的**第一个**。
    // 用 `groups` 的顺序而不是 `Set` 的迭代顺序：后者不稳定，同一本会在两次重组之间
    // 跳来跳去。`groups` 里「默认」那一项的 `id` 是 `null`，这里天然跳过。
    val groupNameOf: (AlbumBrief) -> String? = remember(groups, memberships) {
        { brief ->
            val mine = memberships[brief.id].orEmpty()
            groups.firstOrNull { g -> g.id?.let { it in mine } == true }?.name
        }
    }

    // 弹层的可见性归屏幕本地状态，不进 ViewModel —— 全 App 惯例（见 `DownloadsScreen` 的删除确认）
    var groupSheetOpen by rememberSaveable { mutableStateOf(false) }
    var groupTarget by remember { mutableStateOf<AlbumBrief?>(null) }
    var renaming by remember { mutableStateOf<FavoriteGroupItem?>(null) }
    var deleting by remember { mutableStateOf<FavoriteGroupItem?>(null) }

    // ---- 搜索 / 多选 ----
    //
    // 全部挂在 `remember(tabPager.index)` 上：**换 tab 自动重置**。搜索词和勾选是
    // 「对着当前这一列」的临时状态，带到另一列去只会让人以为筛选失效了。
    //
    // 手滑也算换 tab（`index` 跟着 pager 走），所以这一条对手滑同样生效。
    //
    // 不进 ViewModel —— 同「弹层的可见性归屏幕本地状态」那条惯例。
    var searching by remember(tabPager.index) { mutableStateOf(false) }
    var query by remember(tabPager.index) { mutableStateOf("") }
    var selecting by remember(tabPager.index) { mutableStateOf(false) }
    var selected by remember(tabPager.index) { mutableStateOf(emptySet<Long>()) }

    /** 待确认的批量删除。带上「哪一列」—— 两列的确认文案不一样。 */
    var pendingDelete by remember { mutableStateOf<PendingDelete?>(null) }

    // 过滤逻辑在 `ShelfFilter.kt` —— 那里解释了为什么不写在这个文件里。
    //
    // ⚠️ 收藏那份喂进去的是 `favorites`（**已经按分组筛过**），所以搜索天然只作用于
    // 当前分组。喂全量的话，在某个分组里搜索会冒出别的分组的作品。
    val favoritesShown = remember(favorites, query) { filterFavorites(favorites, query) }
    val historyShown = remember(history, query) { filterHistory(history, query) }
    val cachedShown = remember(cached, query) { filterCached(cached, query) }

    // 「选中集 ⊆ 可见集」。
    //
    // ⚠️ **必须显式求交，而且每次组合都要**：按查询词过滤掉的行如果还留在 selected 里，
    // 「删除」就会删掉**屏幕外**的东西 —— 这是这类界面最容易出的事故。
    // `DownloadsViewModel` 里是同一套，那边写在 Flow 里，这里没有 Flow 可用，
    // 所以在组合期求交。
    //
    // 两个 `remember` 都**无条件执行**（不用 `when (tabPager.index)` 分支）：
    // 分支会让 remember 槽位错位，那是这套代码库里已经踩过的坑（见 `ShelfTab` 的注释）。
    val favoritesIds = remember(favoritesShown) { favoritesShown.mapTo(HashSet()) { it.album.aid } }
    val historyIds = remember(historyShown) { historyShown.mapTo(HashSet()) { it.album.aid } }
    val cachedIds = remember(cachedShown) { cachedShown.mapTo(HashSet()) { it.download.aid } }
    val visibleIds: Set<Long> = when (tabPager.index) {
        // 收藏那份是「当前分组 + 当前查询」的交集，所以「全选」选的正是当前分组
        // 里筛出来的那些 —— 用户要的「作用仅限当前分组」
        0 -> favoritesIds
        1 -> historyIds
        else -> cachedIds
    }
    // 已经满足时复用原实例，否则每次组合都产出新 Set，下游白白重组（同 DownloadsViewModel）
    val effectiveSelected = remember(selected, visibleIds) {
        if (visibleIds.containsAll(selected)) selected else selected intersect visibleIds
    }
    val allSelected = visibleIds.isNotEmpty() && effectiveSelected.size == visibleIds.size

    fun toggleSelect(aid: Long) {
        // 以 effectiveSelected 为基准：被查询词过滤掉的那些顺手丢掉，
        // 不然它们会以「看不见但被选中」的形式活到删除那一步
        selected = if (aid in effectiveSelected) effectiveSelected - aid else effectiveSelected + aid
    }

    fun exitSelection() {
        selecting = false
        selected = emptySet()
    }

    // 查重按全量算；重命名时把分组自己原来的名字排掉，否则「不改名直接确定」会被判重
    val existingGroupNames = remember(groups, renaming) {
        groups.map { it.name }.filter { it != renaming?.name }
    }

    // 工具栏那个筛选 chip 上的字：当前在哪个分组。`selectedGroupId == null` 就是「默认」= 全部收藏
    val currentGroupLabel = groups.firstOrNull { it.id == selectedGroupId }?.name
        ?: DEFAULT_GROUP_NAME

    Column(modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // 标题与 tab 都直接画在**页面底色**上 —— 原来这层是 `surfaceContainerLow`
                // （卡片面），靠"卡片头 + 分割线"和内容区拉开。四个 tab 共用那套版式，
                // 是"翻到哪页都像同一页"的主因。现在的层次由字号建立，见
                // `docs/changes/ui-refresh.md`。
                .background(MaterialTheme.colorScheme.background),
        ) {
            Column(
                modifier = Modifier.padding(
                    start = Spacing.lg,
                    end = Spacing.lg,
                    top = Spacing.lg,
                    bottom = Spacing.sm,
                ),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                // 页面大标题：全 App 唯一一档（原为 titleLarge 22sp）
                Text("书架", style = MaterialTheme.typography.headlineSmall)
                Text(
                    text = "收藏点开是作品详情，浏览记录点开直接接着读。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            PrimaryTabRow(
                selectedTabIndex = tabPager.index,
                divider = {},
                // 跟着头部一起落到页面底色上，否则这一条会是突兀的白色横带
                containerColor = MaterialTheme.colorScheme.background,
            ) {
                SHELF_TABS.forEachIndexed { index, label ->
                    Tab(
                        selected = tabPager.index == index,
                        onClick = { tabPager.select(index) },
                        text = { Text(label) },
                        // 同 HomeScreen：不显式传的话三个标签全是主色
                        selectedContentColor = MaterialTheme.colorScheme.primary,
                        unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // 收藏 tab：顶部一条**常驻的**分组条（左边 ⌕ + 横向滚动的胶囊 + 右边视图切换）。
        // 换分组是这个页面最高频的动作，收进弹层要多走两步并吃一次全屏遮罩。
        //
        // 浏览记录 tab：只有右边的视图切换，用通用工具栏 —— 那一列没有可筛的维度，
        // 摆一个点了没用的筛选按钮是假的（同 `SearchScreen`）。
        //
        // 「已缓存」也用通用工具栏（只有右边的视图切换）：它现在是和另外两列同一套
        // 行/卡片了，网格形态装得下。
        // 三列各自三种形态，占的是同一个位置：平时 / 搜索中 / 多选中。
        //
        // **搜索态和多选态互斥** —— 进多选时先关掉搜索，否则「全选」选的是
        // 筛完的那一部分，而用户以为是全部，这笔账说不清。
        when {
            selecting -> SelectionToolbar(
                selectedCount = effectiveSelected.size,
                allSelected = allSelected,
                onToggleSelectAll = {
                    // 同一个按钮点两下：全选 / 取消全选。
                    // 选的是**当前可见**的那些（分组 + 查询筛完之后的那份）。
                    selected = if (allSelected) emptySet() else visibleIds
                },
                onExit = { exitSelection() },
            )

            searching -> SearchBar(
                query = query,
                onQueryChange = { query = it },
                onClose = {
                    searching = false
                    query = ""
                },
                placeholder = "搜索标题",
            )

            // 三列共用**同一个工具栏**。收藏列只是多一个分组筛选 chip ——
            // 它打开的就是原来那个 `⌕` 的弹层（点一行 = 切到那个分组并关闭）。
            //
            // ⚠️ 这里曾经是一条**常驻的横向胶囊条**（`FavoriteGroupBar`），
            // 理由是「换分组是这一页最高频的动作，收进弹层要多走两步」。
            // 2026-09-21 去掉了：它是全 App 最后一个自绘工具栏，
            // 而且分组胶囊条的可横滑特性和页面内 tab 的横滑手势在同一个方向上。
            // 分组多的时候，一条纵向可搜索的列表（弹层）比横着滚七屏更好找。
            else -> ListToolbar(
                viewMode = viewMode,
                onViewModeChange = viewModel::setViewMode,
                // 只有收藏列有可筛的维度；另外两列传 null = 不显示筛选按钮
                filterLabel = if (tabPager.index == 0) currentGroupLabel else null,
                // 高亮只用来标「筛选正在生效」——「默认」= 全部收藏，是默认条件，不高亮
                filterActive = tabPager.index == 0 && selectedGroupId != null,
                onFilterClick = { groupSheetOpen = true },
                onSearchClick = { searching = true },
                onSelectClick = { selecting = true },
            )
        }

        Box(Modifier.weight(1f)) {
            // 三个内部 tab 用 **pager** 而不是裸 `when` —— 理由同 `HomeScreen` 里那段
            // 注释：`when` 切走会销毁整棵子树、而且外面没有 `SaveableStateProvider`
            // 接着，滚动位置必然丢。
            //
            // ⚠️ 这是**可滑**的那一层（外层四个大 tab 的 pager 是
            // `userScrollEnabled = false`）。收藏页的分组条自带 `isolateHorizontalScroll()`
            // —— 手指落在它上面只滚分组，不翻页。
            HorizontalPager(
                state = tabPager.pager,
                userScrollEnabled = true,
                beyondViewportPageCount = SHELF_TABS.size - 1,
                key = { SHELF_TABS[it] },
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                if (page !in tabPager.visited) {
                    Box(Modifier.fillMaxSize())
                    return@HorizontalPager
                }
                when (page) {
                    0 -> ShelfTab(
                        rows = favoritesShown,
                        imgDomains = imgDomains,
                        viewMode = viewMode,
                        // 搜不到时不要说「还没有收藏」—— 那句会让用户以为收藏丢了
                        emptyText = when {
                            query.isNotBlank() -> "没有匹配的作品。"
                            selectedGroupId == null ->
                                "还没有收藏。\n\n在作品详情页点 ♥ 就加进来了。"
                            else ->
                                "这个分组还没有作品。\n\n长按收藏里的作品可以把它加进来。"
                        },
                        // ⚠️ 点按 = **接着读**，长按 = 看详情 —— 和「浏览记录」那一列完全一致。
                        // 2026-09-20 之前这里是「点按进详情」，两列行为不同；
                        // 统一之后「书架里的卡片」在用户眼里就只有一套操作。
                        onClick = { id -> if (selecting) toggleSelect(id) else onContinueReading(id) },
                        selectedOf = { brief ->
                            if (selecting) brief.id in effectiveSelected else null
                        },
                        // 分组归属不再走长按（那一列现在是「看详情」），改由行内的「分组管理」按钮。
                        onAlbumLongClick = { onOpenDetail(it.id) },
                        onAddDownload = viewModel::addToQueue,
                        onManageGroups = { groupTarget = it },
                        // 「收藏」列每本都是收藏过的，♥ 角标在这里是噪声
                        showFavoriteBadge = false,
                        // 收藏列显示「什么时候收进来的」
                        timeMetaOf = { row -> row.addedAt?.let { "收藏：${formatDate(it)}" } },
                        // 收藏列独有的：卡片左下角标出这本在哪个分组（列表视图只给图标）
                        groupOf = groupNameOf,
                        // 换分组 = 换条件，两个滚动 state 必须重建（见 ShelfTab 里的说明）
                        scrollKey = selectedGroupId,
                    )

                    1 -> ShelfTab(
                        rows = historyShown,
                        imgDomains = imgDomains,
                        viewMode = viewMode,
                        // 搜不到时说「没有匹配的作品」，**不能**沿用「还没有浏览记录」——
                        // 那句会让用户以为记录被清空了
                        emptyText = if (query.isNotBlank()) {
                            "没有匹配的作品。"
                        } else {
                            "还没有浏览记录。\n\n看过的作品会自动出现在这里。"
                        },
                        // 多选态下点一下是**勾选**，不是接着读
                        onClick = { id -> if (selecting) toggleSelect(id) else onContinueReading(id) },
                        selectedOf = { brief ->
                            if (selecting) brief.id in effectiveSelected else null
                        },
                        // 点按 = 接着读（这一页的主语义），长按 = 去看作品详情
                        onAlbumLongClick = { onOpenDetail(it.id) },
                        onAddDownload = viewModel::addToQueue,
                        onAddFavorite = viewModel::addFavorite,
                        onRemoveFavorite = viewModel::removeFavorite,
                        // 浏览记录列显示「最后一次看是什么时候」。
                        // ⚠️ 取的是 `lastSeenAt` 而不是 `viewedAt` —— 后者只是「进详情页那一刻」，
                        // 和这一列的排序表达式（`COALESCE(updatedAt, viewedAt)`）对不上，
                        // 会出现「排第 1 的写着三天前、排第 2 的写着刚刚」。
                        timeMetaOf = { row -> row.lastSeenAt?.let { "浏览：${formatDate(it)}" } },
                    )

                    else -> CachedTab(
                        items = cachedShown,
                        imgDomains = imgDomains,
                        viewMode = viewMode,
                        emptyText = if (query.isNotBlank()) {
                            "没有匹配的作品。"
                        } else {
                            "还没有下载完成的内容。\n\n在「下载」页把书下完，这里就能断网读。"
                        },
                        onClick = { id -> if (selecting) toggleSelect(id) else onContinueReading(id) },
                        selectedOf = { row ->
                            if (selecting) row.download.aid in effectiveSelected else null
                        },
                        // 单条删除（行内按钮 / 网格长按菜单）和批量删除走**同一个确认框**，
                        // 所以这里只是把「要删哪几个」交给上面
                        onRequestDelete = { aids ->
                            pendingDelete = PendingDelete(DeleteKind.CACHED, aids)
                        },
                        onOpenDetail = onOpenDetail,
                    )
                }
            }
        }

        // 批量操作条：只在多选态出现，放在列表**之外**
        // （`Column` 里 `Box(weight(1f))` 的兄弟位置），否则会跟着列表一起滚
        if (selecting) {
            SelectionActionBar {
                // 「移出分组」只在**选中了具体分组**时才有意义 ——
                // 「默认」是「全部收藏」这个虚拟集合，没有「移出去」可言，
                // 摆一个点了没用的按钮是假的。
                if (tabPager.index == 0 && selectedGroupId != null) {
                    TonalButton(
                        onClick = {
                            pendingDelete = PendingDelete(
                                kind = DeleteKind.REMOVE_FROM_GROUP,
                                aids = effectiveSelected.toList(),
                            )
                        },
                        modifier = Modifier.weight(1f),
                        enabled = effectiveSelected.isNotEmpty(),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.RemoveCircleOutline,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(Spacing.xs))
                        Text("移出分组")
                    }
                }

                val (label, icon) = if (tabPager.index == 0) {
                    // 收藏列剩下那个是「取消收藏」——比「删除」重，
                    // 因为它连别的分组里的归属一起拿掉
                    "取消收藏" to Icons.Filled.FavoriteBorder
                } else {
                    "删除" to Icons.Outlined.DeleteOutline
                }
                val kind = when {
                    tabPager.index == 0 -> DeleteKind.UNFAVORITE
                    tabPager.index == 2 -> DeleteKind.CACHED
                    else -> DeleteKind.HISTORY
                }

                TonalButton(
                    onClick = {
                        pendingDelete = PendingDelete(
                            kind = kind,
                            aids = effectiveSelected.toList(),
                        )
                    },
                    modifier = Modifier.weight(1f),
                    // 一个都没选时禁用，比点了没反应诚实
                    enabled = effectiveSelected.isNotEmpty(),
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(Spacing.xs))
                    Text(label)
                }
            }
        }
    }

    pendingDelete?.let { pending ->
        val count = pending.aids.size
        // 分组名进确认文案 —— 「移出分组」不点名的话用户不知道移出的是哪个
        val groupName = groups.firstOrNull { it.id == selectedGroupId }?.name.orEmpty()

        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(pending.kind.title(count)) },
            text = {
                Text(
                    when (pending.kind) {
                        // 已缓存删的是本机文件 —— 这可能是用户唯一留存的一份内容
                        DeleteKind.CACHED ->
                            "会删掉这 $count 本本机上的全部页图，删了要重新下。"

                        // ⚠️ 「阅读进度也一起清掉」必须写出来。用户确认的就是这件事，
                        // 含糊成「从浏览记录里删掉」等于骗人 —— 详情页那句
                        // 「继续阅读（第 13 / 67 页）」会跟着消失。
                        DeleteKind.HISTORY ->
                            "会把这 $count 本从浏览记录里删掉，阅读进度也一起清掉，" +
                                "下次打开从第 1 页开始。"

                        // 说清楚「只是移出」，否则用户会以为连收藏一起没了
                        DeleteKind.REMOVE_FROM_GROUP ->
                            "会把这 $count 本从「$groupName」里移出，" +
                                "收藏和其他分组都不受影响。"

                        // ⚠️ 最后半句是用户真正在赌的东西：他可能只是想清空分组，
                        // 以为再收一次就回来了，而实际上分组归属已经被一起清掉了。
                        DeleteKind.UNFAVORITE ->
                            "会取消这 $count 本的收藏，所有分组里都会消失，" +
                                "重新收藏不会回到原来的分组。"
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val aids = pending.aids
                    val kind = pending.kind
                    val groupId = selectedGroupId
                    pendingDelete = null
                    // 操作完退出多选态：列表已经变了，留着一堆勾选没有意义
                    exitSelection()
                    when (kind) {
                        DeleteKind.CACHED -> viewModel.deleteDownloads(aids)
                        DeleteKind.HISTORY -> viewModel.forgetHistory(aids)
                        // 「移出分组」只有在选中了具体分组时才会被发起，这里再兜一次
                        DeleteKind.REMOVE_FROM_GROUP ->
                            groupId?.let { viewModel.removeFromGroup(it, aids) }

                        DeleteKind.UNFAVORITE -> viewModel.unfavorite(aids)
                    }
                }) { Text(pending.kind.confirmLabel()) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("取消") }
            },
        )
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

    // 弹层里的 `⋯` → 这两个对话框。
    renaming?.let { item ->
        GroupNameDialog(
            title = "重命名分组",
            existing = existingGroupNames,
            initial = item.name,
            onConfirm = { name ->
                viewModel.renameGroup(item.id!!, name)
                renaming = null
            },
            onDismiss = { renaming = null },
        )
    }

    deleting?.let { item ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("删除分组「${item.name}」？") },
            text = {
                Text(
                    "只是解散这个分组，里面的 ${item.count} 本作品不会取消收藏，" +
                        "它们仍然留在「默认」里。",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteGroup(item.id!!)
                        deleting = null
                    },
                ) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("取消") } },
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
    /**
     * 是否显示封面右上角那个 ♥ 角标。
     *
     * 「收藏」tab 传 `false` —— 那一列每一本都是收藏过的，再给每张封面挂一个 ♥
     * 是纯噪声，而且会盖住 100dp 缩略图的右上角。⬇ 角标不受这个开关影响：
     * 「这本下没下过」在收藏列里仍然是有信息量的。
     */
    showFavoriteBadge: Boolean = true,
    /**
     * 行尾那个时间项取哪一个字段，**返回整句带标签的文案**（如 `收藏：2026-09-17`）。
     *
     * **两个 tab 取的不是同一个时间**，所以由调用方给：
     * - 「收藏」→ `addedAt`（什么时候收进来的）
     * - 「浏览记录」→ `lastSeenAt`（最后一次看是什么时候）
     *
     * 标签不能省：元信息行已经没有图标了，一个光秃秃的日期分不出是哪一个时间。
     * 返回 `null` 表示这一行没有时间可显示（比如收藏时间是空的），整项不出现。
     */
    timeMetaOf: (ShelfRow) -> String? = { null },
    /**
     * 这一本归属的**收藏分组名**。默认 null → 不画。
     *
     * 只有「收藏」tab 会传 —— 分组信息挂在收藏上，另外两列根本没有。
     * 网格卡片显示**文字**，列表行只显示**图标**（缩略图放不下名字），
     * 这个差别在 `AlbumCover` 里收口。
     *
     * ⚠️ 一本可以同时属于多个分组，这里取 `groups` 顺序里的**第一个**。
     */
    groupOf: (AlbumBrief) -> String? = { null },
    /** 多选态。**`null` = 不在多选态**；见 `AlbumRow` 的同名参数。 */
    selectedOf: (AlbumBrief) -> Boolean? = { null },
    /** 透传给 `AlbumList` 的行内动作，见 `AlbumRow`。网格视图下没有按钮。 */
    onAddDownload: ((AlbumBrief) -> Unit)? = null,
    onAddFavorite: ((AlbumBrief) -> Unit)? = null,
    onRemoveFavorite: ((AlbumBrief) -> Unit)? = null,
    onManageGroups: ((AlbumBrief) -> Unit)? = null,
) {
    // ⚠️ **这两个 state 必须在任何提前返回之前**。
    //
    // Compose 的位置记忆靠「同一个函数里所有 `remember*` 每次都以相同顺序执行」。
    // 下面的 `if (rows.isEmpty()) { …; return }` 一旦生效，这两个槽位就整段消失，
    // 恢复出来的滚动位置被直接丢掉 —— 表现就是「切回来永远回到顶部」。
    // 书架在数据到达之前 `rows` 恰好是空列表（`ShelfViewModel` 用的是
    // `WhileSubscribed(5_000)` + `initialValue = emptyList()`），所以这条路径必然走到。
    //
    // 两个滚动 state 挂在**这一层**：换 viewMode 会把下面分支的整棵子树销毁重建，
    // state 若留在组件内部就一起没了，翻到后面再切一下会被丢回第一条。
    //
    // ⚠️ 和 `AlbumListPane` 同一套做法，同一套局限：**只是 index 近似对齐**，
    // 网格一行 ≈ 列表三条，行高差三倍，做不到像素级一致。取舍的理由见那边。
    //
    // `rememberSaveable(inputs)` 的语义恰好就是这里要的「换 `scrollKey` = 换分组 = 重建」：
    // inputs 变了就不恢复旧值，和原来 `remember(scrollKey)` 一模一样。
    val gridState = rememberSaveable(scrollKey, saver = LazyGridState.Saver) { LazyGridState() }
    val listState = rememberSaveable(scrollKey, saver = LazyListState.Saver) { LazyListState() }
    LaunchedEffect(viewMode) {
        when (viewMode) {
            AlbumViewMode.LIST -> listState.requestScrollToItem(gridState.firstVisibleItemIndex)
            AlbumViewMode.GRID -> gridState.requestScrollToItem(listState.firstVisibleItemIndex)
        }
    }

    if (rows.isEmpty()) {
        EmptyBox(emptyText)
        return
    }

    // 「读到 12 / 67」。
    //
    // **没读过的那种给「67 页」**：读过的行下面有一条进度条、上面有「读到 12/67」，
    // 总页数已经在里面了；没读过的什么都没有，只有一行时间 —— 那时候告诉用户
    // 「这本有多少页」才是他唯一想知道的事。
    val rowByAid = remember(rows) { rows.associateBy { it.album.aid } }
    val progressTextOf: (AlbumBrief) -> String? = { brief ->
        rowByAid[brief.id]?.let { row ->
            val total = row.pageCount ?: row.album.pages
            if (row.hasProgress) {
                "读到 ${(row.pageIndex ?: 0) + 1} / $total"
            } else {
                total.takeIf { it > 0 }?.let { "$it 页" }
            }
        }
    }

    // 进度条。下完的下载行有进度条，这里光一行小字是同一件事的两种表现。
    // `hasProgress` 为假（还停在第 1 页）的行**不画** —— 一条几乎没动过的进度条
    // 只会让每一行都多出一道横线。
    val progressBarOf: (AlbumBrief) -> Float? = { brief ->
        rowByAid[brief.id]
            ?.takeIf { it.hasProgress }
            ?.let { row ->
                val total = row.pageCount ?: row.album.pages
                if (total <= 0) null else ((row.pageIndex ?: 0) + 1).toFloat() / total
            }
    }

    // 时间那一项由调用方给：收藏列是「收藏时间」，浏览记录列是「最后一次看的时间」。
    // 两个 tab 共用这一个 `ShelfTab`，但这两个时间不是一个字段 —— 见 [ShelfRow]。
    val timeOf: (AlbumBrief) -> String? = { brief ->
        rowByAid[brief.id]?.let { timeMetaOf(it) }
    }

    val albums = rows.map { it.album.toBrief() }

    // 元信息：**只有列表视图用**。网格卡的文字区放不下「读到 12/67 · 收藏：2026-09-17」
    // 这一串（卡片只有 165dp 宽），那里只保留标题 + 一条进度条。
    val metaOf: (AlbumBrief) -> List<String>? = { brief ->
        (listOfNotNull(progressTextOf(brief)) + listOfNotNull(timeOf(brief)))
            .takeIf { it.isNotEmpty() }
    }

    if (viewMode == AlbumViewMode.LIST) {
        AlbumList(
            albums = albums,
            imgDomains = imgDomains,
            onAlbumClick = { onClick(it.id) },
            state = listState,
            metaOf = metaOf,
            progressOf = progressBarOf,
            hasGroupOf = { groupOf(it) != null },
            showFavoriteBadge = showFavoriteBadge,
            selectedOf = selectedOf,
            onAlbumLongClick = onAlbumLongClick,
            onAddDownload = onAddDownload,
            onAddFavorite = onAddFavorite,
            onRemoveFavorite = onRemoveFavorite,
            onManageGroups = onManageGroups,
        )
    } else {
        AlbumGrid(
            albums = albums,
            imgDomains = imgDomains,
            onAlbumClick = { onClick(it.id) },
            state = gridState,
            progressOf = progressBarOf,
            groupOf = groupOf,
            showFavoriteBadge = showFavoriteBadge,
            selectedOf = selectedOf,
            onAlbumLongClick = onAlbumLongClick,
        )
    }
}
