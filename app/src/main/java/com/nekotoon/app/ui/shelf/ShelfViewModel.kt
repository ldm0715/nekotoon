package com.nekotoon.app.ui.shelf

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.data.db.DownloadVersion
import com.nekotoon.app.data.db.AlbumEntity
import com.nekotoon.app.data.db.DoneRow
import com.nekotoon.app.data.db.FavoriteTagEntity
import com.nekotoon.app.data.db.FavoriteTagGroupEntity
import com.nekotoon.app.data.db.ShelfRow
import com.nekotoon.app.data.prefs.AlbumViewMode
import com.nekotoon.app.data.prefs.ShelfMode
import com.nekotoon.app.data.repo.AccountState
import com.nekotoon.app.data.repo.FavoriteGroupItem
import com.nekotoon.app.data.repo.GroupFilter
import com.nekotoon.app.data.repo.LibraryRepo
import com.nekotoon.app.data.repo.OfficialSyncState
import com.nekotoon.app.data.repo.ShelfCoordinator
import com.nekotoon.app.data.repo.buildGroupItems
import com.nekotoon.app.data.repo.favoritesInFilter
import com.nekotoon.app.di.AppContainer
import com.nekotoon.app.ui.common.addAlbumToQueue
import com.nekotoon.app.ui.common.addAlbumFavorite
import com.nekotoon.app.ui.common.launchFavoriteAction
import com.nekotoon.app.ui.common.removeAlbumFavorite
import com.nekotoon.app.ui.common.toUiError
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 一次「切到书架某一列」的请求，见 [ShelfViewModel.tabRequest]。
 *
 * [id] 单调递增 —— 消费端拿它当 `LaunchedEffect` 的 key，同 `ReaderViewModel.SeekRequest`。
 * 只有下标而 id 不变的话，连着两次跳到同一列会被 `StateFlow` 的相等性去重吞掉。
 */
data class ShelfTabRequest(val id: Long, val index: Int)

class ShelfViewModel(private val container: AppContainer) : ViewModel() {

    private val library: LibraryRepo = container.libraryRepo
    private val shelf: ShelfCoordinator = container.shelfCoordinator

    val shelfMode: StateFlow<ShelfMode> = shelf.mode
        .stateIn(viewModelScope, SharingStarted.Eagerly, ShelfMode.LOCAL)

    val defaultGroupId: StateFlow<Long> = shelf.observeDefaultGroupId()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    val lastPickedGroupId: StateFlow<Long> = shelf.observeLastGroupId()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    val account: StateFlow<AccountState> = container.accountRepo.state

    val officialSyncState: StateFlow<OfficialSyncState> = shelf.officialSyncState

    private val _notice = MutableSharedFlow<String>(
        extraBufferCapacity = 2,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val notice: SharedFlow<String> = _notice.asSharedFlow()

    val allFavorites: StateFlow<List<ShelfRow>> = shelf.observeFavorites()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val history: StateFlow<List<ShelfRow>> = shelf.observeHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val cached: StateFlow<List<DoneRow>> = container.downloadRepo.observeDone()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** aid → 所属分组。筛选和长按弹层的预勾选都读这一份。 */
    val memberships: StateFlow<Map<Long, Set<Long>>> = shelf.observeMemberships()
        .map { rows -> rows.groupBy({ it.aid }, { it.groupId }).mapValues { (_, v) -> v.toSet() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** 「标签」列：全局收藏的标签行（含分组归属），按收藏时间倒序（DAO 已经排好）。 */
    val favoriteTags: StateFlow<List<FavoriteTagEntity>> = library.observeTagRows()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** 标签分组，按创建时间升序。 */
    val tagGroups: StateFlow<List<FavoriteTagGroupEntity>> = library.observeTagGroups()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * 一次「切到书架某一列」的外部请求。由下载页那枚「已缓存」投递（见 `LocalGoCached`）。
     *
     * 形态与 `ReaderViewModel.SeekRequest` 同源（`StateFlow<Request?>` + 单调递增 `id`），
     * 但**多了一步消费**，这一点和它不同：`SeekRequest` 重放无害（新阅读器的起始页恰好就是它，
     * 等于空操作），而这条**没有那个性质** —— 用户到了已缓存之后手滑回「收藏」，
     * 此时转屏 / Activity 重建会让 `LaunchedEffect` 重放，把他从收藏又拽回已缓存。
     *
     * 放 ViewModel 而不是 `remember`：VM 重建即请求消失，冷启动与重建两种重放一起解决。
     *
     * ⚠️ 依赖 `AppNavHost` 顶层那个 `viewModel(...)` 与本页拿到的是**同一个实例**
     * （`LocalViewModelStoreOwner` 是 Activity、按类名做 key，同 `Routes.DOWNLOADS_PAGE`
     * 那条注释记的契约）。这条断了，症状是「按钮点了没反应」。
     */
    private var tabRequestId = 0L
    private val _tabRequest = MutableStateFlow<ShelfTabRequest?>(null)
    val tabRequest: StateFlow<ShelfTabRequest?> = _tabRequest.asStateFlow()

    fun requestTab(index: Int) {
        _tabRequest.value = ShelfTabRequest(++tabRequestId, index)
    }

    fun consumeTabRequest() {
        _tabRequest.value = null
    }

    /** 弹层的行，已含合成的「全部」与「未分组」。 */
    val groups: StateFlow<List<FavoriteGroupItem>> =
        combine(shelf.observeGroups(), memberships, allFavorites) { groups, member, favs ->
            buildGroupItems(groups, member, favs.mapTo(HashSet(favs.size)) { it.album.aid })
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * 当前筛选取值，见 `GroupFilter`。
     *
     * ⚠️ **刻意不持久化** —— 每次进书架、每次切 tab 回来都是从「全部」开始。
     * （视图模式是另一回事，那个进 DataStore，见 [viewMode]。）
     */
    private val _filter = MutableStateFlow<GroupFilter>(GroupFilter.All)
    val filter: StateFlow<GroupFilter> = _filter.asStateFlow()

    /**
     * ⚠️ 用 `combine` 而不是 `flatMapLatest`：换筛选只是换一个谓词，
     * 不重新订阅查询，也就不会先闪一帧上一组的列表。
     * 上游三条 Room 查询仍然是 `WhileSubscribed`，`Eagerly` 的代价没有被引进来。
     */
    val favorites: StateFlow<List<ShelfRow>> =
        combine(allFavorites, memberships, _filter) { rows, member, filter ->
            favoritesInFilter(rows, member, filter)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * 收藏 / 浏览记录 / 已缓存共用**一个**设置 —— 三个 tab 在同一个页面里。
     * 「已缓存」早期不参与（那一列当时只有一排文字按钮、网格装不下），
     * 现在它和另外两列是同一套行 / 卡片了，见 `CachedTab`。
     *
     * ⚠️ 不调 `pager.refresh()` 之类 —— 视图模式是纯展示态。
     * `Eagerly` 是有意的取舍 —— 代价与「为什么不改 `WhileSubscribed`」
     * 见 `BrowseViewModel.viewMode` 上那段说明（注意这条和上面 [favorites] 那条
     * 用的是同一个枚举值、但理由不同，别混）。
     */
    val viewMode: StateFlow<AlbumViewMode> = container.settings.shelfViewMode
        .stateIn(viewModelScope, SharingStarted.Eagerly, AlbumViewMode.GRID)

    fun setViewMode(mode: AlbumViewMode) {
        viewModelScope.launch { container.settings.setShelfViewMode(mode) }
    }

    fun selectGroup(filter: GroupFilter) {
        _filter.value = filter
    }

    /**
     * 「浏览记录」的时间分档，见 `HistoryTimeFilter`。
     *
     * 和 [_filter] 是**同一个位置上的同一类东西**（工具条左边那枚取值 chip 的取值），
     * 所以它放在这里、也照抄那条约定：**刻意不持久化**，每次进书架都从「全部时间」开始。
     *
     * ⚠️ 它**不是** [_filter] 的兄弟，别合并：两者作用在**不同的列**上
     * （分组只筛收藏，时间只筛浏览记录），各自只有一个 tab 读。
     */
    private val _historyTime = MutableStateFlow(HistoryTimeFilter.ALL)
    val historyTime: StateFlow<HistoryTimeFilter> = _historyTime.asStateFlow()

    fun selectHistoryTime(time: HistoryTimeFilter) {
        _historyTime.value = time
    }

    fun createGroup(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            runCatching { shelf.createGroup(trimmed) }
                .onFailure { _notice.tryEmit(it.toUiError().message) }
        }
    }

    fun renameGroup(id: Long, name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            runCatching { shelf.renameGroup(id, trimmed) }
                .onFailure { _notice.tryEmit(it.toUiError().message) }
        }
    }

    fun deleteGroup(id: Long) {
        if (_filter.value == GroupFilter.In(id)) _filter.value = GroupFilter.All
        viewModelScope.launch {
            runCatching { shelf.deleteGroup(id) }
                .onFailure { _notice.tryEmit(it.toUiError().message) }
        }
    }

    private fun writeFavorites(successMessage: String, action: suspend () -> Unit) {
        viewModelScope.launchFavoriteAction({ _notice.tryEmit(it) }, successMessage, action)
    }

    fun setGroups(aid: Long, ids: Set<Long>, newNames: List<String> = emptyList()) {
        writeFavorites(if (newNames.isEmpty()) "已更新分组" else "已新建并加入分组") {
            shelf.setGroups(aid = aid, album = null, ids = ids, newNames = newNames)
        }
    }

    fun removeFromGroup(groupId: Long, aids: List<Long>, groupName: String) {
        if (aids.isEmpty()) return
        writeFavorites("已从「$groupName」移出 ${aids.size} 本") {
            shelf.removeFromGroup(groupId, aids)
        }
    }

    fun unfavorite(aids: List<Long>) {
        if (aids.isEmpty()) return
        writeFavorites("已取消 ${aids.size} 本的全部收藏") {
            shelf.unfavorite(aids)
        }
    }

    fun addFavorites(
        aids: List<Long>,
        albums: List<AlbumEntity> = emptyList(),
        ids: Set<Long> = emptySet(),
        newNames: List<String> = emptyList(),
        successMessage: String,
    ) {
        if (aids.isEmpty()) return
        writeFavorites(successMessage) {
            shelf.addFavorites(aids, albums, ids, newNames)
        }
    }

    /** 批量删除已缓存（删本地目录与下载记录）。 */
    fun deleteDownloads(aids: List<Long>) {
        if (aids.isEmpty()) return
        viewModelScope.launch { runCatching { container.downloadRepo.deleteLocalMany(aids) } }
    }

    fun forgetHistory(aids: List<Long>) {
        if (aids.isEmpty()) return
        viewModelScope.launch {
            runCatching { shelf.forgetHistory(aids) }
                .onFailure { _notice.tryEmit(it.toUiError().message) }
        }
    }

    /** 官方模式：同步收藏与分类（增量或全量）。 */
    fun syncOfficialFavorites(forceFull: Boolean = false, silent: Boolean = false) {
        viewModelScope.launch {
            val res = shelf.syncOfficialFavorites(forceFull = forceFull)
            if (!silent) {
                res.onSuccess { _notice.tryEmit("官方收藏已同步") }
                    .onFailure { _notice.tryEmit(it.toUiError().message) }
            }
        }
    }

    /** 官方模式：刷新服务端浏览记录。 */
    fun syncOfficialHistory(silent: Boolean = false) {
        viewModelScope.launch {
            val res = shelf.syncOfficialHistory()
            if (!silent) {
                res.onSuccess { _notice.tryEmit("官方浏览记录已同步") }
                    .onFailure { _notice.tryEmit(it.toUiError().message) }
            }
        }
    }

    // ---- 列表行的那两个动作 ----------------------------------------------------
    //
    // 实现抽在 `ui/common/AlbumUserActions.kt` —— 四个 ViewModel 共用同一份。

    /** 加入下载队列。对已下载 / 正在跑的条目是 no-op（DAO 的条件 UPDATE 保证）。 */
    fun addToQueue(album: AlbumBrief, version: DownloadVersion) = addAlbumToQueue(container, album, version)

    /** 加入收藏。 */
    fun addFavorite(album: AlbumBrief, notify: (String) -> Unit) =
        addAlbumFavorite(container, viewModelScope, album, notify)

    /** 取消收藏。同事务清掉分组归属，见 `removeAlbumFavorite` 的说明。 */
    fun removeFavorite(album: AlbumBrief, notify: (String) -> Unit) =
        removeAlbumFavorite(container, viewModelScope, album, notify)

    /**
     * 「标签」列行尾的取消收藏。**不弹确认框** —— 它只删一行字符串，后果就在当前行，
     * 重新收藏也只是回详情页再勾一次（对照 `RemoveFavoriteDialog` 那条「不可见后果」）。
     */
    fun removeFavoriteTag(name: String) {
        viewModelScope.launch { runCatching { library.removeFavoriteTag(name) } }
    }

    /** 批量删除收藏标签。 */
    fun removeFavoriteTags(names: List<String>) {
        if (names.isEmpty()) return
        viewModelScope.launch { runCatching { library.removeFavoriteTags(names) } }
    }

    /** 手动添加一个标签到指定分组（标签列分组菜单的「添加标签」）。 */
    fun addFavoriteTag(name: String, groupId: Long?) {
        if (name.isBlank()) return
        viewModelScope.launch { runCatching { library.addFavoriteTag(name, groupId) } }
    }

    fun createTagGroup(name: String) {
        viewModelScope.launch { runCatching { library.createTagGroup(name) } }
    }

    fun renameTagGroup(id: Long, name: String) {
        viewModelScope.launch { runCatching { library.renameTagGroup(id, name) } }
    }

    /** 解散分组：里面的标签退回「未分组」，**不取消收藏**。 */
    fun deleteTagGroup(id: Long) {
        viewModelScope.launch { runCatching { library.deleteTagGroup(id) } }
    }

    /**
     * 把一个标签移进分组。[newGroupName] 非空时当场新建这一个分组（弹层里「新建分组」并保存）。
     */
    fun assignTagGroup(tag: String, groupId: Long?, newGroupName: String?) {
        viewModelScope.launch {
            runCatching {
                val id = if (newGroupName != null) library.createTagGroup(newGroupName) else groupId
                library.setTagGroup(tag, id)
            }
        }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { ShelfViewModel(container) }
        }
    }
}
