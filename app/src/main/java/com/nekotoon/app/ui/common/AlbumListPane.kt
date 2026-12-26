package com.nekotoon.app.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.data.db.DownloadVersion
import com.nekotoon.app.data.prefs.AlbumViewMode
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop

/**
 * 分页相册列表的统一三态（加载中 / 出错 / 有内容）+ **下拉刷新**，
 * 以及网格 / 列表两种呈现方式的分派点。分类、排行、搜索三处共用。
 *
 * ⚠️ 书架**不用这个组件**，那两列的数据源是 Room Flow 而不是 [AlbumsPageState]，
 * 它在 `ShelfTab` 里自己分派 —— 但用的是同一对 [AlbumGrid] / [AlbumList]，
 * 滚动位置的近似对齐逻辑也照抄这里。
 *
 * 下拉指示器绑的是 [AlbumsPageState.refreshing]，不是 `loading` ——
 * 首屏加载和换条件也会走 loading，那时候转圈的应该是页面中央的 LoadingBox，
 * 顶上一个转圈的下拉头会很怪。
 *
 * 三态都包了 [PullableState] —— **加载失败的时候恰恰最想下拉重试**，
 * 早先只有列表能拉，接口一挂下拉就整个失效。
 *
 * ## 换视图为什么是**近似**保留位置
 *
 * 两个滚动 state 挂在**这里**而不是各自组件内部：换 [viewMode] 会把
 * `AlbumGrid` / `AlbumList` 整棵子树销毁重建，state 若在里面就一起没了 ——
 * 翻到第 5 页切一下视图会被丢回第 1 条。挂在这一层就不会，切换后
 * 按另一边的下标对齐一次即可。
 *
 * ⚠️ **这只是 index 对齐，不保证像素级一致**。网格一行 ≈ 列表三条，
 * 两种布局的行高差三倍，把同一个下标搬过去只能保证「落在这附近的作品上」，
 * 做不到视觉落点一致。这是 v1 有意接受的近似 —— 不做带
 * `firstVisibleItemScrollOffset` 的折算（那个偏移量是按**源条目**的像素量出来的，
 * 搬到高度差三倍的条目上买不到多少精度），也不做下标映射表
 * （要跟着字号、封面比例、有无排名数字走，维护成本远大于收益）。
 *
 * ## ⚠️ 为什么必须加 firstRun 标志 ★
 *
 * 这个对齐 effect **只在 [viewMode] 真的变化时才能跑**，首次组合必须跳过。
 * 这里曾经写着「首次组合也会跑一次，此时两个 state 都是 index 0，
 * `requestScrollToItem(0)` 写进去的就是当前值，**接受这次无害执行**」——
 * **那个前提是错的，代价是一个很难查的 bug。**
 *
 * `rememberLazyGridState()` / `rememberLazyListState()` 内部都是
 * `rememberSaveable`（foundation 1.11.4 `LazyGridState.kt:81`），
 * 所以在**重新组合**（而不是全新组合）时它们会先把旧下标恢复回来。
 * 从搜索页点进详情再返回，走的正是这条路：
 *
 * | | 恢复后的 index |
 * |---|---|
 * | `gridState`（当前用的那个） | **12**（用户刚才翻到的地方） |
 * | `listState`（这轮没用过） | 0 |
 *
 * 于是那次「无害」的对齐一跑，就把 `gridState` 用 `listState` 的 0 覆盖掉了 ——
 * 症状是**「搜索结果点进详情再返回，列表回到顶部」**。
 *
 * ⚠️ **同一个组件在分类 / 排行上却没有这个症状**，别被这一点带偏：
 * 它们是 tab 层、四个页面常驻组合（`AppNav` 里 `beyondViewportPageCount = TABS.size - 1`），
 * 从不经历保存 / 恢复，所以这个 effect 对它们真的只跑一次。
 *
 * 反过来也说明**不能用「源下标是 0 就跳过」来修** —— 那样在
 * 「切过视图 + 两边都恢复了下标」的情况下，仍然会拿另一边的旧下标覆盖回来。
 * 只有「区分首次组合」是准的。
 *
 * ## 这是有意的全量重组，不是性能缺陷
 *
 * `AlbumGrid` / `AlbumList` 是两棵不同的组合树，切换时整个列表子树重建。
 * 位置靠上面 hoist 的 state 抵掉，所以用户感知不到代价。
 * **不要把它「优化」成单棵树**（比如给 `LazyVerticalGrid` 传 `columns = 1`
 * 再靠行内布局硬撑）：那样网格视图要么被列表布局的约束绑死，要么得在同一个
 * item 里塞两套分支，两边的排版都会变糊。
 *
 * ## 但换条件必须回顶
 *
 * state 挂高之后的副作用：以前换分类 / 换关键词时，网格整个卸载，
 * `rememberLazyGridState()` 跟着一起没，位置自然归零；现在它活着，
 * 新条件的第一页会被旧的滚动下标顶到中段，甚至一到位就触发加载更多。
 * 所以下面显式补一次归零。
 *
 * 用 `requestScrollToItem` 而不是 `scrollToItem` —— 后者是挂起的，
 * 要等一次测量才能生效，而列表此刻正处在加载态、根本没进组合。
 *
 * 换条件**不把列表清空**的那种（搜索页换筛选条件，投的是同一摞结果的另一个投影）
 * 由 [resetKey] 兜 —— 见那边的说明。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumListPane(
    page: AlbumsPageState,
    imgDomains: List<String>,
    onAlbumClick: (AlbumBrief) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    viewMode: AlbumViewMode = AlbumViewMode.GRID,
    /**
     * 一条都没搜到时给谁看。**由调用方整块给** —— 分类 / 榜单 / 搜索三处的空态
     * 图形和文案都不一样（「这个分类下没有内容」/「榜单暂时没有内容」/「没有搜到「x」」），
     * 收在这里就得分三个参数各传一遍。
     */
    emptyContent: @Composable () -> Unit,
    /**
     * 列表内容被整批换掉、但**不会变空**时，它的变化就是「该回顶了」的信号。
     *
     * 唯一的使用者是搜索页：换筛选条件时 `albums` 仍然非空（投的是同一摞结果的
     * 另一个投影），上面那条 `cleared` 兜不住。别的页面的条件变化都会清空列表，
     * 不用传。
     */
    resetKey: Any? = null,
    /** 列表行结构化元信息的取法，透传给 [AlbumList]。网格视图下不用。 */
    metaOf: (AlbumBrief) -> AlbumRowMeta? = { null },
    /** 长按菜单的动作，列表视图与网格视图共用。全为 null 时不挂长按。 */
    onAddDownload: ((AlbumBrief, DownloadVersion) -> Unit)? = null,
    onAddFavorite: ((AlbumBrief) -> Unit)? = null,
    onRemoveFavorite: ((AlbumBrief) -> Unit)? = null,
) {
    val gridState = rememberLazyGridState()
    val listState = rememberLazyListState()
    val menuActions = remember(onAddDownload, onAddFavorite, onRemoveFavorite) {
        if (onAddDownload == null && onAddFavorite == null && onRemoveFavorite == null) {
            null
        } else {
            AlbumMenuActions(
                onAddFavorite = onAddFavorite,
                onRemoveFavorite = onRemoveFavorite,
                onAddDownload = onAddDownload,
            )
        }
    }

    /**
     * 首页表头要的信号。见 `ui/common/ListTopConnection.kt`。
     *
     * - 连接**必须挂在 `PullToRefreshBox` 的内容这一层**（比 PTR 更深）：挂在更外面收不到，
     *   PTR 在 `distanceFraction < 1` 时把下拉余量整个吃掉。
     * - 位置上报是为了**程序性复位**（换条件之后列表瞬间回顶，一帧位移都不产生）。
     */
    val topConnection = LocalListTopConnection.current
    val listModifier =
        if (topConnection == null) Modifier else Modifier.nestedScroll(topConnection.nestedScroll)
    // 位置上报：**只有当前生效的那个 state 算数**（网格 / 列表各有一套，另一个没在用、
    // 永远停在 0，读了会把「不在顶部」误报成「在顶部」）。
    //
    // ⚠️ **换视图时，新流的第一条可能是假的「在顶部」**：刚切过去的那一刻，
    // 新用的那个 state 还没被下面的对齐 effect 挪到目标位置，读出来是 0 ——
    // 照发的话就是一次假的「到顶」，收起态的表头会突然展开（首页与投稿者页都踩过）。
    //
    // 判据不能只看「是不是重新启动」：原来那个 state 本来就在顶部时，
    // 这一声是对的（列表确实在顶），不该丢。所以只有「换之前不在顶部」才丢第一条。
    val topSettled = remember { mutableStateOf(false) }
    LaunchedEffect(topConnection, viewMode) {
        if (topConnection == null) return@LaunchedEffect
        val oldAtTop = when (viewMode) {
            AlbumViewMode.GRID ->
                listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0

            AlbumViewMode.LIST ->
                gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset == 0
        }
        val dropFirst = topSettled.value && !oldAtTop
        topSettled.value = true
        snapshotFlow {
            when (viewMode) {
                AlbumViewMode.GRID ->
                    gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset == 0

                AlbumViewMode.LIST ->
                    listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
            }
        }.distinctUntilChanged()
            .let { flow -> if (dropFirst) flow.drop(1) else flow }
            .collect(topConnection.onAtTop)
    }

    // index 近似对齐，不是像素级还原 —— 理由见文件头。
    //
    // ⚠️ **必须跳过首次组合**，只在 viewMode 真的变化时才对齐 —— 见文件头
    // 「为什么必须加 firstRun 标志」那一节。
    val alignmentSettled = remember { mutableStateOf(false) }
    LaunchedEffect(viewMode) {
        if (!alignmentSettled.value) {
            alignmentSettled.value = true
            return@LaunchedEffect
        }
        when (viewMode) {
            AlbumViewMode.LIST -> listState.requestScrollToItem(gridState.firstVisibleItemIndex)
            AlbumViewMode.GRID -> gridState.requestScrollToItem(listState.firstVisibleItemIndex)
        }
    }

    // `refresh()` 会把 albums 清空重来（下拉刷新不会，它保着旧列表原地替换），
    // 这一支就是「换条件了」的信号。
    val cleared = page.albums.isEmpty()
    LaunchedEffect(cleared) {
        if (cleared) {
            gridState.requestScrollToItem(0)
            listState.requestScrollToItem(0)
        }
    }

    // [resetKey] 处理的是**换完之后列表非空**的那一半：搜索页换筛选条件时
    // 列表不会被清空，可内容全换了 —— 停在原来的下标上会被 clamp 到末尾，
    // 高屏上读起来像是「筛完只剩这几条」。所以同样归零。
    //
    // ⚠️ 同样**必须跳过首次组合**：从本页点进详情再返回时，两个 state 会先把旧下标
    // 恢复回来（`rememberSaveable`），这时跑一次归零就是文件头记的那个「列表回到顶部」。
    // 用 [resetKeySettled] 而不是判空 —— 别的调用点根本不传这个参数。
    val resetKeySettled = remember { mutableStateOf(false) }
    LaunchedEffect(resetKey) {
        if (!resetKeySettled.value) {
            resetKeySettled.value = true
            return@LaunchedEffect
        }
        gridState.requestScrollToItem(0)
        listState.requestScrollToItem(0)
    }

    val refreshState = rememberPullToRefreshState()
    val autoLoad = onLoadMore.takeIf {
        page.hasMore && !page.manualContinue && page.error == null && !page.refreshing
    }
    val footer: @Composable () -> Unit = {
        when {
            page.error != null -> AppTextButton(onClick = onRetry) {
                Text("${page.error.message}，点击重试")
            }
            page.hasMore && !page.loading && !page.refreshing -> AppTextButton(onClick = onLoadMore) {
                Text(if (page.manualContinue) "暂未找到新作品，继续加载" else "加载下一页")
            }
            else -> LoadMoreRow(page.loading, page.hasMore)
        }
    }
    PullToRefreshBox(
        isRefreshing = page.refreshing,
        onRefresh = onRefresh,
        state = refreshState,
        indicator = {
            AppPullRefreshIndicator(
                state = refreshState,
                isRefreshing = page.refreshing,
                modifier = Modifier.align(Alignment.TopCenter),
            )
        },
        modifier = modifier.fillMaxWidth(),
    ) {
        when {
            page.error != null && page.albums.isEmpty() -> PullableState(listModifier) {
                ErrorBox(page.error, onRetry = onRetry, modifier = Modifier.fillMaxWidth())
            }

            page.albums.isEmpty() && (page.loading || !page.loadedOnce) -> PullableState(listModifier) {
                LoadingBox(Modifier.fillMaxWidth())
            }

            page.albums.isEmpty() && page.manualContinue -> PullableState(listModifier) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    footer()
                }
            }

            page.albums.isEmpty() -> PullableState(listModifier) { emptyContent() }

            viewMode == AlbumViewMode.LIST -> AlbumList(
                albums = page.albums,
                imgDomains = imgDomains,
                onAlbumClick = onAlbumClick,
                state = listState,
                modifier = listModifier,
                onLoadMore = autoLoad,
                // 每加载完一页再评估一次「是不是还在底部」—— 见 AlbumGrid 的 loadMoreKey
                loadMoreKey = page.page,
                footer = footer,
                metaOf = metaOf,
                menuActions = menuActions,
                entryBatch = page.entryBatch,
            )

            else -> AlbumGrid(
                albums = page.albums,
                imgDomains = imgDomains,
                onAlbumClick = onAlbumClick,
                state = gridState,
                modifier = listModifier,
                onLoadMore = autoLoad,
                // 每加载完一页再评估一次「是不是还在底部」—— 见 AlbumGrid 的 loadMoreKey
                loadMoreKey = page.page,
                footer = footer,
                menuActions = menuActions,
                entryBatch = page.entryBatch,
            )
        }
    }
}
