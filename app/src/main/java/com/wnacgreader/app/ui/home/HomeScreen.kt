package com.wnacgreader.app.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wnacgreader.app.data.api.dto.AlbumBrief
import com.wnacgreader.app.di.AppContainer
import com.wnacgreader.app.ui.browse.BrowseScreen
import com.wnacgreader.app.ui.browse.BrowseViewModel
import com.wnacgreader.app.ui.common.rememberTabPager
import com.wnacgreader.app.ui.ranking.RankingScreen
import com.wnacgreader.app.ui.ranking.RankingViewModel
import com.wnacgreader.app.ui.theme.Sizes
import com.wnacgreader.app.ui.theme.Spacing
import com.wnacgreader.app.ui.theme.appGlass
import com.wnacgreader.app.ui.theme.glassSolidColor

private enum class HomeTab(val label: String) {
    RECOMMEND("推荐"),
    CATEGORY("分类"),
    RANKING("排行"),
}

/**
 * 首页：顶部固定搜索栏 + 三个 tab。
 *
 * 搜索栏是**假的输入框**（点了跳转到搜索页）而不是内联搜索 ——
 * 搜索页有联想词和结果列表，塞进首页会把三个 tab 都挤没。
 */
@Composable
fun HomeScreen(
    container: AppContainer,
    imgDomains: List<String>,
    onAlbumClick: (AlbumBrief) -> Unit,
    onSearchClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    /**
     * 三个内部 tab 用 **pager** 而不是裸 `when`，而且**这一层就是可滑的那一层**。
     *
     * ## 为什么不能用裸 `when`
     *
     * `when` 切走时会把整棵子树销毁，而且**外层没有任何 `SaveableStateProvider`
     * 接着它** —— 「保存 → 恢复」这条路压根不存在，所以翻到第 5 页、切走再切回来
     * 必然回到顶部。pager 会给每一页套上这个 provider，而
     * `rememberLazyGridState` / `rememberLazyListState` 本来就是 `rememberSaveable` 的。
     *
     * ## ⚠️ 恢复的前提
     *
     * 要求**每一页的滚动 state 都在任何提前返回之前无条件声明**。
     * `RecommendPane` 的 list state 早先声明在 `else ->` 分支里，正好踩了这个坑
     * （表现就是"推荐切走再回来回到顶部"），已经提到函数顶部了。
     *
     * ## 手势归属（2026-09-18 反转）
     *
     * 横滑**只切这一层** —— 底部四个大 tab 那个 pager 是 `userScrollEnabled = false`。
     * 和 tab-pager 改造那一版正好相反：那时外层可滑、这一层
     * `userScrollEnabled = false`（因为可滑的嵌套 pager 会抢走外层的手势）。
     *
     * ## `visited` 门禁
     *
     * 三页全部常驻组合（`beyondViewportPageCount` 给满），位置和状态由 `remember`
     * 的原生语义保住，不经过任何隐式恢复。
     *
     * 但没访问过的页只渲染空 `Box` —— 否则 `BrowseViewModel` / `RankingViewModel`
     * 会在**启动时**就被创建、各发一次请求。这个项目的接口是限流敏感的
     * （见 `docs/rate-limit.md`），不能让中间页白白初始化。
     *
     * 门禁的登记时机和「点跨页 tab 时中间页只是路过」那个坑，都在
     * [`TabPager`] 的 KDoc 里 —— 两个页面共用同一套。
     */
    val tabPager = rememberTabPager(HomeTab.entries.size)

    // 「更多」跳过来时要选中的分类。用 null 表示没有待处理项，
    // 分类 id 从 0 起，所以不能用 0 当哨兵
    var pendingCateId by remember { mutableStateOf<Int?>(null) }

    Column(modifier.fillMaxSize()) {
        SearchEntry(onClick = onSearchClick)

        // PrimaryTabRow 而不是已废弃的 TabRow。
        //
        // ⚠️ 保持与 `ShelfScreen` **逐字一致**（同样的 `divider = {}` + 同样的
        // `containerColor = background`）：首页和书架是同一层级的同类控件，
        // 一个用下划线、另一个用胶囊就会显得是两个东西。
        // 曾经试过 `SecondaryTabRow`（选中标签背后一块 `secondaryContainer` 胶囊）——
        // 它的问题是和上面那条**同样是整胶囊**的搜索框垂直叠在一起，两个圆润形状
        // 同尺寸摞着，读起来像两条重复的横杠；细下划线才和搜索框拉得开层级。
        //
        // ⚠️ `divider = {}` 不能省：这两个 API 默认都会在 tab 条底部画一条
        // **通栏 HorizontalDivider**，横穿整个屏幕宽度，看起来就是一条
        // 跟选中项无关的下划线。去掉之后 tab 条直接浮在页面底色上。
        //
        // ⚠️ `containerColor` 也不能省：默认值是 `surface`（同样是页面底色），
        // 但显式传 `background` 才与书架对齐，也不依赖两个槽位恰好同档这个巧合。
        PrimaryTabRow(
            selectedTabIndex = tabPager.index,
            divider = {},
            containerColor = MaterialTheme.colorScheme.background,
        ) {
            HomeTab.entries.forEachIndexed { index, item ->
                Tab(
                    selected = tabPager.index == index,
                    onClick = { tabPager.select(index) },
                    text = { Text(item.label) },
                    // ⚠️ 这两个必须显式传。`Tab` 的 `unselectedContentColor` 默认**等于**
                    // `selectedContentColor` —— 不传的话三个标签全是主色，分不出选中的是哪个。
                    selectedContentColor = MaterialTheme.colorScheme.primary,
                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        HorizontalPager(
            state = tabPager.pager,
            userScrollEnabled = true,
            beyondViewportPageCount = HomeTab.entries.size - 1,
            key = { HomeTab.entries[it].name },
            modifier = Modifier.weight(1f),
        ) { page ->
            if (page !in tabPager.visited) {
                // 没访问过：不组合内容 = 不创建 ViewModel = 不发请求
                Box(Modifier.fillMaxSize())
                return@HorizontalPager
            }
            when (HomeTab.entries[page]) {
                // 每个 tab 的 ViewModel 只在**首次切到**时创建，之后随 Activity 复用，
                // 切回来不重新请求。
                HomeTab.RECOMMEND -> RecommendPane(
                    viewModel = viewModel(factory = HomeViewModel.factory(container.browseRepo)),
                    imgDomains = imgDomains,
                    onAlbumClick = onAlbumClick,
                    onMore = { section ->
                        pendingCateId = section.cate_id
                        tabPager.select(HomeTab.CATEGORY.ordinal)
                    },
                )

                HomeTab.CATEGORY -> {
                    val browseViewModel: BrowseViewModel =
                        viewModel(factory = BrowseViewModel.factory(container))
                    // 从「更多」跳进来时把分类选上；VM 是懒创建的，所以不能直接在外面设。
                    // 这一页是在 pager 滑过来的过程中才进入组合的，所以 pendingCateId
                    // 一定还没被消费掉。
                    LaunchedEffect(pendingCateId) {
                        pendingCateId?.let {
                            browseViewModel.selectCate(it)
                            pendingCateId = null
                        }
                    }
                    BrowseScreen(
                        viewModel = browseViewModel,
                        imgDomains = imgDomains,
                        onAlbumClick = onAlbumClick,
                    )
                }

                HomeTab.RANKING -> RankingScreen(
                    viewModel = viewModel(factory = RankingViewModel.factory(container)),
                    imgDomains = imgDomains,
                    onAlbumClick = onAlbumClick,
                )
            }
        }
    }
}

/**
 * 首页顶部的搜索入口：M3 搜索输入框的样式，**只读**，点了跳转到搜索页。
 *
 * ## 为什么不是 M3 的 `SearchBar` / `SearchBarDefaults.InputField`
 *
 * 那两套 API 的**前提都是「就地展开」**：点击 → `expanded = true` → 在同一屏里
 * 弹出结果层。`material3 1.5.0-alpha28` 里唯一还推荐用的组合是
 * `SearchBar` + `SearchBarState` + `ExpandedFullScreenSearchBar`，
 * 而我们要的恰恰是**不展开**（搜索页有联想词和结果列表，内联展开会把三个 tab 挤没）。
 *
 * 把 `expanded` 钉死为 `false` 也能用，但那条路走的正是 alpha28 标了
 * **deprecated** 的重载（编译会一直报两条弃用警告），而它们的替代品我们一次都用不上。
 *
 * 所以这里改成：**用 M3 搜索框自己的 token 画一个可点的 `Surface`** ——
 * 形状取 `SearchBarDefaults.inputFieldShape`、底色取 M3 搜索框的容器槽位
 * `surfaceContainerHigh`、高度取 `SearchBarDefaults.InputFieldHeight`。
 * 观感和真的 `InputField` 收起态**逐像素一致**（那三样就是它自己的取值），
 * 但不背弃用 API，也完全不碰那套展开状态机 —— 顺带消掉了「点一下会不会弹键盘」这个未知数。
 *
 * ⚠️ 形状**故意不取 `AppShapes`**：搜索框是一枚**整胶囊**（M3 的 `CornerFull`），
 * 而项目那套圆角阶梯是「越小越方」（标签 6 / 卡片 12 / 弹层 20），里面没有这一档。
 *
 * ## 液态玻璃
 *
 * 走的是**玻璃壳**（`appGlass` 不传源层），与顶栏那些图标键同一档 ——
 * 拿到半透明底 + 高光边 + 外/内阴影。
 *
 * ⚠️ **它没有真模糊，而且这不是遗漏**。玻璃只能模糊**它底下**的内容，而首页的
 * 头部（搜索框 + tab 行）在布局流里、内容在它下面，封面滚不到它底下。要让封面滚过去
 * 得把整个头部改成浮层，但那样在**分类 / 排行**两页上不成立：那两页的 `ListToolbar`
 * 钉在列表**上方**（`BrowseScreen` / `RankingScreen` 里的 `Column { ListToolbar; 列表 }`），
 * 列表视口永远在工具条之下，封面永远到不了搜索框底下。真要做就得把 `ListToolbar`
 * 也改成浮层、把它的高度并进列表的顶部内边距 —— **参照实现里没有对应做法**
 * （AVBox 首页既没有 tab 行也没有列表工具条），属于自造机制，所以没有做。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchEntry(onClick: () -> Unit) {
    val shape = SearchBarDefaults.inputFieldShape
    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            // 上 8 / 下 12：**下边留得比上边多**是刻意的 —— 下面紧挨着 tab 条，
            // 两个横条贴太近会读成一条。
            .padding(
                start = Spacing.lg,
                end = Spacing.lg,
                top = Spacing.sm,
                bottom = Spacing.md,
            )
            // 48dp：`.claude/rules/ui-design.md` 里「工具条 / 搜索条高 48dp」那一档。
            // ⚠️ 原来这里是 M3 的 `SearchBarDefaults.InputFieldHeight`（**56dp**）——
            // 偏离的是**我们自己的规范**，不是参照实现（参照实现那个还更矮，但它不是 M3）。
            .height(Sizes.ToolbarHeight)
            .appGlass(
                shape = shape,
                bodyColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            ),
        shape = shape,
        color = glassSolidColor(MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = Spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(Sizes.IconRow),
            )
            Text(
                text = "搜索作品",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = Spacing.md),
            )
        }
    }
}
