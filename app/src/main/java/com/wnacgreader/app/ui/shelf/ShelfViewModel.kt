package com.wnacgreader.app.ui.shelf

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.wnacgreader.app.data.api.dto.AlbumBrief
import com.wnacgreader.app.data.db.DoneRow
import com.wnacgreader.app.data.db.DownloadEntity
import com.wnacgreader.app.data.db.ShelfRow
import com.wnacgreader.app.data.prefs.AlbumViewMode
import com.wnacgreader.app.data.repo.FavoriteGroupItem
import com.wnacgreader.app.data.repo.LibraryRepo
import com.wnacgreader.app.data.repo.buildGroupItems
import com.wnacgreader.app.data.repo.favoritesInGroup
import com.wnacgreader.app.di.AppContainer
import com.wnacgreader.app.ui.common.addAlbumToQueue
import com.wnacgreader.app.ui.common.addAlbumFavorite
import com.wnacgreader.app.ui.common.removeAlbumFavorite
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ShelfViewModel(private val container: AppContainer) : ViewModel() {

    private val library: LibraryRepo = container.libraryRepo

    /**
     * 收藏**全集**。分组筛选是它上面的一层内存过滤（见 [favorites]），不另开查询 ——
     * 这个列表本来就是全量加载的（`ShelfScreen` 把全部 `ShelfRow` 映射成 `AlbumBrief`）。
     * 少三条 SQL、少一个索引，也顺带没有「换分组时重新订阅、先闪一帧上一组」的问题。
     *
     * ⚠️ 用 `WhileSubscribed` 而不是 `Eagerly`：Room 的 Flow 是**激活的查询**，
     * 用 Eagerly 的话即使用户停在别的 tab，这几条查询也会一直跟着库变化重跑。
     */
    private val allFavorites: StateFlow<List<ShelfRow>> = library.observeFavorites()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val history: StateFlow<List<ShelfRow>> = library.observeHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * 「已缓存」tab。**只列下完的** —— 下载的任务管理全在底部那个「下载」tab，
     * 这里只回答「本机上有哪些能断网读」。
     *
     * 类型是 `DoneRow` 而不是 `DownloadEntity`：那一行还要画阅读进度条，
     * 进度在 `reading_progress` 表里，见 `DownloadDao.observeDone`。
     */
    val cached: StateFlow<List<DoneRow>> = container.downloadRepo.observeDone()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** aid → 所属分组。筛选和长按弹层的预勾选都读这一份。 */
    val memberships: StateFlow<Map<Long, Set<Long>>> = library.observeMemberships()
        .map { rows -> rows.groupBy({ it.aid }, { it.groupId }).mapValues { (_, v) -> v.toSet() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** 弹层的行，已含合成的「默认」。 */
    val groups: StateFlow<List<FavoriteGroupItem>> =
        combine(library.observeGroups(), memberships, allFavorites) { groups, member, favs ->
            buildGroupItems(groups, member, favs.mapTo(HashSet(favs.size)) { it.album.aid })
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * 当前筛选的分组。`null` = 「默认」= 全部收藏。
     *
     * ⚠️ **刻意不持久化** —— 每次进书架、每次切 tab 回来都是从「默认」开始。
     * （视图模式是另一回事，那个进 DataStore，见 [viewMode]。）
     */
    private val _selectedGroupId = MutableStateFlow<Long?>(null)
    val selectedGroupId: StateFlow<Long?> = _selectedGroupId.asStateFlow()

    /**
     * ⚠️ 用 `combine` 而不是 `flatMapLatest`：换分组只是换一个谓词，
     * 不重新订阅查询，也就不会先闪一帧上一组的列表。
     * 上游三条 Room 查询仍然是 `WhileSubscribed`，`Eagerly` 的代价没有被引进来。
     */
    val favorites: StateFlow<List<ShelfRow>> =
        combine(allFavorites, memberships, _selectedGroupId) { rows, member, groupId ->
            favoritesInGroup(rows, member, groupId)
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

    fun selectGroup(id: Long?) {
        _selectedGroupId.value = id
    }

    fun createGroup(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch { runCatching { library.createGroup(trimmed) } }
    }

    fun renameGroup(id: Long, name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch { runCatching { library.renameGroup(id, trimmed) } }
    }

    /**
     * 解散分组：里面的作品退回「默认」，**不动收藏本身**。
     *
     * ⚠️ 删的正是当前筛选的那个分组时，必须先把筛选退回「默认」——
     * 否则列表会一直空着，筛选按钮上还挂着一个已经不存在的名字。
     */
    fun deleteGroup(id: Long) {
        if (_selectedGroupId.value == id) _selectedGroupId.value = null
        viewModelScope.launch { runCatching { library.deleteGroup(id) } }
    }

    /**
     * 长按弹层保存的分组归属。
     *
     * `album` 传 `null`：能出现在收藏列表里，就说明 `albums` 表里已经有它了。
     * [newNames] 是这次顺带新建的分组名 —— 与勾选同一个事务落库。
     */
    fun setGroups(aid: Long, ids: Set<Long>, newNames: List<String> = emptyList()) {
        viewModelScope.launch {
            runCatching { library.setGroups(aid = aid, album = null, ids = ids, newNames = newNames) }
        }
    }

    /**
     * ⚠️ 不可逆。调用方必须先弹 `AlertDialog` 二次确认。
     *
     * 这里只删内容不取消任务 —— 「已缓存」列出的都是 `DONE`，本来就没有在跑的 work。
     * 要连任务一起处理（比如删一本正在下的）请走下载页，那边用的是
     * `DownloadScheduler.remove`。
     */
    fun deleteDownload(aid: Long) {
        viewModelScope.launch { runCatching { container.downloadRepo.deleteLocal(aid) } }
    }

    /** 钉住 / 取消钉住。钉住的才出现在顶部胶囊条上。 */
    fun setGroupPinned(id: Long, pinned: Boolean) {
        viewModelScope.launch { runCatching { library.setGroupPinned(id, pinned) } }
    }

    /**
     * 把这几本从**当前分组**里移出。**不动收藏本身，也不碰别的分组。**
     *
     * 和 [unfavorite] 是两件事，别混 —— 这个只是解除归属。
     */
    fun removeFromGroup(groupId: Long, aids: List<Long>) {
        if (aids.isEmpty()) return
        viewModelScope.launch { runCatching { library.removeFromGroup(groupId, aids) } }
    }

    /**
     * 批量取消收藏。**所有分组里都会消失。**
     *
     * ⚠️ 走 `LibraryRepo.unfavorite`，它逐个复用 `setFavorite` 那条带级联清理的路径 ——
     * 直接 DELETE `favorites` 会留下孤儿成员行，「再收藏」时作品会回到原来的分组。
     */
    fun unfavorite(aids: List<Long>) {
        if (aids.isEmpty()) return
        viewModelScope.launch { runCatching { library.unfavorite(aids) } }
    }

    /** 批量删除已缓存。逐条走 [deleteDownload] 那条路径（删目录 + 删行）。 */
    fun deleteDownloads(aids: List<Long>) {
        if (aids.isEmpty()) return
        viewModelScope.launch { runCatching { container.downloadRepo.deleteLocalMany(aids) } }
    }

    /**
     * 把这几本从「浏览记录」里彻底忘掉：**浏览记录 + 阅读进度一起删**。
     *
     * ⚠️ 不可逆，调用方必须先弹二次确认，而且**确认文案里要写明阅读进度也没了** ——
     * 用户以为只是「从列表里去掉」，回头发现「继续阅读」的页数归零就是被骗了。
     *
     * 不动收藏：「收藏」和「浏览记录」是两件事。
     */
    fun forgetHistory(aids: List<Long>) {
        if (aids.isEmpty()) return
        viewModelScope.launch { runCatching { library.forget(aids) } }
    }

    // ---- 列表行的那两个动作 ----------------------------------------------------
    //
    // 实现抽在 `ui/common/AlbumUserActions.kt` —— 四个 ViewModel 共用同一份。

    /** 加入下载队列。对已下载 / 正在跑的条目是 no-op（DAO 的条件 UPDATE 保证）。 */
    fun addToQueue(album: AlbumBrief) = addAlbumToQueue(container, viewModelScope, album)

    /** 加入收藏。 */
    fun addFavorite(album: AlbumBrief) = addAlbumFavorite(container, viewModelScope, album)

    /** 取消收藏。同事务清掉分组归属，见 `removeAlbumFavorite` 的说明。 */
    fun removeFavorite(album: AlbumBrief) = removeAlbumFavorite(container, viewModelScope, album)

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { ShelfViewModel(container) }
        }
    }
}
