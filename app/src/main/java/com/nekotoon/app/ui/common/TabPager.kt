package com.nekotoon.app.ui.common

import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * 页面内 tab 的协调器。首页（推荐 / 分类 / 排行）和书架（收藏 / 浏览记录 / 已缓存）
 * 共用同一个 —— 两边原本是两份逐行相同的代码。
 *
 * 管三件事：**点 tab 切页**、**手滑切页**、以及 **`visited` 门禁**。
 *
 * ## 这一层可滑，外面那层不可滑
 *
 * 底部四个大 tab 那个 pager 现在是 `userScrollEnabled = false`（见 `AppNavHost`），
 * 横向拖拽全部归这里。所以本协调器驱动的那个 `HorizontalPager` 必须
 * `userScrollEnabled = true`。
 *
 * ## `index` 只是镜像，pager 才是事实来源
 *
 * [index] 供 `PrimaryTabRow(selectedTabIndex = …)` 用。点 tab 时它**立刻**改，
 * 好让 tab 行的高亮即时跟上（内容是随后滑过去的）；手滑时它跟着 pager 走。
 * 除此之外**不要再写它** —— 两套真相源会让「点 tab」和「划页面」变成两条打架的路径。
 *
 * ## ⚠️ `visited` 门禁，以及程序化切换时的「中间页」
 *
 * 页是全部常驻组合的（`beyondViewportPageCount` 给满，理由见 `HomeScreen` 里那段
 * 长注释），但**没访问过的页只渲染空 `Box`** —— 否则那些页的 ViewModel 会在
 * **启动时**就被创建、各发一次请求。这个项目的接口是限流敏感的（见 `docs/rate-limit.md`）。
 *
 * 于是「手滑到一页」必须把它登记进来。但**登记不能无条件跟着 `currentPage` 走**：
 * 点「推荐 → 排行」距离 2，`animateScrollToPage` 会**真的滑过中间的「分类」页**，
 * `currentPage` 会短暂等于 1。不拦的话，用户点一次「排行」就顺手把「分类」的
 * `BrowseViewModel` 建起来、打一次 category_tree —— 正是门禁要防的事。
 *
 * 拦法是 [switchJob]：程序化切换期间 collector 整个跳过。它在 [select] 里是
 * **同步**赋值的（不在 `launch` 里面），所以不存在「collector 先看到中间页、
 * 再看到 flag」的竞态。
 */
@Stable
class TabPager internal constructor(
    val pager: PagerState,
    private val scope: CoroutineScope,
) {

    private val visitedPages = mutableStateListOf(pager.currentPage)

    /**
     * 已经访问过的页。`HorizontalPager` 里用它决定渲染内容还是空 `Box`：
     *
     * ```kotlin
     * if (page !in tabPager.visited) { Box(Modifier.fillMaxSize()); return@HorizontalPager }
     * ```
     */
    val visited: List<Int> get() = visitedPages

    /** 当前 tab，见类注释。**只读**，写入口只有 [select] 与 [jumpTo]，以及手滑。 */
    var index by mutableIntStateOf(pager.currentPage)
        private set

    private var switchJob: Job? = null

    /**
     * 点 tab。**唯一的带动画的写入口**。
     *
     * 顺序是有意的：先把 [index] 和 `visited` 落定，再启动动画 ——
     * 目标页要在动画开始前就组合好，否则顿挫会落在动画中途。
     */
    fun select(target: Int) {
        if (target == index) return
        markVisited(target)
        index = target
        switchJob?.cancel()
        switchJob = scope.launch { pager.switchTo(target) }
    }

    /**
     * 切到 [target]，**不带动画**。给「从别的页面跳进来」用 —— 那时这一页还在屏外，
     * 用户看不到这次切换，动画只会和外层那个转场打架（两层各滑一次，内层还比外层晚收尾）。
     * 瞬移之后的效果是「这一页滑进来时本来就在那一列」，等于切换从头到尾没被看见。
     *
     * ⚠️ 其余逐字同 [select]：[markVisited] 不能漏（少了它，目标页会以空 `Box` 被滑进来，
     * 用户看到一片空白），`switchJob` 也照旧要 cancel 并占位，否则 collector 会把这次
     * `currentPage` 变化当成「路过」而丢掉。
     */
    fun jumpTo(target: Int) {
        if (target == index) return
        markVisited(target)
        index = target
        switchJob?.cancel()
        switchJob = scope.launch { pager.scrollToPage(target) }
    }

    /** 登记某一页「访问过」。 */
    internal fun markVisited(page: Int) {
        if (page !in visitedPages) visitedPages += page
    }

    /**
     * 手滑的落点。由 [rememberTabPager] 里的 collector 调用，**不要**在外面调。
     *
     * 程序化切换（[select] 引发的动画）期间的 `currentPage` 变化直接丢弃 ——
     * 那是「路过」不是「访问」，理由见类注释。
     */
    internal fun onPagerPageChanged(page: Int) {
        if (switchJob?.isActive == true) return
        markVisited(page)
        index = page
    }
}

/**
 * 建一个 [TabPager]。[tabCount] 是页面内 tab 的个数。
 *
 * 初值取 `pager.currentPage` 而不是 0：`rememberPagerState` 内部是 `rememberSaveable`，
 * 进程被杀重建时它**已经恢复到正确的页**。镜像和 `visited` 从 0 起的话，
 * 恢复之后 tab 行高亮和内容对不上，而且当前那一页会被当成「没访问过」而不渲染。
 */
@Composable
fun rememberTabPager(tabCount: Int): TabPager {
    val pager = rememberPagerState(pageCount = { tabCount })
    val scope = rememberCoroutineScope()
    val tabPager = remember(pager) { TabPager(pager, scope) }

    LaunchedEffect(pager) {
        snapshotFlow { pager.currentPage }
            .distinctUntilChanged()
            .collect { page -> tabPager.onPagerPageChanged(page) }
    }
    return tabPager
}
