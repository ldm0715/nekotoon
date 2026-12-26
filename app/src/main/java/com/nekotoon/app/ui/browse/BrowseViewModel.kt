package com.nekotoon.app.ui.browse

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.data.db.DownloadVersion
import com.nekotoon.app.data.api.dto.CategoryNode
import com.nekotoon.app.data.prefs.AlbumViewMode
import com.nekotoon.app.di.AppContainer
import com.nekotoon.app.ui.common.AlbumsPager
import com.nekotoon.app.ui.common.ContentRefresh
import com.nekotoon.app.ui.common.FeedAlbumsSource
import com.nekotoon.app.ui.common.addAlbumToQueue
import com.nekotoon.app.ui.common.UiError
import com.nekotoon.app.ui.common.toUiError
import com.nekotoon.app.ui.common.addAlbumFavorite
import com.nekotoon.app.ui.common.removeAlbumFavorite
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CategoryTreeUiState(
    val tree: List<CategoryNode> = emptyList(),
    val loading: Boolean = false,
    val error: UiError? = null,
)

class BrowseViewModel(private val container: AppContainer) : ViewModel() {

    private val repo = container.browseRepo

    private val _tree = MutableStateFlow(CategoryTreeUiState())
    val tree: StateFlow<CategoryTreeUiState> = _tree.asStateFlow()

    /**
     * 当前的分类条件。
     *
     * **初值 `0` 就是「全部分類」** —— 服务端把 `{id: 0, name: "全部分類"}` 放在
     * `category_tree` 的树顶（见 `docs/api.md`），`cate_id=0` 也是首页那些版块用的
     * `cate_id`。所以不需要任何「加载完树再自动选一个」的动作。
     *
     * ⚠️ 以前这里加载完树会 `selectTop(tree.first())` —— 既多余（结果就是 0，
     * 和初值一样），又脆弱（依赖树的第一项恰好是「全部分類」）。
     * 同时那个 `selectedTop` 状态从来没有任何 UI 读，一并删了。
     */
    private val _selectedCateId = MutableStateFlow(0)
    val selectedCateId: StateFlow<Int> = _selectedCateId.asStateFlow()

    val pager = AlbumsPager(viewModelScope, FeedAlbumsSource { page, cursor ->
        repo.categoryFeed(_selectedCateId.value, page, cursor)
    })

    /**
     * `Eagerly` 是有意的取舍：即使这一页没进过，也持着一条 DataStore 订阅。
     * 代价是本地 DataStore 的一条极短 Flow（内存缓存 + 一次 `map`），可忽略；
     * 换来的是**切页不重新读盘、首帧不跳变**。
     *
     * ⚠️ **不要**改成 `WhileSubscribed`：那样离开页面订阅就停，再回来要重读一次
     * DataStore，而 `stateIn` 的初值 `GRID` 会先发出来、再被持久值纠正 ——
     * 正好制造出「每次切回来视图闪一下」的跳变。
     * （`ShelfViewModel` 用 `WhileSubscribed` 是另一码事：Room 的 Flow 是**激活查询**，
     * 不停的话会一直跟着库变化重跑，别把那边的理由套过来。）
     */
    val viewMode: StateFlow<AlbumViewMode> = container.settings.browseViewMode
        .stateIn(viewModelScope, SharingStarted.Eagerly, AlbumViewMode.GRID)

    /**
     * ⚠️ **不调 `pager.refresh()`** —— 和紧邻的 [selectCate] 不一样。
     * 视图模式是纯展示态，数据一条都没变，刷一次就是白打一个请求。
     */
    fun setViewMode(mode: AlbumViewMode) {
        viewModelScope.launch { container.settings.setBrowseViewMode(mode) }
    }

    internal val contentRefresh = ContentRefresh(viewModelScope, container.accountRepo.contentChanges) {
        if (pager.state.value.loadedOnce || pager.state.value.loading) pager.refresh()
    }

    init {
        loadTree()
    }

    fun loadTree() {
        if (_tree.value.loading) return
        _tree.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            runCatching { repo.categoryTree() }
                .onSuccess { data ->
                    // 分类可能增减，所以动态取树而不是写死 ID 表
                    _tree.value = CategoryTreeUiState(tree = data.tree)
                    pager.refresh()
                }
                .onFailure { e ->
                    _tree.update { it.copy(loading = false, error = e.toUiError()) }
                }
        }
    }

    /**
     * 换分类条件。
     *
     * 只有「二级子分类」和「本身就是最终条件的一级分类（如全部分類）」会走到这里 ——
     * 点开一个带子类的一级分类只是浏览它的子项，不换条件。
     * 见 [CategoryPickerSheet] 的说明。
     */
    fun selectCate(cateId: Int) {
        if (_selectedCateId.value == cateId) return
        _selectedCateId.value = cateId
        pager.refresh()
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

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { BrowseViewModel(container) }
        }
    }
}
