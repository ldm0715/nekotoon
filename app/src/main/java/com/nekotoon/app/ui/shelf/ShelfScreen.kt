package com.nekotoon.app.ui.shelf

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.HeartBroken
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DownloadDone
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.data.db.AlbumEntity
import com.nekotoon.app.data.db.ShelfRow
import com.nekotoon.app.data.prefs.AlbumViewMode
import com.nekotoon.app.data.prefs.ShelfMode
import com.nekotoon.app.data.repo.ALL_GROUP_NAME
import com.nekotoon.app.data.repo.AccountState
import com.nekotoon.app.data.repo.GroupFilter
import com.nekotoon.app.data.repo.groupLabelOf
import com.nekotoon.app.data.repo.toAlbumEntity
import com.nekotoon.app.data.repo.toBrief
import com.nekotoon.app.ui.common.AccountLoginDialog
import com.nekotoon.app.ui.common.AlbumGrid
import com.nekotoon.app.ui.common.AlbumMenuActions
import com.nekotoon.app.ui.common.AlbumRowMeta
import com.nekotoon.app.ui.common.AppDialog
import com.nekotoon.app.ui.common.AppTabRow
import com.nekotoon.app.ui.common.AlbumList
import com.nekotoon.app.ui.common.EmptyBox
import com.nekotoon.app.ui.common.RowMetric
import com.nekotoon.app.ui.common.RowMetricIcon
import com.nekotoon.app.ui.common.RowTag
import com.nekotoon.app.ui.common.RowTagIcon
import com.nekotoon.app.ui.common.expandKeys
import com.nekotoon.app.ui.common.groupBySeries
import com.nekotoon.app.ui.common.pagesLabel
import com.nekotoon.app.ui.common.seriesReadProgress
import com.nekotoon.app.ui.common.seriesStatusLabel
import com.nekotoon.app.ui.common.FavoriteGroupPickerSheet
import com.nekotoon.app.ui.common.GroupPickerIntent
import com.nekotoon.app.ui.common.ListToolbar
import com.nekotoon.app.ui.common.ToolbarAction
import com.nekotoon.app.ui.common.ToolbarFilter
import com.nekotoon.app.ui.common.LocalActiveTab
import com.nekotoon.app.ui.common.LocalGoHome
import com.nekotoon.app.ui.common.LocalLibraryIds
import com.nekotoon.app.ui.common.LocalNotifier
import com.nekotoon.app.ui.common.PrimaryButton
import com.nekotoon.app.ui.common.SearchBar
import com.nekotoon.app.ui.common.SelectionActionCluster
import com.nekotoon.app.ui.common.SelectionIconAction
import com.nekotoon.app.ui.common.SelectionToolbar
import com.nekotoon.app.ui.common.formatDate
import com.nekotoon.app.ui.common.isIdQuery
import com.nekotoon.app.ui.common.rememberTabPager
import com.nekotoon.app.ui.settings.BackupOverwriteDialog
import com.nekotoon.app.ui.settings.SettingsViewModel
import com.nekotoon.app.ui.settings.webdavSyncHint
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.tabletLayout
import java.time.ZoneId
import kotlinx.coroutines.launch

/**
 * ⚠️ 这四个字符串是内层 `HorizontalPager` 的 **key**（见 `key = { SHELF_TABS[it] }`），
 * 改一个字都会清掉那一列保存的滚动位置；
 * **新增列只能追加在末尾**，插在中间会把后面各列的滚动位置一起对错。
 */
private val SHELF_TABS = listOf("收藏", "浏览记录", "已下载", "标签")

/** 「已下载」那一列。**从 [SHELF_TABS] 反查**，下标会随 tab 增删漂移，别写死数字。 */
internal val SHELF_CACHED_TAB: Int = SHELF_TABS.indexOf("已下载")

private val SHELF_FAVORITES_TAB: Int = SHELF_TABS.indexOf("收藏")
private val SHELF_HISTORY_TAB: Int = SHELF_TABS.indexOf("浏览记录")
private val SHELF_TAGS_TAB: Int = SHELF_TABS.indexOf("标签")

/**
 * 待确认的批量操作。
 *
 * 三种动作的确认文案差别很大（一个是删本机文件、一个是删记录 + 进度、
 * 一个是移出分组、一个是取消收藏），所以带上是哪一种。
 * **共用一个对话框**，按 `kind` 分岔 —— 比开四个对话框少四分之三的重复。
 */
private enum class DeleteKind { HISTORY, CACHED, REMOVE_FROM_GROUP, UNFAVORITE }

/**
 * 对话框标题。⚠️ 批量操作簇现在**只有图标、没有文字**，所以「这个动作管多宽的范围」
 * 全靠标题 + 正文 + 确认键三处一起交代 —— 「取消收藏」那句必须点名**全部**。
 */
private fun DeleteKind.title(count: Int): String = when (this) {
    DeleteKind.REMOVE_FROM_GROUP -> if (count == 1) "移出这一条？" else "移出这 $count 条？"
    DeleteKind.UNFAVORITE -> if (count == 1) "取消这 1 本的全部收藏？" else "取消这 $count 本的全部收藏？"
    else -> if (count == 1) "删除这一条？" else "删除这 $count 条？"
}

/**
 * 确认键上写的是动作，不是笼统的「确定」—— 四个动作差别很大，写清楚才防误触。
 * 作用范围（移出当前分组 vs 取消全部收藏）由对话框标题与正文交代，按钮保持 2~4 字避免撑高换行。
 */
private fun DeleteKind.confirmLabel(): String = when (this) {
    DeleteKind.CACHED, DeleteKind.HISTORY -> "删除"
    DeleteKind.REMOVE_FROM_GROUP -> "移出"
    DeleteKind.UNFAVORITE -> "取消收藏"
}

private data class PendingDelete(
    val kind: DeleteKind,
    val aids: List<Long>,
    val displayCount: Int = aids.size,
    val isChapter: Boolean = false,
)

/**
 * 待归组的 aid，非空即弹分组弹层。
 *
 * [addFavorites] = 这几本还没收藏，保存时顺手一起收（「浏览记录」/「已缓存」两列）；
 * `false` = 只归组，收藏本身不动（「收藏」列）。
 */
private data class PendingGroups(val aids: List<Long>, val addFavorites: Boolean)

/**
 * 书架。
 *
 * - **收藏**：手动标记的，点卡片进详情页（这是内容管理，不是续读）
 * - **浏览记录**：读过的和看过的，点卡片**直接进阅读器**（这是「继续阅读」的主入口）
 * - **已缓存**：下完的书，可断网阅读。**下载的任务管理不在这里** ——
 *   排队、开始、暂停、删任务全在底部导航的「下载」tab，两边数据源都不同
 *   （这里是 `observeDone()`，那里是 `observeQueue()`；两边正好互补、不重叠）。
 * - **标签**：收藏的标签字符串（画师名等），点一下按该词搜索。**不参与**
 *   搜索 / 多选 / 视图切换 —— 这一列没有作品可筛可选。
 *
 * ## 顶部没有标题
 *
 * 大标题和说明句都去掉了：底部导航的胶囊已经写着「书架」，顶上这条 `AppTabRow`
 * 已经足够撑住页头。原来标题块占掉的 76dp 直接还给列表 —— 首页同理（它上面是搜索框，
 * 本来就没有大标题）。两页共用 `AppTabRow`：Material 档是下划线 tab，简洁档是
 * 浅底胶囊 + 更亮的选中块。
 *
 * ## tab 下面那条才是工具条
 *
 * 四列共用同一个位置，三种形态：平时 / 搜索中 / 多选中（后两者互斥）。
 *
 * - 「收藏」：`ListToolbar` 多一个分组筛选 chip，点开带搜索的分组列表。
 * - 「浏览记录」/「已缓存」：只有右边的视图切换 —— 这两列没有可筛的维度。
 * - 「标签」：**没有工具条** —— 没有作品可筛 / 可选 / 可切视图，计数写在列内
 *   （`TagShelfTab`）。它也不参与搜索与多选。
 *
 * ⚠️ tab 内容必须包在 `Box(Modifier.weight(1f))` 里。`Column` 给非 weighted 子项的
 * 高度约束是「剩余高度之外的全部」，`fillMaxSize` 的列表会溢出到屏幕外。
 *
 * ## 内层列可以被**外部**点名切
 *
 * 下载页那条「已缓存」入口要落到这里的第三列。请求从 `ShelfViewModel.tabRequest` 来、
 * 在本页消费（那条路 `LocalGoCached` 是入口），切法是 [TabPager.jumpTo] 而不是 `select` ——
 * 请求到达时本页还在屏外，切换不该被看见。
 */
@Composable
fun ShelfScreen(
    viewModel: ShelfViewModel,
    /** 与设置页共用同一个实例（全 App 只有一份，见 `AppNav`）；同步键复用它的备份链路。 */
    settingsViewModel: SettingsViewModel,
    imgDomains: List<String>,
    onOpenDetail: (Long) -> Unit,
    onContinueReading: (Long) -> Unit,
    /** 合集：续读某一话（章节 aid, 合集 sid, 是否缓存阅读模式） */
    onReadChapter: (aid: Long, sid: Long, cachedOnly: Boolean) -> Unit,
    /** 同步键在未配置 WebDAV 时的出口：设置 WebDAV 备份。 */
    onOpenWebdavSettings: () -> Unit,
    /** 「标签」列点一行 = 用这个标签去搜。 */
    onTagSearch: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    // 内部四个 tab 的载体。`index` 只是镜像（供 tab 行高亮），pager 才是事实来源 ——
    // 点 tab、手滑、`visited` 门禁三件事全收在 `TabPager` 里，首页用的是同一套。
    val tabPager = rememberTabPager(SHELF_TABS.size)

    // 外部点名切列（下载页那枚「已缓存」）。**必须消费**，否则用户手滑换列之后
    // 转屏 / 重建时会被重放拽回来 —— 见 `ShelfViewModel.tabRequest`。
    val tabRequest by viewModel.tabRequest.collectAsStateWithLifecycle()
    LaunchedEffect(tabRequest?.id) {
        val target = tabRequest?.index ?: return@LaunchedEffect
        // 瞬移而不是 [TabPager.select]：请求到达时本页还在屏外，切换不该被看见，
        // 更不该和外层切 tab 的转场各滑一次。
        tabPager.jumpTo(target)
        viewModel.consumeTabRequest()
    }

    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val allFavorites by viewModel.allFavorites.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val cached by viewModel.cached.collectAsStateWithLifecycle()
    val viewMode by viewModel.viewMode.collectAsStateWithLifecycle()
    val groups by viewModel.groups.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val historyTime by viewModel.historyTime.collectAsStateWithLifecycle()
    val memberships by viewModel.memberships.collectAsStateWithLifecycle()
    val favoriteTags by viewModel.favoriteTags.collectAsStateWithLifecycle()
    val tagGroups by viewModel.tagGroups.collectAsStateWithLifecycle()
    val shelfMode by viewModel.shelfMode.collectAsStateWithLifecycle()
    val defaultGroupId by viewModel.defaultGroupId.collectAsStateWithLifecycle()
    val lastPickedGroupId by viewModel.lastPickedGroupId.collectAsStateWithLifecycle()
    val account by viewModel.account.collectAsStateWithLifecycle()
    val officialSyncState by viewModel.officialSyncState.collectAsStateWithLifecycle()
    val isOfficial = shelfMode == ShelfMode.OFFICIAL
    val isLoggedIn = account is AccountState.LoggedIn
    var showLoginDialog by remember { mutableStateOf(false) }

    val notify = LocalNotifier.current
    // 完整恢复可能移除当前筛选的收藏分组。
    LaunchedEffect(groups, filter) {
        if (filter is GroupFilter.In && groups.isNotEmpty() && groups.none { it.filter == filter }) {
            viewModel.selectGroup(GroupFilter.All)
        }
    }
    LaunchedEffect(viewModel) {
        viewModel.notice.collect { notify(it) }
    }

    // 切入官方模式或官方模式下登录就绪时，自动静默同步一次收藏与浏览记录
    LaunchedEffect(shelfMode, account) {
        if (shelfMode == ShelfMode.OFFICIAL && account is AccountState.LoggedIn) {
            viewModel.syncOfficialFavorites(silent = true)
            viewModel.syncOfficialHistory(silent = true)
        }
    }

    // ---- WebDAV 同步 / 官方同步（收藏与浏览记录工具栏动作键） ----
    val webdavSettings by settingsViewModel.webdavSettings.collectAsStateWithLifecycle()
    val webdavRunning by settingsViewModel.webdavRunning.collectAsStateWithLifecycle()
    val backupPreview by settingsViewModel.backupPreview.collectAsStateWithLifecycle()
    val webdavNotice by settingsViewModel.webdavNotice.collectAsStateWithLifecycle()
    val syncScope = rememberCoroutineScope()
    var syncing by remember { mutableStateOf(false) }
    var syncGuideOpen by remember { mutableStateOf(false) }

    val webdavSyncBusy = syncing || webdavRunning != null
    val startWebdavSync: () -> Unit = {
        if (!webdavSyncBusy) {
            if (webdavSyncHint(webdavSettings) != null) {
                syncGuideOpen = true
            } else {
                syncScope.launch {
                    syncing = true
                    try {
                        settingsViewModel.startBackup()
                    } finally {
                        syncing = false
                    }
                }
            }
        }
    }
    val syncBusy = if (isOfficial) {
        if (tabPager.index == SHELF_HISTORY_TAB) officialSyncState.historyLoading else officialSyncState.syncing
    } else {
        webdavSyncBusy
    }
    val startSync: () -> Unit = {
        if (isOfficial) {
            if (!isLoggedIn) {
                showLoginDialog = true
            } else if (tabPager.index == SHELF_HISTORY_TAB) {
                viewModel.syncOfficialHistory()
            } else {
                viewModel.syncOfficialFavorites()
            }
        } else {
            startWebdavSync()
        }
    }

    // 空态里那颗「去首页逛逛」。三列共用同一个 Local，见 `LocalGoHome`。
    val goHome = LocalGoHome.current
    // 这一页**常驻组合**（pager 四页都在）。同步的三个弹窗必须只在书架可见时组合 ——
    // 否则设置页触发的覆盖确认 / 结果弹窗会在这里再开一个 Dialog window。
    val shelfVisible = LocalActiveTab.current

    // 收藏分组名，卡片左下角那个胶囊用它。
    //
    // ⚠️ **只在「全部」这一列显示**。筛到某个分组时整列都是那一组，每张卡片再挂一个
    // 同一个名字是纯冗余；「未分组」那一列更是天然没有名字可挂。
    //
    // 一本作品在多个分组里时，胶囊是「名字 | +N」（见 `groupLabelOf`）——
    // 卡片放不下全部，但也不该假装它只属于一个。
    val groupNameOf: (AlbumBrief) -> String? = remember(groups, memberships, filter) {
        if (filter is GroupFilter.In) {
            { null }
        } else {
            { brief -> groupLabelOf(groups, memberships, brief.id) }
        }
    }

    // 弹层的可见性归屏幕本地状态，不进 ViewModel —— 全 App 惯例（见 `DownloadsScreen` 的删除确认）
    var groupSheetOpen by rememberSaveable { mutableStateOf(false) }
    var timeSheetOpen by rememberSaveable { mutableStateOf(false) }
    var groupTarget by remember { mutableStateOf<AlbumBrief?>(null) }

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

    /**
     * 待归组的 aid（多选后点「加入收藏」/「加入分组」）。非空即弹分组弹层。
     *
     * 和 [pendingDelete] 一样归屏幕本地状态 —— 同「弹层的可见性归屏幕本地状态」那条惯例。
     * 它**不挂在 `tabPager.index` 上**：弹层是模态的，换不了 tab。
     */
    var pendingGroups by remember { mutableStateOf<PendingGroups?>(null) }

    // 过滤逻辑在 `ShelfFilter.kt` —— 那里解释了为什么不写在这个文件里。
    //
    // `#编号` 模式：编号是精确标识，跨分组、跨时间档找 —— 搜索态下工具条换成了
    // `SearchBar`，分组 / 时间那两枚 chip 根本不可见，限住范围会让用户
    // 误判成「书架里没有」。**标题搜索保持原样，仍受限** —— 这个不对称是有意的，
    // 见 `filterFavorites` 的 KDoc。
    val idMode = isIdQuery(query)

    // ⚠️ 标题搜索喂 `favorites`（**已经按分组筛过**），所以搜索天然只作用于当前分组。
    // 喂全量的话，在某个分组里搜索会冒出别的分组的作品。
    val favoriteSource = if (idMode) allFavorites else favorites
    val favoritesShown = remember(favoriteSource, query) { filterFavorites(favoriteSource, query) }
    val cachedShown = remember(cached, query) { filterCached(cached, query) }
    // 同一合集的各话收成一张卡；多选与删除都按卡片 key 走，删除时再展开成各话
    val cachedGroups = remember(cachedShown) {
        groupBySeries(cachedShown, { it.download.aid }, { it.download.seriesId })
    }

    // 书架两列点合集：读过就直接续读那一话，没读过进详情挑
    fun openShelfItem(id: Long) {
        val row = allFavorites.firstOrNull { it.album.aid == id } ?: history.firstOrNull { it.album.aid == id }
        val chapter = row?.seriesChapterAid
        when {
            row?.album?.isSeries == true && chapter != null -> onReadChapter(chapter, id, false)
            row?.album?.isSeries == true -> onOpenDetail(id)
            else -> onContinueReading(id)
        }
    }

    // 时间分档的窗口锚在**选档那一刻**，不是每帧的 `now`：`System.currentTimeMillis()`
    // 每帧都在变，拿它当 `remember` 的 key 就是每帧把整个列表重筛一遍。
    // 锚在选档那一刻也更符合直觉 —— 「近 7 天」是按下那一下的 7 天。
    //
    // 和搜索**叠加**，不是二选一：搜索只在当前时间档里找 —— 同收藏列「搜索仅限当前分组」
    // 那条（`filterFavorites` 喂的也是已经筛过的那份）。编号模式是唯一的例外。
    val timeAnchor = remember(historyTime) { System.currentTimeMillis() }
    val historyShown = remember(history, query, historyTime, timeAnchor, idMode) {
        val matched = filterHistory(history, query)
        if (idMode) matched
        else filterHistoryByTime(matched, historyTime, timeAnchor, ZoneId.systemDefault())
    }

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
    val cachedIds = remember(cachedGroups) { cachedGroups.mapTo(HashSet()) { it.key } }
    val visibleIds: Set<Long> = when (tabPager.index) {
        // 收藏那份是「当前分组 + 当前查询」的交集，所以「全选」选的正是当前分组
        // 里筛出来的那些 —— 用户要的「作用仅限当前分组」
        SHELF_FAVORITES_TAB -> favoritesIds
        SHELF_HISTORY_TAB -> historyIds
        SHELF_CACHED_TAB -> cachedIds
        // 「标签」列没有作品可选中
        else -> emptySet()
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

    // 多选态的返回键出口。⚠️ `LocalActiveTab` 不能省 —— 这一页常驻组合，
    // 切到别的 tab 之后 `selecting` 仍是 true，不判断就会去抢那边的返回键。
    // 页面组合晚于 `AppNav` 那个 BackHandler，所以这里天然优先，那边不用改。
    BackHandler(enabled = LocalActiveTab.current && selecting) { exitSelection() }

    // 工具栏那个筛选 chip 上的字：当前取值。三态（全部 / 未分组 / 某个分组）都从
    // `groups` 这张合成表里查，没有兜底特例。
    val currentGroupLabel = groups.firstOrNull { it.filter == filter }?.name ?: ALL_GROUP_NAME

    // 当前这一列**有没有内容**。按未经查询过滤的那份算 —— 搜索时整条工具栏换成了
    // `SearchBar`，下面那个分支根本走不到，用哪一份都一样。
    val hasItems = when (tabPager.index) {
        SHELF_FAVORITES_TAB -> favorites.isNotEmpty()
        SHELF_HISTORY_TAB -> history.isNotEmpty()
        SHELF_CACHED_TAB -> cached.isNotEmpty()
        else -> favoriteTags.isNotEmpty()
    }

    // 是否正筛着某个具体分组（「全部」「未分组」都不算）。它决定「取消收藏」那枚
    // 在操作条上和确认键上叫什么 —— 见 `DeleteKind.confirmLabel`。
    val inGroup = filter is GroupFilter.In

    // 收藏集，只用来给提示语算「这次真的新增了几本」。
    val libraryIds = LocalLibraryIds.current

    /**
     * 「已缓存」列的兜底元数据。那一列的书可能**从没进过详情页**（从列表页的 ⬇ 直接
     * 入队下载），`albums` 表里就没有它那一行，收藏时要顺手把下载表里的元数据补上，
     * 否则 `observeFavorites()` 的内连接会把它整个丢掉。
     *
     * 历史列一行都不用补：那一列本来就是 `browse_history JOIN albums` 的内连接，
     * 能出现在列表里就说明行在。
     */
    fun placeholdersOf(aids: List<Long>): List<AlbumEntity> {
        if (tabPager.index == SHELF_HISTORY_TAB) {
            val byAid = history.associateBy { it.album.aid }
            return aids.mapNotNull { byAid[it]?.album }
        }
        if (tabPager.index != SHELF_CACHED_TAB) return emptyList()
        val byAid = cachedShown.associateBy { it.download.aid }
        return aids.mapNotNull { aid ->
            // 分类只有 `DoneRow` 有（`downloads` 表里没有这一列），而且可能为空；
            // 作者彻底没有 —— 靠 `insertAlbums` 的「只增不改」保住库里已有的那份。
            byAid[aid]?.let { row ->
                row.download.toAlbumEntity().copy(
                    category = row.category.orEmpty(),
                    hasMtr = row.hasMtr,
                    hasMcolor = row.hasMcolor,
                )
            }
        }
    }

    /**
     * 收藏完的提示语。**按这次真的改了什么分岔** —— 选的全都已经在收藏里时，
     * 报一句「已收藏 N 本」是假话（一本都没新收进来）。
     */
    fun favoriteNotice(aids: List<Long>, groupCount: Int): String {
        val added = aids.count { it !in libraryIds.favorites }
        return when {
            added == 0 && groupCount == 0 -> "这 ${aids.size} 本已经在收藏里了"
            added == 0 -> "已加入 $groupCount 个分组（这 ${aids.size} 本原本就在收藏里）"
            groupCount == 0 -> "已收藏 $added 本"
            else -> "已收藏 $added 本，并加入 $groupCount 个分组"
        }
    }

    Column(modifier.fillMaxSize()) {
        // 与首页顶栏保持逐像素一致的槽位高度与边距，切 tab 时顶部玻璃胶囊不跳动。
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Sizes.TouchTarget)
                .padding(top = Spacing.sm, start = Spacing.lg, end = Spacing.lg, bottom = Spacing.xs),
            contentAlignment = if (tabletLayout) Alignment.CenterStart else Alignment.Center,
        ) {
            AppTabRow(
                labels = SHELF_TABS,
                selectedIndex = tabPager.index,
                onSelect = tabPager::select,
            )
        }

        // 收藏 tab：顶部一条**常驻的**分组条（左边 ⌕ + 横向滚动的胶囊 + 右边视图切换）。
        // 换分组是这个页面最高频的动作，收进弹层要多走两步并吃一次全屏遮罩。
        //
        // 各列各自三种形态，占的是同一个位置：平时 / 搜索中 / 多选中。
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
                placeholder = "搜索标题或 #编号",
            )

            // 三列共用**同一个工具栏**。收藏列只是多一个分组筛选 chip ——
            // 它打开的就是原来那个 `⌕` 的弹层（点一行 = 切到那个分组并关闭）。
            //
            // ⚠️ 这里曾经是一条**常驻的横向胶囊条**（`FavoriteGroupBar`），
            // 理由是「换分组是这一页最高频的动作，收进弹层要多走两步」。
            // 2026-09-21 去掉了：它是全 App 最后一个自绘工具栏，
            // 而且分组胶囊条的可横滑特性和页面内 tab 的横滑手势在同一个方向上。
            // 分组多的时候，一条纵向可搜索的列表（弹层）比横着滚七屏更好找。
            //
            // **列表空的时候不摆动作**（`showActions = false`，同「下载」页队列为空时
            // 整个浮起舱不出现）：没有东西可搜、可选、可切视图。
            //
            // ⚠️ 但「收藏」列的空列表上**留着分组 chip** —— 它显示的是当前取值而不是动作，
            // 而且是空分组**唯一的出口**：撤掉它，用户在某个空分组里就再也回不到「全部」了
            // （空态文案还写着「这个分组还没有作品」，纯死路）。
            //
            // 另外两列没有 chip 可留，空的时候**整条工具栏撤掉** —— 否则会剩一条
            // 48dp + 上下 8dp 的空白横带。
            // ⚠️ 「标签」列不摆工具条：它没有作品可筛 / 可选，也没有视图切换；
            // 那三枚键在这里全是死动作。计数与说明写在列内（`TagShelfTab`）。
            tabPager.index == SHELF_TAGS_TAB -> Unit

            else -> if (hasItems || tabPager.index == SHELF_FAVORITES_TAB ||
                // ⚠️ 时间分档正在生效时工具栏必须留着 —— 那枚 chip 是它的**唯一出口**
                tabPager.index == SHELF_HISTORY_TAB && historyTime != HistoryTimeFilter.ALL
            ) {
                ListToolbar(
                    viewMode = viewMode,
                    onViewModeChange = viewModel::setViewMode,
                    // 左边那枚取值 chip：收藏列是分组，浏览记录列是时间分档。
                    // **每列各只有一个可筛的维度**（第三列没有），所以同一个位置、
                    // 同一个控件，点开也都是「一列行 + 行尾对勾」的同一种弹层。
                    filters = when (tabPager.index) {
                        // 高亮只用来标「筛选正在生效」——「全部」是不筛，落地条件，不高亮
                        SHELF_FAVORITES_TAB -> listOf(
                            ToolbarFilter(
                                label = currentGroupLabel,
                                active = filter != GroupFilter.All,
                                onClick = { groupSheetOpen = true },
                            ),
                        )

                        SHELF_HISTORY_TAB -> listOf(
                            ToolbarFilter(
                                label = historyTime.label,
                                active = historyTime != HistoryTimeFilter.ALL,
                                onClick = { timeSheetOpen = true },
                            ),
                        )

                        else -> emptyList()
                    },
                    onSearchClick = { searching = true },
                    onSelectClick = { selecting = true },
                    // 同步键：本地模式仅在「收藏」列（WebDAV）；官方模式在「收藏」与「浏览记录」列均可用
                    action = when {
                        tabPager.index == SHELF_FAVORITES_TAB -> ToolbarAction(
                            icon = Icons.Filled.CloudSync,
                            contentDescription = if (isOfficial) "同步官方收藏" else "立即备份到 WebDAV",
                            busy = syncBusy,
                            onClick = startSync,
                        )
                        isOfficial && tabPager.index == SHELF_HISTORY_TAB -> ToolbarAction(
                            icon = Icons.Filled.CloudSync,
                            contentDescription = "同步官方浏览记录",
                            busy = syncBusy,
                            onClick = startSync,
                        )
                        else -> null
                    },
                    showActions = hasItems || (isOfficial && (tabPager.index == SHELF_FAVORITES_TAB || tabPager.index == SHELF_HISTORY_TAB)),
                )
            }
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
                    SHELF_FAVORITES_TAB -> ShelfTab(
                        rows = favoritesShown,
                        imgDomains = imgDomains,
                        viewMode = viewMode,
                        // 搜不到时不要说「还没有收藏」—— 那句会让用户以为收藏丢了
                        empty = {
                            when {
                                isOfficial && !isLoggedIn -> EmptyBox(
                                    icon = Icons.Filled.CloudSync,
                                    title = "登录官方账号",
                                    description = "当前为官方书架模式，登录后即可同步收藏与分类。",
                                    action = {
                                        PrimaryButton(onClick = { showLoginDialog = true }) {
                                            Text("去登录")
                                        }
                                    },
                                )

                                query.isNotBlank() -> NoMatchBox()

                                filter is GroupFilter.In -> EmptyBox(
                                    icon = Icons.Outlined.FolderOff,
                                    title = "这个分组还是空的",
                                    description = "长按收藏里的作品可以把它加进来。",
                                )

                                filter is GroupFilter.Ungrouped -> EmptyBox(
                                    icon = Icons.Outlined.FolderOff,
                                    title = "没有未归类的作品",
                                    description = "每一本收藏都已经在某个分组里了。",
                                )

                                else -> EmptyBox(
                                    icon = Icons.Filled.FavoriteBorder,
                                    title = "还没有收藏",
                                    description = if (isOfficial) "在作品详情页点 ♥ 或点击右上角同步官方收藏。" else "在作品详情页点 ♥ 就加进来了。",
                                    action = {
                                        if (isOfficial) {
                                            PrimaryButton(onClick = { viewModel.syncOfficialFavorites() }) {
                                                Text("同步官方收藏")
                                            }
                                        } else {
                                            GoHomeButton(goHome)
                                        }
                                    },
                                )
                            }
                        },
                        onClick = { id -> if (selecting) toggleSelect(id) else openShelfItem(id) },
                        selectedOf = { brief ->
                            if (selecting) brief.id in effectiveSelected else null
                        },
                        menuActions = AlbumMenuActions(
                            onOpenDetail = { onOpenDetail(it.id) },
                            onManageGroups = { groupTarget = it },
                            onRemoveFavorite = viewModel::removeFavorite,
                            onAddDownload = viewModel::addToQueue,
                        ),
                        showFavoriteBadge = false,
                        // 收藏列显示收藏日期
                        dateOf = { row -> row.addedAt?.let(::formatDate) },
                        // 收藏列独有的：网格在封面左下角标出分组，列表在右栏中段胶囊显示分组
                        groupOf = groupNameOf,
                        // 换筛选 = 换条件，两个滚动 state 必须重建（见 ShelfTab 里的说明）
                        scrollKey = filter,
                    )

                    SHELF_HISTORY_TAB -> ShelfTab(
                        rows = historyShown,
                        imgDomains = imgDomains,
                        viewMode = viewMode,
                        // 搜不到时说「没有匹配的作品」，**不能**沿用「还没有浏览记录」——
                        // 那句会让用户以为记录被清空了
                        empty = {
                            when {
                                isOfficial && !isLoggedIn -> EmptyBox(
                                    icon = Icons.Filled.CloudSync,
                                    title = "登录官方账号",
                                    description = "当前为官方书架模式，登录后即可查看官方浏览记录。",
                                    action = {
                                        PrimaryButton(onClick = { showLoginDialog = true }) {
                                            Text("去登录")
                                        }
                                    },
                                )

                                query.isNotBlank() -> NoMatchBox()

                                history.isNotEmpty() -> EmptyBox(
                                    icon = Icons.Outlined.HourglassEmpty,
                                    title = "这段时间没有记录",
                                    description = "换一个时间范围看看。",
                                )

                                else -> EmptyBox(
                                    icon = Icons.Outlined.History,
                                    title = "还没有浏览记录",
                                    description = if (isOfficial) "看过的作品会同步到官方账号，也可手动拉取。" else "看过的作品会自动出现在这里。",
                                    action = {
                                        if (isOfficial) {
                                            PrimaryButton(onClick = { viewModel.syncOfficialHistory() }) {
                                                Text("同步浏览记录")
                                            }
                                        } else {
                                            GoHomeButton(goHome)
                                        }
                                    },
                                )
                            }
                        },
                        // 多选态下点一下是**勾选**，不是接着读
                        onClick = { id -> if (selecting) toggleSelect(id) else openShelfItem(id) },
                        selectedOf = { brief ->
                            if (selecting) brief.id in effectiveSelected else null
                        },
                        menuActions = AlbumMenuActions(
                            onOpenDetail = { onOpenDetail(it.id) },
                            onAddFavorite = viewModel::addFavorite,
                            onRemoveFavorite = viewModel::removeFavorite,
                            onAddDownload = viewModel::addToQueue,
                        ),
                        // 浏览记录列显示最后一次查看日期（与排序字段 lastSeenAt 同源）
                        dateOf = { row -> row.lastSeenAt?.let(::formatDate) },
                        // 换时间档 = 换条件，和收藏列换分组同理：两个滚动 state 必须重建
                        scrollKey = historyTime,
                    )

                    SHELF_CACHED_TAB -> CachedTab(
                        groups = cachedGroups,
                        imgDomains = imgDomains,
                        viewMode = viewMode,
                        empty = {
                            if (query.isNotBlank()) {
                                NoMatchBox()
                            } else {
                                EmptyBox(
                                    icon = Icons.Outlined.DownloadDone,
                                    title = "还没有下载完成的内容",
                                    description = "在「下载」页把书下完，这里断网也能读。",
                                    action = { GoHomeButton(goHome) },
                                )
                            }
                        },
                        onRead = { row -> onContinueReading(row.download.aid) },
                        onReadChapter = { aid, sid -> onReadChapter(aid, sid, true) },
                        onToggleSelect = ::toggleSelect,
                        selectedOf = { key -> if (selecting) key in effectiveSelected else null },
                        onRequestDelete = { aids, isChapter ->
                            pendingDelete = PendingDelete(
                                kind = DeleteKind.CACHED,
                                aids = aids,
                                displayCount = if (isChapter) 1 else 1,
                                isChapter = isChapter,
                            )
                        },
                        onOpenDetail = onOpenDetail,
                    )

                    SHELF_TAGS_TAB -> TagShelfTab(
                        tags = favoriteTags,
                        groups = tagGroups,
                        active = tabPager.index == SHELF_TAGS_TAB,
                        onSearch = onTagSearch,
                        onRemove = viewModel::removeFavoriteTag,
                        onRemoveTags = viewModel::removeFavoriteTags,
                        onAssign = viewModel::assignTagGroup,
                        onAddTag = viewModel::addFavoriteTag,
                        onCreateGroup = viewModel::createTagGroup,
                        onRenameGroup = viewModel::renameTagGroup,
                        onDeleteGroup = viewModel::deleteTagGroup,
                        onBackup = startWebdavSync,
                        backupBusy = webdavSyncBusy,
                    )
                }
            }

            // 批量操作簇：浮在**列表右下角**（同下载页那个浮起舱），只在多选态出现。
            //
            // ⚠️ **从上到下 = 参数顺序**：破坏性的放最上（离拇指最远），
            // 主动作放最下（贴着拇指）。见 `SelectionActionCluster`。
            //
            // ⚠️ 一簇全是图标、没有文字，所以**每个动作的范围只由确认框交代** ——
            // 「移出分组」与「取消全部收藏」的差别现在全在对话框里，那几句正文别删。
            if (selecting && tabPager.index != SHELF_TAGS_TAB) {
                val anySelected = effectiveSelected.isNotEmpty()
                SelectionActionCluster(modifier = Modifier.align(Alignment.BottomEnd)) {
                    val kind = when (tabPager.index) {
                        SHELF_FAVORITES_TAB -> DeleteKind.UNFAVORITE
                        SHELF_CACHED_TAB -> DeleteKind.CACHED
                        else -> DeleteKind.HISTORY
                    }

                    // 最上一枚是「减」那个：收藏列是取消收藏，另两列是删除本机文件 /
                    // 删浏览记录。
                    //
                    // ⚠️ 取消收藏**不能用 ♡（空心心）**：浏览记录 / 已缓存那两列的
                    // 「加入收藏」是 ♥，同一族字形在两个列里一加一减，没有文字兜底
                    // 就是自相矛盾。空心/实心那对约定属于 `FavoriteToggle` 那种
                    // **同一个开关的两种状态**，而这里和 ♥ 是**两个不同的动作**。
                    // 断心一眼就是「去掉收藏」，和 ♥ 不会认错。
                    if (kind == DeleteKind.UNFAVORITE) {
                        SelectionIconAction(
                            icon = Icons.Filled.HeartBroken,
                            // 无障碍读到的就是这句，范围要写全（条上没有文字了）
                            contentDescription = "取消全部收藏",
                            onClick = {
                                pendingDelete = PendingDelete(kind, effectiveSelected.toList())
                            },
                            enabled = anySelected,
                        )
                    } else {
                        SelectionIconAction(
                            icon = Icons.Outlined.DeleteOutline,
                            contentDescription = "删除",
                            onClick = {
                                val keys = effectiveSelected.toList()
                                val targetAids = if (kind == DeleteKind.CACHED) {
                                    cachedGroups.expandKeys(keys) { it.download.aid }
                                } else {
                                    keys
                                }
                                pendingDelete = PendingDelete(
                                    kind = kind,
                                    aids = targetAids,
                                    displayCount = keys.size,
                                )
                            },
                            enabled = anySelected,
                        )
                    }

                    // 「移出分组」只在**选中了具体分组**时才有意义 —— 「全部」是不筛，
                    // 「未分组」里本来就没有可移出的分组，摆一个点了没用的项是假的。
                    if (tabPager.index == SHELF_FAVORITES_TAB && inGroup) {
                        SelectionIconAction(
                            icon = Icons.Outlined.RemoveCircleOutline,
                            contentDescription = "移出分组",
                            onClick = {
                                pendingDelete = PendingDelete(
                                    kind = DeleteKind.REMOVE_FROM_GROUP,
                                    aids = effectiveSelected.toList(),
                                )
                            },
                            enabled = anySelected,
                        )
                    }

                    // 归组在最下：它是这一簇里**唯一那个「增」的动作**，也是最省力的位置。
                    // 收藏列是「加入分组」（收藏本身不动），另外两列是「加入收藏」——
                    // 那两列的网格视图连行内按钮都没有，这是那里唯一的收藏入口。
                    if (tabPager.index == SHELF_FAVORITES_TAB) {
                        SelectionIconAction(
                            icon = Icons.AutoMirrored.Outlined.PlaylistAdd,
                            contentDescription = "加入分组",
                            onClick = {
                                pendingGroups = PendingGroups(effectiveSelected.toList(), false)
                            },
                            enabled = anySelected,
                            emphasized = true,
                        )
                    } else {
                        SelectionIconAction(
                            // 实心画的是点下去之后的样子
                            icon = Icons.Filled.Favorite,
                            contentDescription = "加入收藏",
                            onClick = {
                                pendingGroups = PendingGroups(effectiveSelected.toList(), true)
                            },
                            enabled = anySelected,
                            emphasized = true,
                        )
                    }
                }
            }
        }
    }

    pendingDelete?.let { pending ->
        val count = pending.displayCount
        val groupName = groups.firstOrNull { it.filter == filter }?.name.orEmpty()
        val filteredGroupId = (filter as? GroupFilter.In)?.groupId

        AppDialog(
            onDismissRequest = { pendingDelete = null },
            title = if (pending.isChapter) "删除这一话下载？" else pending.kind.title(count),
            confirmText = pending.kind.confirmLabel(),
            destructive = true,
            onConfirm = {
                val aids = pending.aids
                val kind = pending.kind
                val isChapter = pending.isChapter
                pendingDelete = null
                exitSelection()
                when (kind) {
                    DeleteKind.CACHED -> {
                        viewModel.deleteDownloads(aids)
                        notify(
                            if (isChapter) "已删除这一话的本地文件"
                            else "已删除 $count 本的本地文件",
                        )
                    }

                    DeleteKind.HISTORY -> {
                        viewModel.forgetHistory(aids)
                        notify("已从浏览记录删除 ${aids.size} 本")
                    }

                    DeleteKind.REMOVE_FROM_GROUP -> filteredGroupId?.let {
                        viewModel.removeFromGroup(it, aids, groupName)
                    }

                    DeleteKind.UNFAVORITE -> {
                        viewModel.unfavorite(aids)
                    }
                }
            },
            dismissText = "取消",
            onDismiss = { pendingDelete = null },
        ) {
            Text(
                text = when (pending.kind) {
                    DeleteKind.CACHED -> if (pending.isChapter) {
                        "将删除这一话本机全部页图，删后需重新下载。"
                    } else {
                        "将删除这 $count 本本机全部页图，删后需重新下载。"
                    }

                    DeleteKind.HISTORY ->
                        if (isOfficial) "将从官方账号的浏览记录中删除这 $count 本。"
                        else "将删除这 $count 本的浏览记录与阅读进度。"

                    DeleteKind.REMOVE_FROM_GROUP ->
                        if (isOfficial) "将这 $count 本从「$groupName」移回未分组，收藏本身不受影响。"
                        else "将这 $count 本移出「$groupName」，收藏与其他分组不受影响。"

                    DeleteKind.UNFAVORITE ->
                        if (isOfficial) "将从官方账号取消这 $count 本的收藏。"
                        else "将取消这 $count 本的收藏并从所有分组移除。"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    // 批量归组 / 批量收藏。「加入收藏」是**非破坏性动作，不弹二次确认**
    // （同 `AlbumUserActions` 那三个动作的约定），直接开分组弹层，保存即落库 + 发提示。
    pendingGroups?.let { pending ->
        val aids = pending.aids
        FavoriteGroupPickerSheet(
            groups = groups,
            checked = emptySet(),
            intent = if (pending.addFavorites) {
                GroupPickerIntent.BatchFavorite(aids.size)
            } else {
                GroupPickerIntent.BatchGroup(aids.size)
            },
            singleChoice = isOfficial,
            defaultGroupId = defaultGroupId,
            lastPickedGroupId = lastPickedGroupId,
            onDismiss = { pendingGroups = null },
            onConfirm = { ids, newNames ->
                // ⚠️ **先关窗再落库**：`ModalBottomSheet` 是独立 window，它还在的时候
                // 发出去的提示条会被整块盖住，要等它退出动画走完才看得见。
                pendingGroups = null
                val groupCount = ids.size + newNames.size
                viewModel.addFavorites(
                    aids = aids,
                    albums = placeholdersOf(aids),
                    ids = ids,
                    newNames = newNames,
                    successMessage = when {
                        pending.addFavorites -> favoriteNotice(aids, groupCount)
                        groupCount == 0 -> "没有选择分组"
                        else -> "已加入 $groupCount 个分组"
                    },
                )
                // 操作完退出多选态：列表已经变了，留着一堆勾选没有意义
                exitSelection()
            },
        )
    }

    // ⚠️ 这个弹层里的新建 / 重命名 / 解散分组**刻意不发提示**，两个理由缺一不可：
    //   ① 弹层里的分组列表当场就变了，本身就是可见反馈；
    //   ② `ModalBottomSheet` 是**独立 window**（material3 那边走 `ComponentDialog`），
    //      压在主 window 之上 —— 挂在 `AppNavHost` 的提示条会被它整块盖住，发了也看不见。
    if (groupSheetOpen) {
        FavoriteGroupSheet(
            groups = groups,
            selected = filter,
            onDismiss = { groupSheetOpen = false },
            onSelect = { selected ->
                viewModel.selectGroup(selected)
                groupSheetOpen = false
            },
            onCreate = viewModel::createGroup,
            onRename = viewModel::renameGroup,
            onDelete = viewModel::deleteGroup,
        )
    }

    if (timeSheetOpen) {
        HistoryTimeSheet(
            // 喂**未筛过**的那份：弹层里每一档后面的数字是「按这个档能筛出多少条」，
            // 拿当前已筛的结果去算，除了当前那一档以外全是 0。
            rows = history,
            selected = historyTime,
            onSelect = viewModel::selectHistoryTime,
            onDismiss = { timeSheetOpen = false },
        )
    }

    groupTarget?.let { album ->
        FavoriteGroupPickerSheet(
            groups = groups,
            checked = memberships[album.id].orEmpty(),
            // 「收藏」tab 里的每一行都是收藏过的 —— 这里不能为了好看撒谎
            intent = GroupPickerIntent.Single(favorited = true),
            singleChoice = isOfficial,
            defaultGroupId = defaultGroupId,
            lastPickedGroupId = lastPickedGroupId,
            onDismiss = { groupTarget = null },
            onConfirm = { ids, newNames ->
                // 先关窗再落库 —— 同上面批量那条路径（提示条压在 sheet 下面看不见）
                groupTarget = null
                viewModel.setGroups(album.id, ids, newNames)
            },
        )
    }

    if (shelfVisible && showLoginDialog) {
        AccountLoginDialog(
            viewModel = settingsViewModel,
            onDismiss = { showLoginDialog = false },
        )
    }

    // ---- WebDAV 同步的三个弹窗（与设置页共用同一套文案与确认框） ----
    if (shelfVisible) {
        if (syncGuideOpen) {
            AppDialog(
                onDismissRequest = { syncGuideOpen = false },
                title = "还没配置 WebDAV",
                confirmText = "去配置",
                onConfirm = {
                    syncGuideOpen = false
                    onOpenWebdavSettings()
                },
                dismissText = "取消",
                onDismiss = { syncGuideOpen = false },
            ) {
                Text(
                    text = webdavSyncHint(webdavSettings)
                        ?: "先在「设置 → 书架与同步」里完成配置。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        backupPreview?.let { preview ->
            BackupOverwriteDialog(
                preview = preview,
                busy = webdavRunning != null,
                onConfirm = settingsViewModel::confirmBackup,
                onDismiss = settingsViewModel::dismissBackupPreview,
            )
        }

        webdavNotice?.let { text ->
            AppDialog(
                onDismissRequest = settingsViewModel::consumeWebdavNotice,
                title = "WebDAV 备份",
                confirmText = "知道了",
                onConfirm = settingsViewModel::consumeWebdavNotice,
                dismissText = null,
                onDismiss = null,
            ) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ShelfTab(
    rows: List<ShelfRow>,
    imgDomains: List<String>,
    viewMode: AlbumViewMode,
    /** 一条都没有时给谁看。三列的空态图形和文案都不一样，整块由调用方给。 */
    empty: @Composable () -> Unit,
    onClick: (Long) -> Unit,
    /** 长按菜单动作，列表视图与网格视图共用。 */
    menuActions: AlbumMenuActions? = null,
    scrollKey: Any? = null,
    showFavoriteBadge: Boolean = true,
    /** 行右下角显示的日期字符串（如 2026-09-17）。 */
    dateOf: (ShelfRow) -> String? = { null },
    /** 这一本归属的收藏分组名（仅「收藏」列「全部」视图有值）。 */
    groupOf: (AlbumBrief) -> String? = { null },
    selectedOf: (AlbumBrief) -> Boolean? = { null },
) {
    // 两个 state 必须在任何提前返回之前，换 viewMode 时用来近似保持位置。
    val gridState = rememberSaveable(scrollKey, saver = LazyGridState.Saver) { LazyGridState() }
    val listState = rememberSaveable(scrollKey, saver = LazyListState.Saver) { LazyListState() }
    LaunchedEffect(viewMode) {
        when (viewMode) {
            AlbumViewMode.LIST -> listState.requestScrollToItem(gridState.firstVisibleItemIndex)
            AlbumViewMode.GRID -> gridState.requestScrollToItem(listState.firstVisibleItemIndex)
        }
    }

    if (rows.isEmpty()) {
        empty()
        return
    }

    val rowByAid = remember(rows) { rows.associateBy { it.album.aid } }

    val progressBarOf: (AlbumBrief) -> Float? = { brief ->
        rowByAid[brief.id]
            ?.takeIf { it.hasProgress }
            ?.let { row ->
                if (row.album.isSeries) {
                    seriesReadProgress(
                        chapterIdx = row.seriesChapterIdx ?: 0,
                        chapterPageIndex = row.seriesPageIndex,
                        chapterPageCount = row.seriesPageCount,
                        totalChapters = row.album.pages,
                    )
                } else {
                    val total = row.pageCount ?: row.album.pages
                    if (total <= 0) null else ((row.pageIndex ?: 0) + 1).toFloat() / total
                }
            }
    }

    val albums = remember(rows) { rows.map { it.album.toBrief() } }

    val metaOf: (AlbumBrief) -> AlbumRowMeta? = { brief ->
        rowByAid[brief.id]?.let { row ->
            shelfRowMeta(
                row = row,
                groupLabel = groupOf(brief),
                date = dateOf(row),
            )
        }
    }

    if (viewMode == AlbumViewMode.LIST) {
        AlbumList(
            albums = albums,
            imgDomains = imgDomains,
            onAlbumClick = { onClick(it.id) },
            state = listState,
            metaOf = metaOf,
            progressOf = progressBarOf,
            showFavoriteBadge = showFavoriteBadge,
            selectedOf = selectedOf,
            menuActions = menuActions,
            clickMorph = false,
        )
    } else {
        AlbumGrid(
            albums = albums,
            imgDomains = imgDomains,
            onAlbumClick = { onClick(it.id) },
            state = gridState,
            progressOf = progressBarOf,
            groupOf = groupOf,
            subtitleOf = { brief -> rowByAid[brief.id]?.let(::shelfGridSubtitle) },
            showFavoriteBadge = showFavoriteBadge,
            selectedOf = selectedOf,
            menuActions = menuActions,
            clickMorph = false,
        )
    }
}

/** 书架网格卡片的标题下方副信息：合集有阅读进度时展示读到第几话，其余返回 null 不占位。 */
internal fun shelfGridSubtitle(row: ShelfRow): String? {
    if (!row.album.isSeries) return null
    val idx = row.seriesChapterIdx?.takeIf { it > 0 } ?: return null
    return if (row.album.pages > 0) "读到第 $idx/${row.album.pages} 话" else "读到第 $idx 话"
}

/**
 * 书架列表行的结构化元信息：
 * - 中段胶囊：类别、所属分组（收藏列全部视图）、合集连载状态
 * - 左下指标：阅读进度（或总页数/话数）
 * - 右下日期：收藏日期或最近浏览日期
 */
internal fun shelfRowMeta(
    row: ShelfRow,
    groupLabel: String?,
    date: String?,
): AlbumRowMeta {
    val tags = listOfNotNull(
        RowTag(row.album.category.ifBlank { "未分类" }),
        groupLabel?.takeIf { it.isNotBlank() }?.let { RowTag(it, RowTagIcon.FOLDER) },
        seriesStatusLabel(row.album.seriesStatus).takeIf { row.album.isSeries }?.let { RowTag(it) },
    )

    val primaryMetric = if (row.album.isSeries) {
        val idx = row.seriesChapterIdx?.takeIf { it > 0 }
        when {
            idx != null && row.album.pages > 0 ->
                RowMetric(RowMetricIcon.PROGRESS, "第 $idx/${row.album.pages} 话")

            idx != null ->
                RowMetric(RowMetricIcon.PROGRESS, "第 $idx 话")

            else ->
                pagesLabel(row.album.pages, true)?.let { RowMetric(RowMetricIcon.SERIES, it) }
        }
    } else {
        val total = row.pageCount ?: row.album.pages
        if (row.hasProgress) {
            RowMetric(RowMetricIcon.PROGRESS, "${(row.pageIndex ?: 0) + 1}/$total")
        } else {
            total.takeIf { it > 0 }?.let { RowMetric(RowMetricIcon.PAGES, "${it}P") }
        }
    }

    return AlbumRowMeta(
        tags = tags,
        metrics = listOfNotNull(primaryMetric),
        date = date?.takeIf { it.isNotBlank() },
    )
}

/**
 * 搜不到时的空态。三列共用，**编号格式不对也落在这里** —— 不为它单开一个页面。
 *
 * ⚠️ 文案必须区别于「还没有…」那一套：搜索命中 0 时说「还没有收藏」会让用户
 * 以为收藏丢了。
 *
 * ⚠️ 说明那句要同时管住两种输入：「换个关键词」管标题，「用 #编号 精确查找」管
 * 编号打错或书架里确实没有。两个入口共用一句话，所以两边都得点到。
 */
@Composable
private fun NoMatchBox() = EmptyBox(
    icon = Icons.Outlined.SearchOff,
    title = "没有匹配的作品",
    description = "换个关键词，或用 #编号（如 #385414）精确查找。",
)

/** 空态里那颗唯一的引导按钮。三处共用 —— 文案改一处，三处跟着变。 */
@Composable
private fun GoHomeButton(onGoHome: () -> Unit) {
    PrimaryButton(onClick = onGoHome) { Text("去首页逛逛") }
}
