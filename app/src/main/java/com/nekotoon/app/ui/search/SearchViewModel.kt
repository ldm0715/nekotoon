package com.nekotoon.app.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.data.db.FavoriteTagEntity
import com.nekotoon.app.data.db.FavoriteTagGroupEntity
import com.nekotoon.app.data.prefs.AlbumViewMode
import com.nekotoon.app.di.AppContainer
import com.nekotoon.app.ui.common.AlbumsPager
import com.nekotoon.app.ui.common.AlbumsPageState
import com.nekotoon.app.ui.common.addAlbumToQueue
import com.nekotoon.app.ui.common.addAlbumFavorite
import com.nekotoon.app.ui.common.isIdQuery
import com.nekotoon.app.ui.common.removeAlbumFavorite
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class SearchViewModel(private val container: AppContainer) : ViewModel() {

    private val repo = container.browseRepo

    private val _keyword = MutableStateFlow("")
    val keyword: StateFlow<String> = _keyword.asStateFlow()

    private val _suggestions = MutableStateFlow<List<String>>(emptyList())
    val suggestions: StateFlow<List<String>> = _suggestions.asStateFlow()

    /** 已提交搜索的关键词 —— 列表是按它查的，不是输入框里的实时值。 */
    private val _submitted = MutableStateFlow("")
    val submitted: StateFlow<String> = _submitted.asStateFlow()

    val pager = AlbumsPager(viewModelScope) { page -> repo.search(_submitted.value, page) }

    /**
     * 筛选条件（类型 / 语言两维，相乘）。两个都为 `null` = 不过滤。
     *
     * ⚠️ **服务端没有筛选参数** —— `act=search` 只接 `kw` + `page`，多塞的参数会被
     * 静默忽略。这两维是从列表项自带的 `category`（`"同人誌／漢化"`）里拆出来的，
     * 见 `SearchFacet.kt`。所以它**只作用于已加载的那批结果**。
     */
    private val _filter = MutableStateFlow(SearchFilter())
    val filter: StateFlow<SearchFilter> = _filter.asStateFlow()

    /**
     * **过滤后**的分页态，直接喂 `AlbumListPane`。[pager] 本身不动 ——
     * 它手里始终是服务端原样返回的那一整摞，筛选只是投影。
     *
     * 代价是 `albums.isEmpty()` 的含义变成了「筛完什么都不剩」，界面那边的空态
     * 要跟着分支（见 `SearchScreen` 的 `emptyContent`）。
     */
    val page: StateFlow<AlbumsPageState> = combine(pager.state, _filter) { state, filter ->
        state.copy(albums = state.albums.filter { matchesFilter(it, filter) })
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AlbumsPageState())

    /** 两维各自的选项与条数。每维按**另一维的当前取值**统计，见 `searchFacets`。 */
    val facets: StateFlow<SearchFacets> = combine(pager.state, _filter) { state, filter ->
        searchFacets(state.albums, filter)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, SearchFacets())

    /**
     * 首页返回的条数 = 「一页的量」。续拉的目标拿它当尺子，不写死数字。
     */
    private var pageSize = 0

    /**
     * 筛选生效时的**续拉循环** —— 补上「滚到底自动加载更多」漏掉的那一段。
     *
     * 那个触发是**边沿触发**的（`derivedStateOf` + `snapshotFlow` 只在布尔值
     * false→true 时发一次）。筛出 4 条时列表填不满一屏、滚不动，`shouldLoadMore`
     * 恒为 true，追一页之后仍是 true，于是不再发射 —— 停在 7 条，永久死路。
     *
     * 这里改成**水平触发**：只要筛出的条数还不足一页，就继续拉下一页，凑够或
     * 没有更多为止。上限由 [AlbumsPager.hasMore] 兜住（`search` 的 hasMore 走
     * `count` 那一支，拿到空列表即为 false，不会空转）。
     *
     * ⚠️ **不筛时不跑** —— 普通滚动行为已经够用，那会儿预取就是白打请求。
     */
    init {
        viewModelScope.launch {
            combine(pager.state, _filter) { state, filter -> state to filter }
                .collect { (state, filter) ->
                    if (state.page == 1) pageSize = state.albums.size
                    val enough = state.albums.count { matchesFilter(it, filter) } >= pageSize
                    if (filter.active && state.loadedOnce && !enough && state.hasMore &&
                        !state.loading && !state.refreshing && state.error == null
                    ) {
                        pager.loadMore()
                    }
                }
        }
    }

    /**
     * 选一个类型（`null` = 全部）。**纯本地重新投影，不 [AlbumsPager.refresh]**
     * —— 条件变了但请求没变，重打一遍是白费。
     */
    fun selectType(value: String?) {
        if (_filter.value.type == value) return
        _filter.update { it.copy(type = value) }
    }

    /** 选一个语言（`null` = 全部）。同上。 */
    fun selectVariant(value: String?) {
        if (_filter.value.variant == value) return
        _filter.update { it.copy(variant = value) }
    }

    /**
     * `Eagerly` 是有意的取舍 —— 代价与「为什么不改 `WhileSubscribed`」
     * 见 `BrowseViewModel.viewMode` 上那段说明。
     */
    val viewMode: StateFlow<AlbumViewMode> = container.settings.searchViewMode
        .stateIn(viewModelScope, SharingStarted.Eagerly, AlbumViewMode.GRID)

    /**
     * 搜索历史，index 0 最新。与 [viewMode] 同样是 `Eagerly`，理由同上。
     *
     * ⚠️ 这里是**只读**的：所有写入都走 `settings.addSearchHistory` /
     * `removeSearchHistory` / `clearSearchHistory`。**绝不在 VM 里读它再整体写回** ——
     * 那会丢更新，理由见 `SettingsStore.addSearchHistory` 的 KDoc。
     *
     * 不用额外加 `distinctUntilChanged()`：DataStore 的 `data` 流在任何设置变更时
     * 都会重发，但 `stateIn` 出来的 `StateFlow` 本身按 `equals` 去重。
     */
    val history: StateFlow<List<String>> = container.settings.searchHistory
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** 收藏标签与标签分组：「历史 → 收藏为标签」的归属弹层要读，与详情页同一套数据。 */
    val favoriteTags: StateFlow<List<FavoriteTagEntity>> = container.libraryRepo.observeTagRows()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val tagGroups: StateFlow<List<FavoriteTagGroupEntity>> =
        container.libraryRepo.observeTagGroups()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * ⚠️ **不调 `pager.refresh()`** —— 和 [search] 不一样。
     * 视图模式是纯展示态，换一下就把刚搜出来的结果重新打一遍是白费请求。
     */
    fun setViewMode(mode: AlbumViewMode) {
        viewModelScope.launch { container.settings.setSearchViewMode(mode) }
    }

    private var suggestJob: Job? = null

    /**
     * ⚠️ 搜索参数名是 **`kw`**，不是 `q`。用错会拿到 openresty 的 HTTP 404，
     * 而响应体里那个 `"q":""` 是误导字段。
     *
     * ⚠️ **这里是唯一记录历史的地方。** [onKeywordChange] 绝不能记 ——
     * 否则历史会被 `護` / `護士` / `護士服` 这类前缀塞满（去重按全等，拦不住前缀）。
     */
    fun onKeywordChange(value: String) {
        _keyword.value = value
        suggestJob?.cancel()
        if (value.isBlank()) {
            _suggestions.value = emptyList()
            return
        }
        // `#` 开头是编号直达模式（见 `AlbumIdQuery`）：这一串数字没有任何补全价值，
        // 打一次是纯白费的请求。界面那边会换成一张「编号直达」卡。
        if (isIdQuery(value)) {
            _suggestions.value = emptyList()
            return
        }
        // 输入框里就是刚搜过的那个词：结果区已经在按它展示了，再补一次联想既白费请求，
        // 又要把结果盖住。输入法按下回车那一刻常常会把同一个词再提交一次，走的就是这条路。
        if (value == _submitted.value) {
            _suggestions.value = emptyList()
            return
        }
        // 防抖：打字过程中不要每个字符都打一次接口
        suggestJob = viewModelScope.launch {
            delay(SUGGEST_DEBOUNCE_MILLIS)
            runCatching { repo.suggest(value) }
                .onSuccess { _suggestions.value = it.list }
                .onFailure { _suggestions.value = emptyList() }
        }
    }

    fun search(keyword: String = _keyword.value) {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) return
        // ⚠️ **必须取消在途的联想 job。** 输入法按「搜索」是两步：先把 composing 文本
        // 提交（那一下会走 `onKeywordChange`，起一个 300ms 防抖 job），紧接着才是
        // `onSearch` → 这里。不取消的话那次联想在结果出来之后才落地，把结果列表盖掉 ——
        // 而用户要的是「回车之后这一屏就是结果」。
        suggestJob?.cancel()
        _keyword.value = trimmed
        _submitted.value = trimmed
        _suggestions.value = emptyList()
        // 换词就清掉筛选：新结果集里旧取值可能压根不存在，留着会筛出一片空白。
        // （下拉刷新不走这里 —— 同一个词，筛选当然要留着。）
        _filter.value = SearchFilter()
        // fire-and-forget：搜完立刻返回会让 viewModelScope 取消、这次记录丢掉，
        // 最坏结果就是那一次没被记住，无一致性损害，不值得改用 appScope。
        viewModelScope.launch { container.settings.addSearchHistory(trimmed) }
        pager.refresh()
    }

    /**
     * 点了联想词。走 [search] 所以自动进历史 —— 不用单独记一次。
     *
     * 同理，点历史胶囊也是走 [search]，会把那个词**再记一次**顶到最前。
     * 这正是 `mergeSearchHistory` 必须「去重 + 前插」而不是「已存在就跳过」的原因。
     */
    fun applySuggestion(word: String) = search(word)

    /**
     * 只把词填进输入框：不搜、不起联想、不记历史。详情页标题弹窗那条路用，
     * 用户通常要先删掉一截再自己按搜索。
     */
    fun prefill(value: String) {
        // 只填一次：从结果点进详情再返回时页面会重组，不能把用户改过（甚至清空）的输入框盖回去
        if (prefilled) return
        prefilled = true
        suggestJob?.cancel()
        _keyword.value = value
        _suggestions.value = emptyList()
    }

    private var prefilled = false

    /**
     * 返回手势：从结果页退回「输入框为空 + 搜索历史」的那一屏。
     *
     * ⚠️ **只清输入与联想，不动 `submitted` / pager。**
     * - 输入框为空时页面只走「历史 / 空态」两支，清输入就够了；
     * - 清掉 `submitted` 会让 `SearchScreen` 的 `LaunchedEffect(initialQuery)` 在转屏后
     *   误判成「还没搜过」，把进页时那个词再打一次。
     */
    fun backToHistory() {
        suggestJob?.cancel()
        _keyword.value = ""
        _suggestions.value = emptyList()
    }

    /**
     * 长按胶囊直接删，没有确认框（界面负责弹一条 Snackbar 提示）。
     *
     * ⚠️ **不许碰** `_keyword` / `_submitted` / `pager`：删一条历史不该打断
     * 正在看的结果列表，也不该把输入框里的字改掉。
     *
     * 也不做乐观更新 —— 两个真相源会在写失败时让胶囊「删掉又弹回来」，
     * 比一个 DataStore 往返的延迟（毫秒级，肉眼无感）难看得多。
     */
    fun removeHistory(term: String) {
        viewModelScope.launch { container.settings.removeSearchHistory(term) }
    }

    /** 清空全部。二次确认由界面负责，这里只管写。 */
    fun clearHistory() {
        viewModelScope.launch { container.settings.clearSearchHistory() }
    }

    /** 把搜索历史里选中的词批量收藏成标签。已收藏过的只改归属，不重复插入。 */
    fun addFavoriteTags(terms: List<String>, groupId: Long?, newGroupName: String?) {
        if (terms.isEmpty()) return
        viewModelScope.launch {
            runCatching { container.libraryRepo.addFavoriteTags(terms, groupId, newGroupName) }
        }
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
        private const val SUGGEST_DEBOUNCE_MILLIS = 300L

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { SearchViewModel(container) }
        }
    }
}
