package com.nekotoon.app.ui.nav

import android.Manifest
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.nekotoon.app.data.api.dto.AiMod
import com.nekotoon.app.data.download.needsNotificationAsk
import com.nekotoon.app.data.prefs.WorkMode
import com.nekotoon.app.data.repo.AccountState
import com.nekotoon.app.data.update.UpdateDownload
import com.nekotoon.app.di.AppContainer
import com.nekotoon.app.ui.ai.AiCenterScreen
import com.nekotoon.app.ui.ai.AiCenterViewModel
import com.nekotoon.app.ui.common.AppSnackbarHost
import com.nekotoon.app.ui.common.LibraryIds
import com.nekotoon.app.ui.common.LocalActiveTab
import com.nekotoon.app.ui.common.LocalBottomBarOverlap
import com.nekotoon.app.ui.common.LocalContentStartInset
import com.nekotoon.app.ui.common.LocalGoCached
import com.nekotoon.app.ui.common.LocalGoHome
import com.nekotoon.app.ui.common.LocalLibraryIds
import com.nekotoon.app.ui.common.LocalDownloadDetail
import com.nekotoon.app.ui.common.LocalMorphFlight
import com.nekotoon.app.ui.common.LocalNotifier
import com.nekotoon.app.ui.common.LocalWorkMode
import com.nekotoon.app.ui.common.MorphFlight
import com.nekotoon.app.ui.common.MorphFlightOverlay
import com.nekotoon.app.ui.common.WorkModeDialog
import com.nekotoon.app.ui.common.contentFrame
import com.nekotoon.app.ui.common.coverMorphKey
import com.nekotoon.app.ui.common.rememberChromeScrollConnection
import com.nekotoon.app.ui.common.switchTo
import com.nekotoon.app.ui.common.tagMorphKey
import com.nekotoon.app.ui.detail.DetailScreen
import com.nekotoon.app.ui.detail.DetailViewModel
import com.nekotoon.app.ui.downloads.DownloadsScreen
import com.nekotoon.app.ui.downloads.DownloadsViewModel
import com.nekotoon.app.ui.home.HomeScreen
import com.nekotoon.app.ui.inbox.InboxScreen
import com.nekotoon.app.ui.inbox.InboxViewModel
import com.nekotoon.app.ui.reader.ReaderScreen
import com.nekotoon.app.ui.reader.ReaderViewModel
import com.nekotoon.app.ui.reader.SeriesSession
import com.nekotoon.app.ui.search.SearchScreen
import com.nekotoon.app.ui.search.SearchViewModel
import com.nekotoon.app.ui.settings.SearchContentBlocks
import com.nekotoon.app.ui.settings.SettingsDetailScreen
import com.nekotoon.app.ui.settings.SettingsPanes
import com.nekotoon.app.ui.settings.SettingsSection
import com.nekotoon.app.ui.settings.SettingsViewModel
import com.nekotoon.app.ui.shelf.SHELF_CACHED_TAB
import com.nekotoon.app.ui.shelf.ShelfScreen
import com.nekotoon.app.ui.shelf.ShelfViewModel
import com.nekotoon.app.ui.theme.GlassBackdropBandMargin
import com.nekotoon.app.ui.theme.LocalGlass
import com.nekotoon.app.ui.theme.LocalImmersiveView
import com.nekotoon.app.ui.theme.LocalWindowWidth
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.WindowWidth
import com.nekotoon.app.ui.theme.appGlass
import com.nekotoon.app.ui.theme.cardContainer
import com.nekotoon.app.ui.theme.glassActive
import com.nekotoon.app.ui.theme.glassNeutralBody
import com.nekotoon.app.ui.theme.glassPressExpand
import com.nekotoon.app.ui.theme.glassSolidBorder
import com.nekotoon.app.ui.theme.glassSolidColor
import com.nekotoon.app.ui.theme.tabletLayout
import com.nekotoon.app.ui.update.UpdateSheet
import com.nekotoon.app.ui.update.UpdateUiState
import com.nekotoon.app.ui.update.UpdateViewModel
import com.nekotoon.app.ui.uploader.UploaderScreen
import com.nekotoon.app.ui.uploader.UploaderViewModel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

object Routes {
    /**
     * NavHost 的根：一个**全屏透明、不渲染任何内容**的空壳。
     *
     * 四个 tab 归 `HorizontalPager` 管、在 NavHost **之下**；导航层只剩二级页。
     * 但 `NavHost` 必须有个 `startDestination`，于是留这个空壳占位 ——
     * 它同时兼任「当前没有二级页」的判据（`currentRoute == SHELL` 就是 tab 层），
     * 比 `previousBackStackEntry == null` 可靠。
     *
     * ⚠️ 它刻意**不消费触摸**：Compose 的命中测试只收集带 pointer input 的节点，
     * 空 Box 不在其中，所以事件会穿透到下面的 pager 和底栏。
     */
    const val SHELL = "shell"

    // 二级页 —— 带返回，不显示底栏。⚠️ 以下几条都是 **pattern**，不能直接
    // 交给 `navigate()`，一律走 [detail] / [reader] / [search] / [uploader] 那几个 builder。
    /**
     * ⚠️ 它的 `{kw}` 是占位符。直接 `navigate(SEARCH)` 会让 kw 取到字面量 `"{kw}"`，
     * 覆盖掉下面 `navArgument` 的空串默认值，搜索页于是带着这个词自动搜一把。
     * 首页那条路径用 `[search]()`（裸 `"search"`）。
     */
    const val SEARCH = "search?kw={kw}&fill={fill}"
    const val DETAIL = "detail/{aid}"
    const val READER = "reader/{aid}?page={page}&sid={sid}&cachedOnly={cachedOnly}"
    const val UPLOADER = "uploader/{uid}?name={name}"

    /**
     * 设置的二级页。`{section}` 是 [com.nekotoon.app.ui.settings.SettingsSection.id]。
     *
     * 它的 `SettingsViewModel` 由 `AppNavHost` 在**这一层**建一次、两处共用
     * （见那里的注释）—— 不再用 `getBackStackEntry`，因为 `settings` 已经不是路由了。
     */
    const val SETTINGS_SECTION = "settings/{section}"

    /**
     * 「下载」的**影子路由**。
     *
     * 底栏那个「下载」tab 归 pager 了，但详情页那行下载状态仍然需要
     * **压在详情之上** push 一个下载页 —— 返回时该回到详情，而不是退回 tab 层。
     * 所以另开一条只被 push 的路由，复用同一个 [DownloadsScreen]。
     *
     * ⚠️ 它会与 pager 里那一页**共用同一个 `DownloadsViewModel` 实例**
     * （两处都走 `viewModel(factory = …)`，作用域是 Activity，按类名做 key）。
     * 这是**收益不是 bug** —— 多选态两边天然一致。别"修"成两个实例。
     */
    const val DOWNLOADS_PAGE = "downloads_page"
    const val AI_CENTER = "ai_center?mod={mod}"
    const val INBOX = "inbox"

    fun aiCenter(mod: String = "mtr") = "ai_center?mod=$mod"

    fun detail(aid: Long) = "detail/$aid"

    fun settingsSection(section: SettingsSection) = "settings/${section.id}"

    /**
     * [page] 是**目标页下标**（从 0 起），null 表示按保存的进度继续。
     *
     * 从详情页的预览缩略图点进来时带它 —— 那时用户的意图是「我要看这一页」，
     * 不该被阅读进度拽回上次的位置。
     */
    fun reader(
        aid: Long,
        page: Int? = null,
        sid: Long? = null,
        cachedOnly: Boolean = false,
    ): String {
        val query = listOfNotNull(
            page?.let { "page=$it" },
            sid?.let { "sid=$it" },
            if (cachedOnly) "cachedOnly=true" else null,
        )
        return if (query.isEmpty()) "reader/$aid" else "reader/$aid?" + query.joinToString("&")
    }

    /**
     * 带关键词进搜索页。不传 [kw] 就是首页搜索框那条路径 —— 进去是空输入框。
     *
     * ⚠️ **必须 [Uri.encode]**。标签里会出现 `/`、空格、`&`、`#`
     * （实测有「空気系☆漢化」「[中国翻訳]」这类），
     * 不编码的话 `&` 会被当成参数分隔符、`/` 会被当成路径分隔符，
     * 导航要么匹配不上、要么把关键词截断。
     */
    fun search(kw: String? = null, fillOnly: Boolean = false) = when {
        kw.isNullOrBlank() -> "search"
        // `fill=true`：只把词填进输入框、不自动搜（详情页标题弹窗那条路）
        fillOnly -> "search?kw=${Uri.encode(kw)}&fill=true"
        else -> "search?kw=${Uri.encode(kw)}"
    }

    /**
     * 投稿者的作品页。
     *
     * [name] 只为了顶栏**第一帧**就能显示 —— 接口要等第一页回来才知道是谁。
     * 与控制符 / `/` 同名的名字必须编码，理由同 [search]。
     */
    fun uploader(uid: Long, name: String) =
        if (name.isBlank()) "uploader/$uid" else "uploader/$uid?name=${Uri.encode(name)}"

    const val ARG_AID = "aid"
    const val ARG_PAGE = "page"
    const val ARG_SID = "sid"
    const val ARG_CACHED_ONLY = "cachedOnly"

    /** [ARG_SID] 的默认值：不是合集的一话。 */
    const val NO_SERIES = -1L
    const val ARG_SECTION = "section"
    const val ARG_KW = "kw"
    const val ARG_FILL = "fill"
    const val ARG_UID = "uid"
    const val ARG_NAME = "name"
    const val ARG_MOD = "mod"

    /** [ARG_PAGE] 的默认值，表示「没有指定起始页」。页下标从 0 起，所以负数可以当哨兵。 */
    const val NO_START_PAGE = -1
}

// `Tab` / `TABS` 移到了 `NavTabs.kt` —— 底部胶囊与宽屏的左侧导航栏共用同一份定义。

/** [TABS] 里「首页」那一页的下标，返回键要回到它。 */
private const val HOME_PAGE = 0

/** [TABS] 里「书架」那一页的下标。下载页右端那枚「已缓存」要切到它。 */
private const val SHELF_PAGE = 1

/**
 * 二级页的转场：**从右侧短距离推入**。
 *
 * 位移量只有 `it / 8` 而不是整屏 —— 整屏滑动在 240ms 内走完会显得很赶，
 * 而且被盖住的那一层反向移 1/8 形成的**视差**已经足够表达层级。
 *
 * ## 为什么必须配这四个参数 ★
 *
 * Navigation Compose 的默认值是 `fadeIn(tween(700))` / `fadeOut(tween(700))`，
 * 而且**四个方向完全一样** —— 前进和返回看起来没区别，用户无法从动画判断
 * 自己是「深入一层」还是「退回上一层」。700ms 也远超 M3 的推荐上限（500ms）。
 *
 * ⚠️ **位移和透明度都来自 `motionScheme`，是弹簧** —— 2026-10-14 一度换成 FlClash
 * 那条 450ms 的 tween（`Curves.easeInOutCubicEmphasized` + 错峰淡入），但用户反馈
 * 「没有弹簧的感觉」，而 `motionScheme.standard()` 的 `defaultSpatialSpec` 本来就是
 * `spring(...)`，所以换回了这一版。**不要再为了「对齐某个参照实现」把它换成 tween。**
 *
 * ⚠️ **tab 层在 NavHost 之外，所以它不参与这里任何一个转场** ——
 * 详情页从这里推入时，下面的列表是**原地不动**的。这正是设计要的效果：
 * 返回时列表原样露出、滚动位置一字不差，不需要任何"禁用动画"的代码。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun pageTransitions(): PageTransitionSpec {
    // ⚠️ `MaterialTheme.motionScheme` 的 spec 是 `@Composable` 的，而
    // `NavHost` 的 `enterTransition` 那几个 lambda **不是** composable ——
    // 所以必须在这里读好、再捕获进 lambda。
    val scheme = MaterialTheme.motionScheme
    val spatial = scheme.defaultSpatialSpec<IntOffset>().withPixelThreshold()
    val popExitSpatial = scheme.fastSpatialSpec<IntOffset>().withPixelThreshold()
    val effects = scheme.defaultEffectsSpec<Float>()

    val quarter = { full: Int -> full / 4 }

    return PageTransitionSpec(
        // 前进：新页从右边 1/4 屏处滑进来（「左滑进入」），旧页同步往左让位
        enter = slideInHorizontally(spatial) { quarter(it) } + fadeIn(effects),
        exit = slideOutHorizontally(spatial) { -quarter(it) } + fadeOut(effects),
        // 退回：位移收敛对齐淡出时长，避免页面已透明但弹簧亚像素长尾仍在拦截触摸
        popEnter = slideInHorizontally(spatial) { -quarter(it) } + fadeIn(effects),
        popExit = slideOutHorizontally(popExitSpatial) { quarter(it) } + fadeOut(effects),
    )
}

// MotionScheme 构造的泛型 SpringSpec 默认 visibilityThreshold 为 null，
// 用在 IntOffset 上会按 0.01px 判定收敛，导致视觉停住后还空跑 ~230ms 占用触摸命中。
private fun FiniteAnimationSpec<IntOffset>.withPixelThreshold(): FiniteAnimationSpec<IntOffset> =
    if (this is SpringSpec<IntOffset> && visibilityThreshold == null) {
        spring(dampingRatio, stiffness, IntOffset.VisibilityThreshold)
    } else {
        this
    }

private fun NavBackStackEntry.morphKey(): String? = when (destination.route) {
    Routes.DETAIL -> arguments?.getLong(Routes.ARG_AID)?.let(::coverMorphKey)
    Routes.SEARCH -> tagMorphKey(arguments?.getString(Routes.ARG_KW).orEmpty())
    else -> null
}

/**
 * 一组页面转场：前进 / 退回两个方向各一对。
 *
 * 包成一个小类型只是为了让 [pageTransitions] 一次算出四个，
 * 而不是四个属性各自去读一遍 `MaterialTheme.motionScheme`。
 */
private class PageTransitionSpec(
    val enter: EnterTransition,
    val exit: ExitTransition,
    val popEnter: EnterTransition,
    val popExit: ExitTransition,
)

/**
 * 「再返回一次退出」的判定窗口。
 *
 * 2 秒是 Android 自己的默认量级（`Toast.LENGTH_SHORT` 也是这个数），
 * 用户不需要重新学习节奏。
 */
private const val EXIT_WINDOW_MS = 2000L

@Composable
fun AppNavHost(
    container: AppContainer,
    modifier: Modifier = Modifier,
    /** 首页按第二次返回时调用。由宿主 Activity 传入 `finish()`。 */
    onExit: () -> Unit = {},
) {
    val navController = rememberNavController()

    /**
     * 封面形变（点封面 → 展开进详情页）的状态机。
     *
     * 挂在**这一层**是因为它的两端跨了整棵树：来源是 tab 层里的卡片，去处是 `NavHost` 里的
     * 详情页，而飞行中的那张封面画在根 `Box` 的浮层上。三者只有在这一层才汇合。
     */
    val morphFlight = remember { MorphFlight() }
    val tablet = tabletLayout
    val immersiveView = LocalImmersiveView.current
    val shellPane: AlbumPaneState = viewModel()
    morphFlight.coverMorphEnabled = !immersiveView

    // 腿栈跟着导航栈对账（见 `MorphFlight.sync`）。**「在退场」由这里宣布**，
    // 不交给各页自己的 `BackHandler` —— 那个在退场动画期间仍然挂着，连按返回时会
    // 弹掉下一层却不给下一层留下任何收回的痕迹。
    //
    // ⚠️ 看的是**整条栈**（`currentBackStack`），不是栈顶：批量弹出（回首页 / 侧栏切 tab）
    //    要能看出中间被弹掉了哪些。
    LaunchedEffect(navController) {
        navController.currentBackStack.collect { entries ->
            morphFlight.sync(entries.mapNotNull { it.morphKey() })
        }
    }

    val lineState by container.lineManager.state.collectAsStateWithLifecycle()
    // 用户在设置页选的那条排第一（见 LinesUiState.orderedImgDomains）。
    // 全 App 只取 first()，所以用户的域名选择在这里生效。
    val imgDomains = lineState.orderedImgDomains

    // 工作场合模式：默认 MOSAIC（安全那一侧），DataStore 读到后再纠正
    val workMode by container.settings.workMode
        .collectAsStateWithLifecycle(initialValue = WorkMode.MOSAIC)
    val workModeAsked by container.settings.workModeAsked
        .collectAsStateWithLifecycle(initialValue = true)

    // 列表页封面角标要的本地状态：哪些收藏了、哪些下完了、哪些还在下载队列里。
    //
    // ⚠️ 数据源是**三条只读单表的轻量查询**，不是 `observeFavorites()` /
    // `observeDone()` / `observeQueue()` —— 那几条分别拖着 reading_progress /
    // browse_history 的依赖、和整行实体，接进这里会让「每翻一页」和「每下一页」
    // 都触发一次全局重组。
    // 理由写在 `LibraryDao.observeFavoriteIds` / `DownloadRepo.observeDoneIds` /
    // `DownloadRepo.observeQueuedIds` 上。
    val libraryIds by remember(container) {
        combine(
            container.shelfCoordinator.observeFavoriteIds(),
            container.downloadRepo.observeDoneIds(),
            container.downloadRepo.observeQueuedIds(),
        ) { favorites, cached, queued -> LibraryIds(favorites, cached, queued) }
    }.collectAsStateWithLifecycle(initialValue = LibraryIds())

    val scope = rememberCoroutineScope()

    /**
     * ⚠️ **必须提升到这一层建**。
     *
     * `SettingsViewModel.init` 有真实的副作用（整轮线路探测），所以全 App 只能有一个实例。
     * 早先靠 `navController.getBackStackEntry(Routes.SETTINGS)` 复用主页那一个 ——
     * settings 现在不是 destination 了，那么写会**直接抛 `IllegalArgumentException`**。
     *
     * 现在 pager 在 NavHost 之外，`viewModel()` 的作用域是 Activity，
     * 所以在这一层建一次、下面两处共用即可。
     */
    val settingsViewModel: SettingsViewModel =
        viewModel(factory = SettingsViewModel.factory(container))
    val inboxViewModel: InboxViewModel =
        viewModel(factory = InboxViewModel.factory(container))

    /**
     * ⚠️ **必须与 pager 里那一页拿到的是同一个实例**（`viewModel()` 的作用域是 Activity、
     * 按类名做 key —— 同 [Routes.DOWNLOADS_PAGE] 那条注释记的契约）。这里建一次、下面一处共用。
     *
     * 依赖它的是 `LocalGoCached`：那个动作要把「切到已缓存列」的请求投到**书架真正在用的**
     * 那个 VM 上。这条契约断了，症状是「按钮点了没反应」（请求投进了一个没人读的 VM）。
     */
    val shelfViewModel: ShelfViewModel = viewModel(factory = ShelfViewModel.factory(container))

    /**
     * 检查更新。**和 `SettingsViewModel` 同一条契约**：全 App 一个实例，在这一层建一次 ——
     * 弹层渲染在下面 [UpdateLayer]，手动触发在 `SettingsScreen` 那枚版本药丸，两处共用。
     *
     * 冷启动查一次就挂在这一层。**不要挪进 `ProxyGate`**：`AppNavHost` 只在门禁
     * `Allowed` 之后才组合，效果等价，却不用去动那道门禁。
     *
     * ⚠️ `LaunchedEffect(Unit)` 在**重新组合**时不会重跑（只在首次进入时跑一次），
     * 所以这确实是「每个进程一次」。`check(manual = false)` 自己还有一道
     * `AtomicBoolean` 护栏，两重保险。
     */
    val updateViewModel: UpdateViewModel = viewModel(factory = UpdateViewModel.factory(container))
    LaunchedEffect(Unit) { updateViewModel.check(manual = false) }

    /**
     * 全 App 唯一一条提示条（`AppSnackbarHost`）。发送入口经 [LocalNotifier] 下发。
     *
     * ⚠️ 宿主与发送都建在**这一层**、不建在页面里：像「就用这个文件夹」这种点完立刻
     * `onBack()` 的动作，页面级作用域会在提示条入场之前就被取消。挂 `AppNavHost` 的
     * `rememberCoroutineScope`（上面那个 `scope`）则不受页面进出影响。
     *
     * ⚠️ `notifier` 必须 `remember` —— 每次重组换一个新 lambda，会让所有读
     * `LocalNotifier` 的页面无谓重组。
     */
    val snackbarHostState = remember { SnackbarHostState() }
    val notifier: (String) -> Unit = remember {
        { message -> scope.launch { snackbarHostState.showSnackbar(message) } }
    }

    /**
     * 四个 tab。**这一层不接手势**（`userScrollEnabled = false`）—— 横滑归
     * 页面内的 tab，见 [com.nekotoon.app.ui.common.TabPager]。
     *
     * 它留在这里只为了两件事：**切 tab 的动画**（`switchTo` / 返回键的滑回首页），
     * 以及**常驻组合**带来的滚动位置保活。
     *
     * ## 全部常驻（`TABS.size - 1`）
     *
     * 四个页面从头到尾都在组合里。**不要为了省内存改小** —— 改小之后，点底栏
     * 切到没预组合的 tab 时，那一屏要在**动画进行中**首次组合，顿挫直接暴露在动画里。
     *
     * 代价是每一帧都要背着这几屏的测量与绘制，实测中位帧 9ms。
     * ⚠️ 这个数字**看着吓人其实是安全的**：这台设备
     * （`adb shell dumpsys display` 实测）当前跑在 **60Hz**，预算是 16.67ms。
     * 一度把它当成 120Hz（预算 8.33ms）来推断，绕了一大圈弯路 —— 别再犯。
     *
     * ## 冷启动落在哪一页
     *
     * 取设置里的「默认打开的页面」（`AppContainer.startTabAtLaunch`，同步读的）。
     * 按 `key` 反查下标而不是写死数字 —— 下标会随 tab 增删漂移。
     *
     * ⚠️ 进程被系统杀掉后重建时，`rememberPagerState` 自带的 saveable 恢复会**盖过**
     * `initialPage`，落在用户离开时那一页 —— 那正是想要的，不要去干预。
     *
     * ## 点下载通知进来时落在哪一页
     *
     * 同一个 `initialPage` 槽位，通知的请求**优先于**用户设置（`?:` 的关系，不是覆盖）。
     * ⚠️ 必须**同步读** `container.tabRequest.value` —— 理由同上，`initialPage` 只在首次
     * 组合求值。`MainActivity.onCreate` 在 `setContent` 之前就把它写好了，这里读得到。
     * 没有通知请求时这个表达式与改动前逐字等价。
     */
    val requestedTabKey = container.tabRequest.value.tabKey
    val pagerState = rememberPagerState(
        initialPage = (
            requestedTabKey?.let { key -> TABS.indexOfFirst { it.key == key }.takeIf { it >= 0 } }
                ?: TABS.indexOfFirst { it.key == container.startTabAtLaunch.key }
            ).coerceAtLeast(0),
        pageCount = { TABS.size },
    )

    val tabletTabs = if (tablet) rememberTabletTabMotion(pagerState) else null
    val tabletTabsNow = rememberUpdatedState(tabletTabs)
    val selectedTab = tabletTabs?.target ?: pagerState.currentPage
    val showTab: (Int) -> Unit = remember(pagerState, shellPane, scope) {
        { index ->
            val motion = tabletTabsNow.value
            if (motion != null) {
                shellPane.clearImmediately()
                motion.select(index)
            } else {
                scope.launch { pagerState.switchTo(index) }
            }
        }
    }
    val showHome: () -> Unit = remember(showTab) {
        {
            if (tabletTabsNow.value != null) {
                showTab(HOME_PAGE)
            } else {
                scope.launch { pagerState.animateScrollToPage(HOME_PAGE) }
            }
        }
    }

    /**
     * 通知请求的收尾（冷启动那条路）。
     *
     * 冷启动那一次已经体现在上面的 `initialPage` 里了，这里只把标记清掉。
     * 但有一条要补：**进程被回收后重建**时 pager 自带的 saveable 恢复会盖过 `initialPage`，
     * 而这次用户是点通知进来的，得再补一次 —— 判据 `index != currentPage` 让正常冷启动
     * 走成空操作，不会多出一段滑动。
     */
    LaunchedEffect(Unit) {
        val key = container.tabRequest.value.tabKey ?: return@LaunchedEffect
        container.consumeTabRequest()
        val index = TABS.indexOfFirst { it.key == key }
        if (index >= 0 && index != pagerState.currentPage) showTab(index)
    }

    /**
     * 热启动那条路（`MainActivity.onNewIntent`）：`AppNavHost` 已经在组合里，
     * `initialPage` 早就定死了，只能 `switchTo`。
     *
     * ⚠️ `drop(1)` 丢掉 `StateFlow` 重放的那个当前值 —— 它归上面那条管，
     * 两边都处理会重复切一次。
     *
     * 三件事与 `LocalGoCached` 逐字同形：弹掉二级页（用户可能正停在详情 / 阅读器上）、
     * 再切 tab。冷启动那条不需要弹 —— 那时根本没有二级页。
     */
    LaunchedEffect(Unit) {
        container.tabRequest.drop(1).collect { request ->
            val key = request.tabKey ?: return@collect
            container.consumeTabRequest()
            val index = TABS.indexOfFirst { it.key == key }
            if (index < 0) return@collect
            // 落点在别的 tab 上，飞回去没有意义（同 `onBackToHome`）
            morphFlight.clear()
            navController.popBackStack(Routes.SHELL, inclusive = false)
            showTab(index)
        }
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val accountState by settingsViewModel.account.collectAsStateWithLifecycle()
    val unreadInboxCount by container.inboxRepo.unreadCount.collectAsStateWithLifecycle()

    LaunchedEffect(accountState, currentRoute) {
        when (accountState) {
            is AccountState.LoggedIn -> {
                if (currentRoute == null || currentRoute == Routes.SHELL || currentRoute == Routes.AI_CENTER) {
                    container.inboxRepo.refreshUnread()
                }
            }
            AccountState.LoggedOut -> container.inboxRepo.reset()
            AccountState.Unknown -> Unit
        }
    }

    /**
     * 当前是不是停在 tab 层（没有二级页压着）。
     *
     * ⚠️ `null` 是 `NavHost` 首次组合**之前**那一帧，必须当成 tab 层 ——
     * 否则首帧底栏不显示，会看到它"弹"出来一下。
     */
    val atTabLevel = currentRoute == null || currentRoute == Routes.SHELL

    /**
     * 底栏胶囊自己的进出态。
     *
     * ⚠️ **和 [atTabLevel] 分开是必须的**：底栏改成滑出之后，它在退场动画那一段里
     * **还在屏幕上**，而 `LocalBottomBarOverlap` 要认的是「还在不在场」，
     * 不是「该不该在」（见下面那处 `when`）。
     */
    /**
     * 底栏**因导航**而有的进出态（有没有二级页压上来）。
     *
     * ⚠️ **只服务 `LocalBottomBarOverlap`**，与 [tabBarState] 的分工见下面那处 `when`。
     */
    val tabBarNavState = remember { MutableTransitionState(atTabLevel) }
    tabBarNavState.targetState = atTabLevel

    /** 底栏**因滚动**而藏起来了没。开关关着时它恒为 `false`（那条连接压根不挂）。 */
    val chromeHidden = remember { mutableStateOf(false) }

    // 切 tab、以及从二级页回到 tab 层时，都回到「显示」—— 不然会出现「切过去底栏就不见了、
    // 用户找不到页签入口」这种死角。
    LaunchedEffect(pagerState.currentPage) { chromeHidden.value = false }
    LaunchedEffect(atTabLevel) { if (atTabLevel) chromeHidden.value = false }

    /**
     * 底栏胶囊自己的进出态 = **导航 ∧ 没被滚动藏起来**。
     *
     * ⚠️ **和 [tabBarNavState] 拆成两个是必须的**，两个消费方要的不是同一件事：
     * - `AnimatedVisibility` 要的是「此刻该不该在屏幕上」→ 用这个（含滚动那一半）
     * - `LocalBottomBarOverlap` 要的是「因导航在场的时长」→ 用 [tabBarNavState]。
     *   它最终落在四个 tab 页滚动容器的 `contentPadding.bottom` 上，**滚动期间绝不能动**，
     *   否则每滚一下就重排一次列表；而二级页转场那一段又必须保住 76dp
     *   （那时 tab 层还露在 1/4 屏之外）。
     */
    val tabBarState = remember { MutableTransitionState(atTabLevel) }
    tabBarState.targetState = atTabLevel && !chromeHidden.value

    /** 主底栏随滚动收起（设置 → 主题）。默认关。 */
    val chromeAutoHide by settingsViewModel.chromeAutoHide.collectAsStateWithLifecycle()
    val chromeThresholdPx = with(LocalDensity.current) { Sizes.NavBarOverlap.toPx() }
    val chromeConnection = rememberChromeScrollConnection(chromeHidden, chromeThresholdPx)

    // ⚠️ **窗口尺寸一变（旋转 / 自由窗口缩放），在飞的形变整个作废。**
    //    形变的两端都是**屏幕绝对坐标的快照**（来源那一行的 `boundsInWindow`、落点的整屏矩形），
    //    换了方向之后它们指向的位置已经不存在了 —— 留着会让返回时朝一个错的矩形收缩。
    //    （落定之后**还继续被裁**那条更严重的症状，已在 `Modifier.sectionMorph` 里单独修掉。）
    //
    //    ⚠️ 量的是**布局出来的实际尺寸**，不是 `LocalConfiguration` 的屏幕宽：
    //    后者是分档专用的（`LayoutGuardTest` 钉着），而且 `Configuration` 是原地改的，
    //    拿它当 `LaunchedEffect` 的 key 未必认得出变化。
    //    ⚠️ 上一次的尺寸存在**普通数组**里，不放 `mutableStateOf` —— 那会让每次布局都
    //    多一趟重组；这里唯一该触发重组的写是 `clear()` 里那个 `token`。
    val lastWindowSize = remember { intArrayOf(0, 0) }

    /**
     * 返回键。
     *
     * - **非首页 tab** → 滑回首页。这里**该有**动画：用户看到的是"滑回首页"，
     *   而不是屏幕抽换。
     * - **首页** → 两次确认才退出。在这之前按返回会**直接退出**，没有确认，
     *   误触的代价是重新冷启动一次。
     *
     * ⚠️ `enabled = atTabLevel` 是关键：有二级页时关掉，让 NavController
     * 自己的回调处理 pop —— 否则会抢掉详情页 / 搜索页 / 阅读器的返回。
     *
     * 用 `Toast` 而不是 Snackbar：这一层没有 `SnackbarHost`，加一个会和底栏的
     * 位置纠缠；而且这条提示是**瞬时**的，不需要操作入口。
     */
    var lastBackAt by remember { mutableLongStateOf(0L) }
    val context = LocalContext.current
    BackHandler(enabled = atTabLevel && shellPane.aid == null) {
        when {
            selectedTab != HOME_PAGE -> showHome()

            SystemClock.elapsedRealtime() - lastBackAt < EXIT_WINDOW_MS -> onExit()

            else -> {
                lastBackAt = SystemClock.elapsedRealtime()
                Toast.makeText(context, "再返回一次退出", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // 液态玻璃：底栏那条带。玻璃本身在 `TabBar` 里画（见它的 KDoc），这里只负责
    // 给它**录源层** —— 玻璃要模糊的就是底下滚过去的那层内容。
    val glass = LocalGlass.current
    val glassOn = glass.enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    // ⚠️ 源层要先自己铺一遍页面底色再 `drawContent()`：四个 tab 页**自己都不铺底**
    // （底色来自 `Scaffold` 的 `containerColor`），源层不补这一笔，玻璃里会是一片透明。
    // ⚠️ 这个 lambda 必须 `remember` —— 它的身份是 `rememberLayerBackdrop` 的 key 之一，
    // 每次重组换一个新实例就会把源层整个作废重录。
    val backdropBg = MaterialTheme.colorScheme.background
    val glassBackdrop = rememberLayerBackdrop(
        onDraw = remember(backdropBg) { { drawRect(backdropBg); drawContent() } },
    )

    // 只录底栏那一条带，不录整屏。带高 = 胶囊自己占的 + 一段模糊余量
    // （余量用于让模糊在四边采得到像素，见 `GlassBackdropBandMargin`）。
    // ⚠️ **不含导航栏 inset** —— 源层是 pager（它已经被 `inner` 让出了那一截），
    // 从 pager 底边往上量就是胶囊所在的位置。
    // ⚠️ 前提是**采样这个 backdrop 的玻璃控件全部落在带内** —— 现在只有底栏一个。
    // 以后往页面中段再加玻璃面，要么同步扩这条带，要么让它走 `emptyBackdrop()`。
    val density = LocalDensity.current
    val bandHeightPx = with(density) { (Sizes.NavBarOverlap + GlassBackdropBandMargin).toPx() }
    val glassBandBounds: (Size) -> Rect? = remember(bandHeightPx) {
        { size -> Rect(0f, size.height - bandHeightPx, size.width, size.height) }
    }

    // 首次启动先问清楚显示级别 —— 这一步必须在任何图片请求之前
    if (!workModeAsked) {
        WorkModeDialog(
            onChoose = { mode -> scope.launch { container.settings.setWorkMode(mode) } },
        )
    }

    val wide = LocalWindowWidth.current != WindowWidth.COMPACT
    val railSpace = when {
        tablet -> Sizes.NavRailWidth
        wide -> Sizes.NavRailWidth + Spacing.md * 2
        else -> 0.dp
    }
    val albumNavigation = remember(navController, showHome, shellPane) {
        AlbumNavigation(container, navController) {
            if (tabletTabsNow.value == null) shellPane.select(null)
            morphFlight.clear()
            navController.popBackStack(Routes.SHELL, inclusive = false)
            showHome()
        }
    }

    CompositionLocalProvider(
        LocalWorkMode provides workMode,
        LocalLibraryIds provides libraryIds,
        LocalDownloadDetail provides { aid -> container.detailRepo.detail(aid) },
        // 底栏可见时页面要让出的高度。二级页没有底栏，那边是 0（见 CompositionLocal 的说明）。
        //
        // ⚠️ 阅读器是第三种：它在阅读器里**没有**底栏胶囊，但底部压着「信息行 + 底栏」两条
        // 浮起面 —— 让位高度按那一摞算，否则提示条（`NoticeLayer` 也读这个值）会盖住进度条。
        //
        // ⚠️ 判据是 [tabBarNavState]（**只含导航那一半**），不是 [tabBarState]：
        // 后者现在还会因「滚动收起」而变，而它最终落在四个 tab 页滚动容器的
        // `contentPadding.bottom` 上 —— 跟着滚动变就是每滚一下就重排一次列表。
        // 用导航态则两件事同时成立：转场那一段照旧保住 76dp（那时 tab 层还露在 1/4 屏之外），
        // 而底栏被滚动藏起来时它**纹丝不动**（列表底部仍留 76dp，只有滚到底才看得见）。
        // `currentState || targetState` 读作「因导航在场，或者正在离场」。
        // 宽屏走左侧导航栏，只有阅读器需要给底部控制栏留位。
        // 导航栏占的是**宽度**，走 `LocalContentStartInset`，**不经这个 CompositionLocal**
        // —— 这个只管「浮层压在内容上的高度」。
        LocalBottomBarOverlap provides when {
            tablet && currentRoute == Routes.READER -> Sizes.TabletReaderBarHeight + Spacing.xl
            wide || (atTabLevel && shellPane.aid != null) -> if (currentRoute == Routes.READER) Sizes.ReaderChromeOverlap else 0.dp
            tabBarNavState.currentState || tabBarNavState.targetState -> Sizes.NavBarOverlap
            currentRoute == Routes.READER -> Sizes.ReaderChromeOverlap
            else -> 0.dp
        },
        LocalContentStartInset provides railSpace,
        LocalGoHome provides albumNavigation.onHome,
        LocalNotifier provides notifier,
        // 下载页右端那枚「已缓存」。**三件事缺一不可**（同上面 LocalGoHome 那句「两件事都要做」）：
        //   ① 告诉书架落到「已缓存」那一列 —— 它自己的内层 pager 不在这一层，够不着，
        //      所以只能把请求投给它的 ViewModel；
        //   ② 弹掉所有二级页 —— 影子路由（设置 → 存储 → 去下载页管理）那条路上，
        //      少了它就会「切了 tab 但二级页还压在上面」= 点了没反应；tab 层它是 no-op；
        //   ③ 切到书架 tab。
        LocalGoCached provides {
            shelfViewModel.requestTab(SHELF_CACHED_TAB)
            morphFlight.clear()  // 同上：落点在书架上，飞过去没有意义
            navController.popBackStack(Routes.SHELL, inclusive = false)
            showTab(SHELF_PAGE)
        },
        LocalMorphFlight provides if (tablet) null else morphFlight,
    ) {
        // ⚠️ 三层的**声明顺序就是叠放顺序**，不能调：
        //   ① Scaffold（tab 层）在下
        //   ② 浮起的底栏胶囊 —— 它压在 tab 层**之上**（不是 `bottomBar` 槽），
        //      内容才会从胶囊底下滚过去；那是液态玻璃的前提，见 `TabBar` 的 KDoc
        //   ③ NavHost（二级页）盖住底栏 —— 这样底栏是"沉到详情页下面"，
        //      而不是"从详情页上面滑过去"（后者会看到一条栏横穿详情页）
        Box(
            modifier.fillMaxSize().onSizeChanged { size ->
                // 首次布局不算「变了」（上一笔是 0）—— 那时形变栈本来就空，判了也只是白 `clear()`。
                val resized = lastWindowSize[0] != 0 &&
                    (lastWindowSize[0] != size.width || lastWindowSize[1] != size.height)
                lastWindowSize[0] = size.width
                lastWindowSize[1] = size.height
                if (resized) morphFlight.clear()
            },
        ) {

            Scaffold(
                modifier = Modifier.fillMaxSize(),
                // ⚠️ `bottomBar` 槽**故意留空**：底栏改成了下面那个浮层。
                // 槽里放东西的话 `Scaffold` 会把 pager 顶上来，内容就滚不到胶囊底下了。
                // 留空之后 `inner.bottom` = 导航栏 inset，页面再各自加 `LocalBottomBarOverlap`。
                bottomBar = {},
            ) { inner ->
                val layoutDirection = LocalLayoutDirection.current
                val statusTopInset = inner.calculateTopPadding()
                // ⚠️ tab 层的四页看到的让位量必须**恒定** —— 它们的底栏永远在场
                //    （二级页压上来时它们是整页被盖住，不是自己少了一条底栏）。
                //    而外层那个值在二级页进出时会在 0 / 76dp 之间跳，这几页的
                //    `contentPadding` 就跟着跳、列表在**被盖住的那段时间里**悄悄重排：
                //    用户停在列表底部时最明显 —— 回来发现位置变了。这里钉成 tab 层的恒定值。
                CompositionLocalProvider(
                    // 宽屏没有底部胶囊，四页不需要底部让位。
                    LocalBottomBarOverlap provides if (wide) 0.dp else Sizes.NavBarOverlap,
                ) {
                    AlbumPanes(
                        navigation = albumNavigation,
                        imgDomains = imgDomains,
                        state = shellPane,
                        detailTopInset = if (immersiveView) statusTopInset else 0.dp,
                        active = atTabLevel,
                        modifier = Modifier.fillMaxSize()
                            .padding(
                                start = inner.calculateStartPadding(layoutDirection),
                                top = if (immersiveView) 0.dp else statusTopInset,
                                end = inner.calculateEndPadding(layoutDirection),
                                bottom = inner.calculateBottomPadding(),
                            )
                            .contentFrame(startInset = LocalContentStartInset.current),
                    ) { openAlbum ->
                        HorizontalPager(
                            state = pagerState,
                            // ★ 永远关掉。横滑归**页面内的 tab**（`TabPager`），这一层只保留
                            // 程序化切换的动画（点底栏 / 返回键滑回首页）。
                            userScrollEnabled = false,
                            // ★ 保持 1。往大改会让组合面积爆炸、UI 线程每帧多花好几毫秒，
                            // 理由见上面 pagerState 的注释（附实测数字）。
                            beyondViewportPageCount = TABS.size - 1,
                            key = { TABS[it].key },
                            // 液态玻璃的源层录在 **pager 自己**身上：pager 就是「底栏背后那层内容」。
                            // band 从 pager 的底边往上算，所以**不含导航栏 inset** —— 那一截
                            // 已经被 `inner` 让出去了（见上面 `bottomBar = {}` 的说明）。
                            // 沉浸式视图下首页需要出血到状态栏顶部，顶部 inset 改为按页分别消费。
                            modifier = Modifier
                                .fillMaxSize()
                                .then(tabletTabs?.pageModifier() ?: Modifier)
                                .then(
                                    if (!wide && chromeAutoHide && atTabLevel) {
                                        Modifier.nestedScroll(chromeConnection)
                                    } else {
                                        Modifier
                                    },
                                )
                                // ⚠️ 宽屏下没有底部胶囊 → 这条玻璃带**一个采样方都没有** → 整条不挂。
                                // （rail 是浮在左侧的独立件，不吃这个 backdrop。）
                                .then(
                                    if (glassOn && !wide) {
                                        Modifier.layerBackdrop(
                                            backdrop = glassBackdrop,
                                            recordBounds = glassBandBounds,
                                            pauseRecording = { pagerState.isScrollInProgress || !atTabLevel },
                                        )
                                    } else {
                                        Modifier
                                    },
                                ),
                        ) { page ->
                            // 返回键归属，见 `LocalActiveTab`。四页常驻组合，页面级的 BackHandler
                            // 必须知道现在是不是轮到自己 —— 否则书架的多选态切到下载页之后还会
                            // 继续吃返回键（退出的是一个看不见的界面）。
                            val activeHere = page == pagerState.currentPage && atTabLevel
                            val nonImmersiveTabMod = if (immersiveView) {
                                Modifier.fillMaxSize().padding(top = statusTopInset)
                            } else {
                                Modifier.fillMaxSize()
                            }
                            when (page) {
                                0 -> CompositionLocalProvider(LocalActiveTab provides activeHere) {
                                    HomeScreen(
                                        container = container,
                                        imgDomains = imgDomains,
                                        onAlbumClick = { openAlbum(it.id) },
                                        onOpenAiCenter = { navController.navigate(Routes.aiCenter()) },
                                        hasUnreadNotice = unreadInboxCount > 0,
                                        topInset = if (immersiveView) statusTopInset else 0.dp,
                                    )
                                }

                                1 -> CompositionLocalProvider(LocalActiveTab provides activeHere) {
                                    ShelfScreen(
                                        // 与这一层那一个共用实例，见上面的注释
                                        viewModel = shelfViewModel,
                                        // 收藏列同步键复用设置页的 WebDAV 备份链路；同一个 SettingsViewModel
                                        settingsViewModel = settingsViewModel,
                                        imgDomains = imgDomains,
                                        onOpenDetail = { openAlbum(it) },
                                        // 浏览记录点进去是「继续阅读」，直接进阅读器，少一跳
                                        onContinueReading = { navController.navigate(Routes.reader(it)) },
                                        onReadChapter = { aid, sid, cachedOnly ->
                                            navController.navigate(
                                                Routes.reader(aid, sid = sid, cachedOnly = cachedOnly),
                                            )
                                        },
                                        // 与详情页点标签同一条路径：普通关键词搜索
                                        onTagSearch = { tag -> navController.navigate(Routes.search(tag)) },
                                        // 未配置时的出口。设置二级页是同一个 destination，
                                        // ⚠️ 禁止 `launchSingleTop`（见 `Routes` 那条规则）。
                                        onOpenWebdavSettings = {
                                            navController.navigate(
                                                Routes.settingsSection(SettingsSection.WEBDAV),
                                            )
                                        },
                                        modifier = nonImmersiveTabMod,
                                    )
                                }

                                2 -> CompositionLocalProvider(LocalActiveTab provides activeHere) {
                                    DownloadsScreen(
                                        viewModel = viewModel(factory = DownloadsViewModel.factory(container)),
                                        imgDomains = imgDomains,
                                        onOpenDetail = { openAlbum(it) },
                                        modifier = nonImmersiveTabMod,
                                    )
                                }

                                else -> SettingsPanes(
                                    viewModel = settingsViewModel,
                                    updateViewModel = updateViewModel,
                                    active = activeHere,
                                    onOpenSection = { navController.navigate(Routes.settingsSection(it)) },
                                    onOpenAiCenter = { navController.navigate(Routes.aiCenter()) },
                                    onOpenInbox = { navController.navigate(Routes.INBOX) },
                                    onOpenDownloads = { navController.navigate(Routes.DOWNLOADS_PAGE) },
                                    unreadInboxCount = unreadInboxCount,
                                    inboxViewModel = inboxViewModel,
                                    onOpenDetail = { openAlbum(it) },
                                    modifier = nonImmersiveTabMod,
                                )
                            }
                        }
                        // 高亮已移向目标页，退场中的旧页面不再接受点击。
                        if (tablet && selectedTab != pagerState.currentPage) {
                            Box(Modifier.fillMaxSize().blockTouches())
                        }
                    }
                }
            }

            // 浮起的底栏。**压在 tab 层之上**（不是 `Scaffold` 的 `bottomBar` 槽）——
            // 内容从胶囊底下滚过去是液态玻璃的前提。二级页压上来时它从下缘滑出去。
            //
            // 时长取 `Motion.pageOffset`（240ms），正是 `Duration.Medium` 注释里
            // 那一档「底栏进出」；位移与透明度分属两条线，所以走的是「tween 位移 +
            // tween 透明度」而不是弹簧（见 `Motion` 的三条规则）。
            // ⚠️ 宽屏下整块不组合 —— 导航改走左侧 `NavRail`。用 `if` 而不是把
            // `visibleState` 钉成 false：后者仍会组合 `TabBar`（玻璃壳、`BoxWithConstraints`、
            // 四个 tab 的图标与文字），白白多一棵树。
            if (!wide && shellPane.aid == null) {
                AnimatedVisibility(
                    visibleState = tabBarState,
                    // 位移走 `settleOffset`（弹簧，收尾有一下「落」）—— 它的 KDoc 点名的就是
                    // 「底部操作条升起」这一档；透明度照规则 2 走 tween。
                    enter = slideInVertically(Motion.settleOffset) { it } + fadeIn(Motion.fade()),
                    exit = slideOutVertically(Motion.settleOffset) { it } + fadeOut(Motion.fade()),
                    modifier = Modifier.align(Alignment.BottomCenter),
                ) {
                    TabBar(
                        selected = pagerState.currentPage,
                        onSelect = showTab,
                        onSearchClick = { navController.navigate(Routes.search()) },
                        backdrop = glassBackdrop.takeIf { glassOn },
                    )
                }
            }

            /**
             * 二级页层。⚠️ **两个修饰符都不能省**：
             *
             * - `.fillMaxSize()` 不带内边距 —— 二级页自己用 `pageChrome()` 吃系统栏，
             *   阅读器则自己铺纯黑。这正是原来那个 `immersive` 特判的语义，
             *   现在它被"所有二级页都不吃 Scaffold 内边距"取代了，特判可以删掉。
             * - `blockTouches()` 见它的 KDoc：不加的话，点二级页顶栏的空白处
             *   会**点到下面 pager 里的卡片**。
             */
            // 转场在这里算一次（`motionScheme` 的 spec 是 composable 的，NavHost 那几个
            // lambda 不是），下面 NavHost 与阅读器两处共用同一套
            val pages = pageTransitions()

            NavHost(
                navController = navController,
                startDestination = Routes.SHELL,
                modifier = Modifier
                    .fillMaxSize()
                    // ⚠️ 二级页在场时**铺一层不透明底**。转场里旧页只滑走 1/4、新页也只滑进来
                    // 1/4，NavHost 容器**中间那块本来是空的** —— 不铺底就透出下面的 tab 层，
                    // 表现是「手势返回拉到一半，看到主页和上一页重合」。
                    // ⚠️ **只在 `!atTabLevel` 时铺**：tab 层时 NavHost 只是个空壳，
                    // 铺了会把整个 tab 层盖住。
                    .then(
                        if (atTabLevel) {
                            Modifier
                        } else {
                            Modifier.background(MaterialTheme.colorScheme.background)
                        },
                    )
                    // ⚠️ **这里不加 `padding(start = railSpace)`。** 宽屏下二级页要让开左侧
                    //    导航栏，但那个让位必须落在**每个页面自己的 `pageChrome()`** 里 ——
                    //    加在这一层会连阅读器一起推开（它不挂 `pageChrome()`，本该整屏铺黑），
                    //    表现是阅读器左边露出一条页面底色。踩过一次。
                    .then(if (atTabLevel) Modifier else Modifier.blockTouches()),
                enterTransition = { pages.enter },
                exitTransition = { pages.exit },
                popEnterTransition = { pages.popEnter },
                popExitTransition = { pages.popExit },
            ) {
                // 空壳：不渲染任何东西，也**不能**加 pointerInput（会挡住下面的 pager）
                composable(Routes.SHELL) { }

                composable(
                    route = Routes.DETAIL,
                    arguments = listOf(navArgument(Routes.ARG_AID) { type = NavType.LongType }),
                    // 详情页**不走统一那套「左进右出」** —— 它的进出场是封面形变，见 `EntryMorph.kt`。
                    //
                    // ⚠️ **这里必须是「真」的转场（`fadeIn` / `fadeOut`），不能是 `None`。**
                    // 2026-10-14 第一版设成 `None`，`AnimatedContent` 的转场**瞬时结束**，
                    // 页面「啪」一下出现，用户反馈「封面根本没上去」。
                    // 页面自己的淡入淡出就交给这两个 fade。
                    //
                    // ⚠️ **形变的进度不在这里驱动** —— 它由根节点上那个浮层自己跑。
                    // 早先交给这条路由动画驱动，问题是：详情页一旦被移出组合（回程还没跑完就被
                    // 销毁）驱动它的动画就没了，封面被腰斩 —— 表现是**「回程有时有、有时没有」**，
                    // 手势返回比点按钮更容易撞上。浮层不随二级页生死，所以现在两种返回都一样。
                    //
                    // ⚠️ **退场那一侧走 `exitMorph`（比进场快）**：那一侧的时长直接等于
                    // 用户被挡住的时间 —— 页面在这个窗口里仍然占着满屏、照样吃点击。
                    enterTransition = {
                        if (immersiveView || initialState.destination.route == Routes.READER) {
                            pages.enter
                        } else {
                            fadeIn(Motion.entryMorph)
                        }
                    },
                    exitTransition = { if (immersiveView) pages.exit else fadeOut(Motion.exitMorph) },
                    popEnterTransition = { if (immersiveView) pages.popEnter else fadeIn(Motion.entryMorph) },
                    popExitTransition = {
                        if (immersiveView || targetState.destination.route == Routes.READER) {
                            pages.popExit
                        } else {
                            fadeOut(Motion.exitMorph)
                        }
                    },
                ) { entry ->
                    val aid = entry.arguments?.getLong(Routes.ARG_AID) ?: return@composable
                    // ⚠️ **这一页不挂 `BackHandler`。**「该回程了」由 `MorphFlight.sync`
                    // 按导航栈的差统一宣布（见那里）：页面自己在退场动画里仍然会收到返回，
                    // 由它来宣布就会把**下一层**弹掉却不给下一层留收回的痕迹。
                    DetailScreen(
                        viewModel = viewModel(
                            factory = DetailViewModel.factory(container, aid),
                        ),
                        imgDomains = imgDomains,
                        modifier = Modifier.pageChrome(edgeToEdge = immersiveView),
                        // 顶栏返回键与系统返回手势走同一条路（都只是 pop，
                        // 收回由 `sync` 统一接管）。
                        onBack = { navController.popBackStack() },
                        // 一步回首页。两件事都要做，缺一不可：
                        //  ① 把 tab 层切回首页 —— 否则弹回 tab 层时露出的是
                        //     进去之前那个 tab（从书架点进来的就是书架）。
                        //  ② 一次弹掉**所有**二级页。`popBackStack(SHELL, inclusive = false)`
                        //     正好是这个语义：压在根空壳之上的全清（详情 → 详情 → …）。
                        //
                        // ⚠️ **不做回程动画**：落点（`from`）可能在被弹掉的某个列表页上，
                        // 飞过去没有意义。先 `clear()`，免得 `sync` 把最上面那条当成普通返回。
                        onBackToHome = {
                            morphFlight.clear()
                            showHome()
                            navController.popBackStack(Routes.SHELL, inclusive = false)
                        },
                        onRead = { target, startPage, sid, cachedOnly ->
                            val prev = navController.previousBackStackEntry
                            val prevSid = prev?.arguments
                                ?.getLong(Routes.ARG_SID)
                                ?.takeIf { it != Routes.NO_SERIES }
                            val popExisting = shouldPopToExistingReader(
                                previousRoute = prev?.destination?.route,
                                previousAid = prev?.arguments?.getLong(Routes.ARG_AID),
                                previousSid = prevSid,
                                previousCachedOnly = prev?.arguments?.getBoolean(Routes.ARG_CACHED_ONLY),
                                targetAid = target,
                                startPage = startPage,
                                targetSid = sid,
                                targetCachedOnly = cachedOnly,
                            )
                            if (popExisting) {
                                navController.popBackStack()
                            } else {
                                navController.navigate(Routes.reader(target, startPage, sid, cachedOnly))
                            }
                        },
                        // 点标签 = 搜这个词。push 而不是 popUpTo ——
                        // 系统返回键应该回到这本作品的详情页。
                        onTagClick = { tag -> navController.navigate(Routes.search(tag)) },
                        // 点「热门推荐」= 进那本的详情页。同样 push 而不是 popUpTo ——
                        // 系统返回键应该回到刚才那本，而不是直接弹回列表。
                        // 会一路叠上去，但每层都是用户主动点的，返回键逐层退正好。
                        onAlbumClick = { album -> navController.navigate(Routes.detail(album.id)) },
                        onUploaderClick = { uid, name ->
                            navController.navigate(Routes.uploader(uid, name))
                        },
                        // 标题弹窗的「搜索」：同点标签一样直接 push，返回回到这本详情。
                        // 只填进输入框不搜（`fill`），长标题通常要先删掉一截。
                        onSearchTitle = { title ->
                            navController.navigate(Routes.search(title, fillOnly = true))
                        },
                    )
                }

                composable(
                    route = Routes.UPLOADER,
                    arguments = listOf(
                        navArgument(Routes.ARG_UID) { type = NavType.LongType },
                        navArgument(Routes.ARG_NAME) {
                            type = NavType.StringType
                            defaultValue = ""
                        },
                    ),
                ) { entry ->
                    val uid = entry.arguments?.getLong(Routes.ARG_UID) ?: return@composable
                    AlbumPanes(albumNavigation, imgDomains, Modifier.pageChrome()) { openAlbum ->
                        UploaderScreen(
                            viewModel = viewModel(factory = UploaderViewModel.factory(container, uid)),
                            name = entry.arguments?.getString(Routes.ARG_NAME).orEmpty(),
                            imgDomains = imgDomains,
                            modifier = Modifier.fillMaxSize(),
                            onBack = { navController.popBackStack() },
                            // 普通 push：返回键回到投稿者页，再退一步才是详情。
                            onAlbumClick = { openAlbum(it.id) },
                        )
                    }
                }

                composable(
                    route = Routes.SEARCH,
                    arguments = listOf(
                        // 可选参数，形状同 READER 的 page：不带 kw 也能进（首页搜索框那条路径）
                        navArgument(Routes.ARG_KW) {
                            type = NavType.StringType
                            defaultValue = ""
                        },
                        // true = 只把 kw 填进输入框，不自动搜（详情页标题弹窗）
                        navArgument(Routes.ARG_FILL) {
                            type = NavType.BoolType
                            defaultValue = false
                        },
                    ),
                    // ⚠️ **按入口分两套，每条路径只留一段主导运动：**
                    //   · **首页搜索框进来**（`initialState` 是 tab 层空壳）：走统一那套左滑进、
                    //     右滑出。这个入口没有形变飞行，不给页面方向感的话就是整屏内容瞬换。
                    //   · **详情页点标签 / 标题弹窗进来**：保持淡入淡出，主导运动是标签胶囊
                    //     （`TagFlight`）。页面再滑一下是两层运动打架；而且滑入时输入框在动，
                    //     而 `MorphFlight.arrive` 只认落点第一次上报，胶囊会朝着输入框滑入
                    //     **之前**的位置飞。
                    //
                    // 退场同理：从首页进来的那一页滑出；形变进来的那一页淡出、胶囊飞回。
                    // 判据是 `morphFlight.key`（`leaving` 只由 `sync` 改，key 在收回跑完前不变）。
                    //
                    // 被详情页压住（`exit`）与返回搜索页（`popEnter`）都走淡入淡出 ——
                    // 详情页那两侧是封面形变 + fade，页面再滑就是两层运动。
                    enterTransition = {
                        if (initialState.destination.route == Routes.SHELL) pages.enter
                        else fadeIn(Motion.entryMorph)
                    },
                    exitTransition = { fadeOut(Motion.exitMorph) },
                    popEnterTransition = { fadeIn(Motion.entryMorph) },
                    popExitTransition = {
                        val kw = initialState.arguments?.getString(Routes.ARG_KW).orEmpty()
                        if (morphFlight.key == tagMorphKey(kw)) {
                            fadeOut(Motion.exitMorph)
                        } else {
                            pages.popExit
                        }
                    },
                ) { entry ->
                    // NavController 自己会解码，这里拿到的是原文
                    val kw = entry.arguments?.getString(Routes.ARG_KW).orEmpty()
                    AlbumPanes(albumNavigation, imgDomains, Modifier.pageChrome()) { openAlbum ->
                        SearchScreen(
                            viewModel = viewModel(factory = SearchViewModel.factory(container)),
                            imgDomains = imgDomains,
                            modifier = Modifier.fillMaxSize(),
                            initialQuery = kw,
                            fillOnly = entry.arguments?.getBoolean(Routes.ARG_FILL) ?: false,
                            onAlbumClick = { openAlbum(it.id) },
                            // 编号直达（搜索框里 `#385414`）：同样是**普通 push** ——
                            // 返回键回到搜索页，输入框里那个编号还在。
                            onOpenAlbumId = { aid -> openAlbum(aid) },
                            contentBlocks = { dismiss ->
                                SearchContentBlocks(settingsViewModel) {
                                    dismiss()
                                    navController.navigate(Routes.settingsSection(SettingsSection.CONTENT_BLOCKS))
                                }
                            },
                            // 没有 onBack —— 这一页刻意不画返回箭头，出口是系统返回手势。
                        )
                    }
                }

                composable(
                    route = Routes.SETTINGS_SECTION,
                    arguments = listOf(
                        navArgument(Routes.ARG_SECTION) { type = NavType.StringType },
                    ),
                ) { entry ->
                    val section = SettingsSection.fromId(entry.arguments?.getString(Routes.ARG_SECTION))
                        ?: return@composable
                    SettingsDetailScreen(
                        section = section,
                        viewModel = settingsViewModel,
                        updateViewModel = updateViewModel,
                        // 二级页之间互跳，禁止 launchSingleTop。
                        onOpenSection = { navController.navigate(Routes.settingsSection(it)) },
                        modifier = Modifier.pageChrome(),
                        onBack = { navController.popBackStack() },
                        // 存储页那条「去下载页管理」。走**影子路由**而不是 pager 的第 3 页 ——
                        // 那样 pop 之后会退回 tab 层，用户看完进度想回存储页
                        // 还得重新找一遍。压在上面、返回回到存储页才对。
                        onOpenDownloads = {
                            navController.navigate(Routes.DOWNLOADS_PAGE) { launchSingleTop = true }
                        },
                        // 备份页那条「从备份恢复」。
                        //
                        // ⚠️ **不许加 `launchSingleTop`。** 整个设置二级页是**同一个导航
                        // 目的地**（`Routes.SETTINGS_SECTION = "settings/{section}"`），
                        // 而这个标志的语义是「栈顶已经是这个目的地就复用它」——
                        // 加上它，从「备份页」跳「选择备份」会把栈顶那条**替换**掉而不是
                        // 压新的，返回栈根本不长，一按返回就直接弹回设置主页。
                        // 上面那条 `onOpenDownloads` 能用它是因为它跳的是**另一个**目的地。
                        onOpenRestore = {
                            navController.navigate(
                                Routes.settingsSection(SettingsSection.WEBDAV_RESTORE),
                            )
                        },
                        // 备份页那条「选择文件夹」。同上，同样不许加 `launchSingleTop`。
                        onOpenFolderPicker = {
                            navController.navigate(
                                Routes.settingsSection(SettingsSection.WEBDAV_FOLDER),
                            )
                        },
                    )
                }

                composable(Routes.DOWNLOADS_PAGE) {
                    AlbumPanes(albumNavigation, imgDomains, Modifier.pageChrome()) { openAlbum ->
                        DownloadsScreen(
                            viewModel = viewModel(factory = DownloadsViewModel.factory(container)),
                            imgDomains = imgDomains,
                            modifier = Modifier.fillMaxSize(),
                            onOpenDetail = { openAlbum(it) },
                        )
                    }
                }

                composable(
                    route = Routes.AI_CENTER,
                    arguments = listOf(
                        navArgument(Routes.ARG_MOD) {
                            type = NavType.StringType
                            defaultValue = "mtr"
                        },
                    ),
                ) { entry ->
                    val mod = entry.arguments?.getString(Routes.ARG_MOD).orEmpty()
                    AlbumPanes(albumNavigation, imgDomains, Modifier.pageChrome()) { openAlbum ->
                        AiCenterScreen(
                            viewModel = viewModel(
                                key = "ai-center-$mod",
                                factory = AiCenterViewModel.factory(container, AiMod.fromApi(mod)),
                            ),
                            settingsViewModel = settingsViewModel,
                            imgDomains = imgDomains,
                            unreadInboxCount = unreadInboxCount,
                            onBack = { navController.popBackStack() },
                            onOpenInbox = { navController.navigate(Routes.INBOX) },
                            onOpenDetail = { aid -> openAlbum(aid) },
                            onOpenReader = { aid -> navController.navigate(Routes.reader(aid)) },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }

                composable(Routes.INBOX) {
                    AlbumPanes(albumNavigation, imgDomains, Modifier.pageChrome()) { openAlbum ->
                        InboxScreen(
                            viewModel = viewModel(factory = InboxViewModel.factory(container)),
                            settingsViewModel = settingsViewModel,
                            onBack = { navController.popBackStack() },
                            onOpenDetail = { aid -> openAlbum(aid) },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }

                composable(
                    route = Routes.READER,
                    arguments = listOf(
                        navArgument(Routes.ARG_AID) { type = NavType.LongType },
                        navArgument(Routes.ARG_PAGE) {
                            type = NavType.IntType
                            defaultValue = Routes.NO_START_PAGE
                        },
                        navArgument(Routes.ARG_SID) {
                            type = NavType.LongType
                            defaultValue = Routes.NO_SERIES
                        },
                        navArgument(Routes.ARG_CACHED_ONLY) {
                            type = NavType.BoolType
                            defaultValue = false
                        },
                    ),
                    // ⚠️ 阅读器**也走和别的二级页同一套转场**（2026-09-21 用户要求统一）。
                    // 原来是 `EnterTransition.None` —— 见上面那条 KDoc 里的取舍与风险。
                    // 合集里切话是阅读器换阅读器，滑一下读起来像退出又进来，改淡入淡出
                    enterTransition = {
                        if (initialState.destination.route == Routes.READER) fadeIn(Motion.fade()) else pages.enter
                    },
                    exitTransition = {
                        if (targetState.destination.route == Routes.READER) fadeOut(Motion.fade()) else pages.exit
                    },
                    popEnterTransition = { pages.popEnter },
                    popExitTransition = { pages.popExit },
                ) { entry ->
                    val aid = entry.arguments?.getLong(Routes.ARG_AID) ?: return@composable
                    val sid = entry.arguments?.getLong(Routes.ARG_SID)?.takeIf { it != Routes.NO_SERIES }
                    val cachedOnly = entry.arguments?.getBoolean(Routes.ARG_CACHED_ONLY) ?: false
                    val startPage = entry.arguments
                        ?.getInt(Routes.ARG_PAGE)
                        ?.takeIf { it != Routes.NO_START_PAGE }
                    // ⚠️ 不挂 pageChrome() —— 它自己铺纯黑、自己处理系统栏
                    ReaderScreen(
                        settingsViewModel = settingsViewModel,
                        // ⚠️ 显式 key：同一路由换章节或切换缓存模式时必须是新的 VM
                        viewModel = viewModel(
                            key = "reader-$aid-$cachedOnly",
                            factory = ReaderViewModel.factory(container, aid, startPage, sid, cachedOnly),
                        ),
                        imgDomains = imgDomains,
                        onBack = { navController.popBackStack() },
                        // 切话 = 用新的一话替换当前阅读器，返回栈不越切越长。
                        // 先标记交接：只有这条路进来的新实例才接过上一话的会话态
                        onOpenChapter = { target, page, nextCachedOnly ->
                            sid?.let(SeriesSession::markHandoff)
                            navController.navigate(Routes.reader(target, page, sid, nextCachedOnly)) {
                                popUpTo(entry.destination.id) { inclusive = true }
                            }
                        },
                        onOpenAiCenter = { mod -> navController.navigate(Routes.aiCenter(mod)) },
                        onOpenDetail = {
                            val targetAid = readerDetailTargetAid(aid, sid)
                            morphFlight.clear()
                            navController.navigate(Routes.detail(targetAid))
                        },
                    )
                }
            }

            // 宽屏的左侧导航栏。
            //
            // ⚠️ **必须声明在 `NavHost` 之后**（= 压在它上面）。二级页那一层的 modifier 上
            //    挂着一层不透明底（转场时防止透出下面的 tab 层），而那层底是**铺满全屏**的 ——
            //    导航栏若声明在它之前就会被整块盖住，表现正是「展开之后底栏没了」。
            // ⚠️ 不传 `backdrop`：它底下是页面底色、没有可模糊的内容，走「玻璃壳」那一档。
            // ⚠️ 阅读器例外：它自铺纯黑、一整屏就是页图，导航栏压在上面会挡住内容。
            if (wide && currentRoute != Routes.READER) {
                val selectTab: (Int) -> Unit = { index ->
                    morphFlight.clear()
                    navController.popBackStack(Routes.SHELL, inclusive = false)
                    showTab(index)
                }
                if (tablet) {
                    TabletNavRail(
                        selected = selectedTab,
                        onSelect = selectTab,
                        onSearch = {
                            if (currentRoute != Routes.SEARCH) navController.navigate(Routes.search())
                        },
                        modifier = Modifier.align(Alignment.CenterStart),
                    )
                } else {
                    NavRail(pagerState.currentPage, selectTab, modifier = Modifier.align(Alignment.CenterStart))
                }
            }

            // 提示条。挂在根 `Box` 的**最后一个子节点**上：声明顺序即叠放顺序，它要压过
            // 底栏胶囊与二级页。自己没有任何 `pointerInput`，点击会穿透到下面，
            // 所以既不挡二级页，也不会被 `NavHost` 的 `blockTouches()` 吃掉。
            //
            // ⚠️ `.navigationBarsPadding()` 要自己加：这一层不吃 `Scaffold` 的 `inner`（同 `TabBar`）。
            // ⚠️ 再让开 `LocalBottomBarOverlap`（tab 层 76dp、二级页 0）—— 二级页的位置
            //    因此与改造前搜索页 / 详情页那两处局部挂载完全一致。
            NoticeLayer(
                hostState = snackbarHostState,
                viewModel = settingsViewModel,
                notify = notifier,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .then(if (tablet && currentRoute != Routes.READER) Modifier.padding(start = railSpace) else Modifier)
                    .navigationBarsPadding()
                    .padding(Spacing.lg)
                    .padding(bottom = LocalBottomBarOverlap.current),
            )

            // 更新弹层。**挂在这一层**，不是设置页里 —— 自动检查在任何 tab 上
            // 都可能发现新版，弹层不该只在用户正好待在设置页时才出得来。
            UpdateLayer(viewModel = updateViewModel)

            // 飞行中的那张封面。**必须是最后一个子节点** —— 声明顺序即叠放顺序，
            // 它要压过整个 `NavHost`，否则会被详情页盖住，飞行过程根本看不见。
            MorphFlightOverlay(morphFlight)
        }
    }
}

/**
 * 更新弹层。拆成独立 composable 的理由同 [NoticeLayer]：把状态读隔离出去，
 * 免得每来一个更新状态就把整个 `AppNavHost` 重组一遍。
 */
@Composable
private fun UpdateLayer(viewModel: UpdateViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val download by viewModel.download.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    val notify = LocalNotifier.current

    // ---- 「开始更新」的统一入口 ----
    //
    // ⚠️ 顺序同下载页：**下载先跑、权限后问**。反过来的话，「拒绝一次通知权限」会被读成
    // 「点更新没反应」—— 而通知只是附加物，拒绝它不该影响更新本身。
    //
    // ⚠️ 这两句必须在下面那个早退**之前**：`rememberLauncherForActivityResult` 是组合期的
    // 注册，挂在早退之后会随弹层的显隐反复注册/注销。
    var notifyAsked by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val notifyPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        // 同意的话什么都不用说 —— 下一次进度更新通知就出来了
        if (!granted) notify("没有通知权限，下载进度不会显示在通知栏")
    }
    val startUpdate: (() -> Unit) -> Unit = { action ->
        action()
        if (!notifyAsked && needsNotificationAsk(context)) {
            notifyAsked = true
            notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // ⚠️ 下载中也要继续拿到 info —— 否则一点「更新」整个弹层就塌了
    val current = state
    val info = when (current) {
        is UpdateUiState.Prompt -> current.info
        is UpdateUiState.Busy -> current.info
        else -> null
    } ?: return

    // 用户主动关掉过（下载仍在后台跑）→ 整层不画。**这就是「弹层收不起来」的解**：
    // 让这里不再被进度回调推回来，而不是加一个「关过了」的标记去兜。
    if (current is UpdateUiState.Busy && current.hidden) return

    val ready = download as? UpdateDownload.Ready

    // 下完 + 弹层正开着 + Activity 在前台 → 直接拉安装器。
    // ⚠️ `collectAsStateWithLifecycle` 在 STOPPED 时不投递，所以后台下完这条不会跑 ——
    // 那时该走通知栏那枚「点此安装」（后台 `startActivity` 会被 BAL 静默挡掉）。
    // `Ready.id` 的去重在 VM 里，这里会被重组重放。
    LaunchedEffect(ready?.id) {
        if (ready != null) viewModel.installReady(auto = true)
    }

    UpdateSheet(
        info = info,
        localVersion = viewModel.localVersion,
        // `Busy` 但下载还没真正开始的那一帧走不确定态，别闪一下动作区
        progress = when {
            ready != null -> null
            current is UpdateUiState.Busy ->
                (download as? UpdateDownload.Running)?.progress ?: -1f
            else -> null
        },
        ready = ready != null,
        onDismiss = viewModel::dismiss,
        // 同「GitHub 仓库」那行：`openUri` 会直接 `startActivity`，无浏览器时抛异常
        onOpenBrowser = { runCatching { uriHandler.openUri(info.htmlUrl) } },
        onUpdate = { startUpdate(viewModel::downloadAndInstall) },
        onInstall = { viewModel.installReady(auto = false) },
        onCancelDownload = viewModel::cancelDownload,
        onSkipVersion = viewModel::skipVersion,
        onSnoozeToday = viewModel::snoozeToday,
    )
}

/**
 * 提示条浮层：提示条本体 + `SettingsViewModel` 投递的一次性提示。
 *
 * ⚠️ 拆成独立 composable 是为了**把状态读隔离出去**：`notice` 与 `LaunchedEffect` 直接
 * 写在 `AppNavHost` 里的话，每发一条提示都要把整个 `AppNavHost` 重组一遍。
 */
@Composable
private fun NoticeLayer(
    hostState: SnackbarHostState,
    viewModel: SettingsViewModel,
    notify: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    // `setAppLock` 这类写入拿不到完成时刻，只能由 VM 投递（见 `SettingsViewModel.notice`）。
    // 收完立刻 consume，免得下次进来又弹一遍旧消息。
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    LaunchedEffect(notice?.id) {
        notice?.let {
            notify(it.message)
            viewModel.consumeNotice()
        }
    }

    AppSnackbarHost(hostState = hostState, modifier = modifier)
}

/**
 * 底部导航栏：一条**浮起的胶囊**，里面四个 tab。选中态由 [selected]（= pager 的当前页）
 * 驱动，不再读路由 —— 切 tab 早就不是一次导航了。
 *
 * ## 为什么是胶囊，以及为什么它是浮层
 *
 * 形状与结构与合成手法抄自 AVBox 的 `FloatingBottomBar`（`AVBox/.../ui/navbar/`）：
 * 浮起的胶囊 + 每 tab「图标 + 文字」+ 一块滑动的高亮胶囊 + 一层液态玻璃。
 *
 * ⚠️ **它压在 tab 层之上，不再占 `Scaffold` 的 `bottomBar` 槽**（这一条推翻了本项目
 * 早先「留在 slot 里，内边距免费」的决定）。理由是玻璃：玻璃只能模糊**它底下**的内容，
 * 而留在 slot 里时 pager 被 `inner.bottom` 顶在胶囊上方，胶囊底下什么都没有 ——
 * 模糊出来的会是一片纯色，等于白做。
 *
 * 代价是四个 tab 页要自己让出这一段。**不让页面各自传参**：`AppNavHost` 用
 * `LocalBottomBarOverlap` 下发 `Sizes.NavBarOverlap`（76dp），由滚动容器的
 * `contentPadding` 与靠底的浮起件各自取用 —— 顺带解决了「`AlbumGrid` 在书架里要躲底栏、
 * 在搜索结果里不用」这个两级页面共用同一组件的问题。
 *
 * ## 玻璃（默认关，见 `Glass.kt`）
 *
 * [backdrop] 传 `null` 时是**实心胶囊**（也是改造前的外观）；传源层时走 `appGlass`。
 * 源层由 `AppNavHost` 录在底栏那一条带上（`layerBackdrop` + band），玻璃侧不感知这件事。
 *
 * ## 选中态：`secondaryContainer` 胶囊 + `onSecondaryContainer`
 *
 * ⚠️ 这**推翻了**此前的一条既有决定（原话是「不要翻回 secondaryContainer」，
 * 见 `settings-ia-and-screen-polish.md`）。那条理由建立在
 * **「底栏是一条通栏色带」**这个前提上 —— 「一整块明显的色块，在只有四个 tab 的
 * 底栏上太抢眼」。换成浮起的胶囊之后，指示器是胶囊里的一枚小药丸，
 * 不再是一整条色带上的色块，前提不成立了。
 *
 * 选中**图标与文字**跟着取 `onSecondaryContainer`（AVBox 就是这么取的），
 * **不是**原来的 `primary`。这不只是「抄得像」：`secondaryContainer` 上的 `primary`
 * 对比度不保证，而 `onSecondaryContainer` 是 M3 按构造配对的那一个。
 *
 * ## 两条容易漏的
 *
 * - **`.navigationBarsPadding()` 必须自己加**。`NavigationBar` 自带
 *   `windowInsets = NavigationBarDefaults.windowInsets`，换成自绘 `Surface` 之后这一层没了。
 * - **不要给这个 `Surface` 任何 elevation**：`tonalElevation` 默认 3dp 会把 `surfaceTint`
 *   （= primary）染一层淡蓝上来，和这套「靠明度差分层」的主题冲突。
 */
@Composable
private fun TabBar(
    selected: Int,
    onSelect: (Int) -> Unit,
    onSearchClick: () -> Unit,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
) {
    val shape = RoundedCornerShape(percent = 50)
    val glass = glassActive()

    Row(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.md),
        horizontalArrangement = Arrangement.spacedBy(Sizes.NavBarSearchGap, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val glassBody = glassNeutralBody()
        Surface(
            modifier = Modifier
                .weight(1f, fill = false)
                .widthIn(max = Sizes.NavBarMaxWidth)
                .fillMaxWidth()
                .height(Sizes.NavBarHeight)
                .appGlass(
                    shape = shape,
                    bodyColor = glassBody,
                    backdrop = backdrop,
                ),
            shape = shape,
            color = glassSolidColor(glassBody),
            border = glassSolidBorder(
                BorderStroke(Sizes.Stroke, MaterialTheme.colorScheme.outlineVariant),
            ),
        ) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val tabWidth = maxWidth / TABS.size

                val progress by animateFloatAsState(
                    targetValue = selected.toFloat(),
                    animationSpec = Motion.tabIndicator,
                    label = "tabIndicator",
                )

                Box(
                    modifier = Modifier
                        .offset(x = tabWidth * progress)
                        .width(tabWidth)
                        .fillMaxHeight()
                        .padding(Spacing.xs)
                        .clip(RoundedCornerShape(percent = 50))
                        .background(
                            // 对齐 AVBox FloatingNavBar：半透明轻指示器，保持底栏液态玻璃通透感。
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                        ),
                )

                Row(Modifier.fillMaxSize()) {
                    TABS.forEachIndexed { index, tab ->
                        TabItem(
                            tab = tab,
                            selected = index == selected,
                            onClick = { onSelect(index) },
                        )
                    }
                }
            }
        }

        // 右侧分离式悬浮玻璃圆形搜索钮（与底栏胶囊等高）。
        val searchInteraction = remember { MutableInteractionSource() }
        Surface(
            modifier = Modifier
                .size(Sizes.NavBarHeight)
                .glassPressExpand(searchInteraction, enabled = glass)
                .appGlass(
                    shape = CircleShape,
                    bodyColor = glassBody,
                    backdrop = backdrop,
                    minDimension = Sizes.NavBarHeight,
                )
                .clip(CircleShape)
                .clickable(
                    interactionSource = searchInteraction,
                    indication = androidx.compose.foundation.LocalIndication.current,
                    role = Role.Button,
                    onClick = onSearchClick,
                ),
            shape = CircleShape,
            color = glassSolidColor(glassBody),
            border = glassSolidBorder(
                BorderStroke(Sizes.Stroke, MaterialTheme.colorScheme.outlineVariant),
            ),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = "搜索",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(Sizes.IconBar),
                )
            }
        }
    }
}

@Composable
private fun RowScope.TabItem(tab: Tab, selected: Boolean, onClick: () -> Unit) {
    val tint = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Box(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                // ⚠️ 与上面那颗选中胶囊**同尺寸**（四周各收 `Spacing.xs`）。
                //    按压反馈 / 水波纹画在 `clickable` 的节点范围内，节点铺满整格时
                //    会和选中的胶囊差一圈 —— 表现为「按下去一大一小两枚胶囊」。
                .padding(Spacing.xs)
                .clip(RoundedCornerShape(percent = 50))
                .clickable(role = Role.Tab, onClick = onClick),
            // 图标与标签之间留 2dp：24dp 图标 + 16dp 行高在 56dp 的内高里本来就紧，
            // 紧贴着会糊成一坨。用 `Spacing.hairline`（2dp）—— `Spacing` 里最细的一档。
            verticalArrangement = Arrangement.spacedBy(Spacing.hairline, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = if (selected) tab.iconSelected else tab.icon,
                contentDescription = null,      // 标签紧跟着，读屏不必念两遍
                tint = tint,
                modifier = Modifier.size(Sizes.IconBar),
            )
            Text(
                text = tab.label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = tint,
                maxLines = 1,
            )
        }
    }
}

/** 阅读器跳转到详情页的目标 ID：合集进合集总详情，单本进作品详情。 */
internal fun readerDetailTargetAid(aid: Long, sid: Long?): Long =
    sid?.takeIf { it > 0L } ?: aid

/** 详情页点继续阅读且上一页已是同一本/同一话的阅读器（无指定跳页）时直接返回，避免无限套娃。 */
internal fun shouldPopToExistingReader(
    previousRoute: String?,
    previousAid: Long?,
    previousSid: Long?,
    previousCachedOnly: Boolean?,
    targetAid: Long,
    startPage: Int?,
    targetSid: Long?,
    targetCachedOnly: Boolean,
): Boolean = previousRoute == Routes.READER &&
    startPage == null &&
    previousAid == targetAid &&
    previousSid == targetSid &&
    previousCachedOnly == targetCachedOnly

