package com.wnacgreader.app.ui.nav

import android.net.Uri
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.wnacgreader.app.data.prefs.WorkMode
import com.wnacgreader.app.di.AppContainer
import com.wnacgreader.app.ui.common.LocalWorkMode
import com.wnacgreader.app.ui.common.WorkModeDialog
import com.wnacgreader.app.ui.detail.DetailScreen
import com.wnacgreader.app.ui.detail.DetailViewModel
import com.wnacgreader.app.ui.downloads.DownloadsScreen
import com.wnacgreader.app.ui.downloads.DownloadsViewModel
import com.wnacgreader.app.ui.home.HomeScreen
import com.wnacgreader.app.ui.reader.ReaderScreen
import com.wnacgreader.app.ui.reader.ReaderViewModel
import com.wnacgreader.app.ui.search.SearchScreen
import com.wnacgreader.app.ui.search.SearchViewModel
import com.wnacgreader.app.ui.settings.SettingsDetailScreen
import com.wnacgreader.app.ui.settings.SettingsScreen
import com.wnacgreader.app.ui.settings.SettingsSection
import com.wnacgreader.app.ui.settings.SettingsViewModel
import com.wnacgreader.app.ui.shelf.ShelfScreen
import com.wnacgreader.app.ui.shelf.ShelfViewModel
import kotlinx.coroutines.launch

object Routes {
    /** 底部导航四个 tab */
    const val HOME = "home"
    const val SHELF = "shelf"
    const val DOWNLOADS = "downloads"
    const val SETTINGS = "settings"

    /** 二级页 —— 带返回，不显示底栏 */
    const val SEARCH = "search?kw={kw}"
    const val DETAIL = "detail/{aid}"
    const val READER = "reader/{aid}?page={page}"

    /**
     * 设置的二级页。`{section}` 是 [com.wnacgreader.app.ui.settings.SettingsSection.id]。
     *
     * 不用嵌套导航图：那样能天然共享 ViewModel，但要改底栏 tab 的路由结构。
     * 这里改用 `getBackStackEntry(SETTINGS)` 复用同一层 ViewModel，见下面的调用点。
     */
    const val SETTINGS_SECTION = "settings/{section}"

    fun detail(aid: Long) = "detail/$aid"

    fun settingsSection(section: com.wnacgreader.app.ui.settings.SettingsSection) =
        "settings/${section.id}"

    /**
     * [page] 是**目标页下标**（从 0 起），null 表示按保存的进度继续。
     *
     * 从详情页的预览缩略图点进来时带它 —— 那时用户的意图是「我要看这一页」，
     * 不该被阅读进度拽回上次的位置。
     */
    fun reader(aid: Long, page: Int? = null) =
        if (page == null) "reader/$aid" else "reader/$aid?page=$page"

    /**
     * 带关键词进搜索页。不传 [kw] 就是首页搜索框那条路径 —— 进去是空输入框。
     *
     * ⚠️ **必须 [Uri.encode]**。标签里会出现 `/`、空格、`&`、`#`
     * （实测有「空気系☆漢化」「[中国翻訳]」这类），
     * 不编码的话 `&` 会被当成参数分隔符、`/` 会被当成路径分隔符，
     * 导航要么匹配不上、要么把关键词截断。
     */
    fun search(kw: String? = null) =
        if (kw.isNullOrBlank()) "search" else "search?kw=${Uri.encode(kw)}"

    const val ARG_AID = "aid"
    const val ARG_PAGE = "page"
    const val ARG_SECTION = "section"
    const val ARG_KW = "kw"

    /** [ARG_PAGE] 的默认值，表示「没有指定起始页」。页下标从 0 起，所以负数可以当哨兵。 */
    const val NO_START_PAGE = -1
}

/**
 * 底部导航的一项。
 *
 * [icon] / [iconSelected] 成对：未选中用描边、选中用填充 —— 这是 Material 的标准做法，
 * 比「换个颜色」更能一眼看出选了哪个，而且四个图标风格统一
 * （之前「书架」用的是 `Icons.Filled.List`，一个纯列表图形，和 Home / Settings 不是一套）。
 */
private data class Tab(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val iconSelected: ImageVector,
)

// 图标来自 material-icons-extended。core 只有 49 个图标，
// 没有 CollectionsBookmark 这类书架语义的图形，见 libs.versions.toml 的说明。
private val TABS = listOf(
    Tab(Routes.HOME, "首页", Icons.Outlined.Home, Icons.Filled.Home),
    Tab(
        Routes.SHELF,
        "书架",
        Icons.Outlined.CollectionsBookmark,
        Icons.Filled.CollectionsBookmark,
    ),
    Tab(Routes.DOWNLOADS, "下载", Icons.Outlined.Download, Icons.Filled.Download),
    Tab(Routes.SETTINGS, "设置", Icons.Outlined.Settings, Icons.Filled.Settings),
)

private val TAB_ROUTES = TABS.map { it.route }.toSet()

@Composable
fun AppNavHost(container: AppContainer, modifier: Modifier = Modifier) {
    val navController = rememberNavController()
    val lineState by container.lineManager.state.collectAsStateWithLifecycle()
    // 用户在设置页选的那条排第一（见 LinesUiState.orderedImgDomains）。
    // 全 App 只取 first()，所以用户的域名选择在这里生效。
    val imgDomains = lineState.orderedImgDomains

    // 工作场合模式：默认 MOSAIC（安全那一侧），DataStore 读到后再纠正
    val workMode by container.settings.workMode
        .collectAsStateWithLifecycle(initialValue = WorkMode.MOSAIC)
    val workModeAsked by container.settings.workModeAsked
        .collectAsStateWithLifecycle(initialValue = true)
    val scope = rememberCoroutineScope()

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showBottomBar = currentRoute in TAB_ROUTES

    /**
     * 阅读器**不加 Scaffold 的内边距**，全屏铺满。
     *
     * 阅读器底色是纯黑，而 `inner` 让出来的那条是 Scaffold 的主题底色 ——
     * 浅色主题下就是一条白带压在黑阅读器上。它自己用 `statusBarsPadding()` /
     * `navigationBarsPadding()` 处理系统栏（见 `ReaderChrome`）。
     *
     * ⚠️ **只对阅读器这一条路由生效**。detail / search / 设置二级页的顶栏都
     * 依赖现有 padding，一起改会让它们的返回键钻到状态栏底下。
     */
    val immersive = currentRoute == Routes.READER

    // 首次启动先问清楚显示级别 —— 这一步必须在任何图片请求之前
    if (!workModeAsked) {
        WorkModeDialog(
            onChoose = { mode -> scope.launch { container.settings.setWorkMode(mode) } },
        )
    }

    CompositionLocalProvider(
        LocalWorkMode provides workMode,
    ) {
        Scaffold(
            modifier = modifier.fillMaxSize(),
            bottomBar = {
                if (showBottomBar) {
                    // ⚠️ `tonalElevation` 必须归零：它默认是 3dp，会把 `surfaceTint`
                    // （= primary，蓝）叠在底栏上形成一层淡蓝染色。
                    // 这套主题是靠底色明度差分层的，不用色调叠加。
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        tonalElevation = 0.dp,
                    ) {
                        TABS.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    if (currentRoute != tab.route) {
                                        navController.navigate(tab.route) {
                                            popUpTo(Routes.HOME) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.iconSelected else tab.icon,
                                        contentDescription = tab.label,
                                    )
                                },
                                label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                colors = NavigationBarItemDefaults.colors(
                                    // 选中态用**低饱和的近底色**，而不是默认的 secondaryContainer。
                                    // 默认值是一整块明显的色块，在只有三个 tab 的底栏上太抢眼，
                                    // 视觉重点应该留给图标和文字。
                                    indicatorColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                ),
                            )
                        }
                    }
                }
            },
        ) { inner ->
            NavHost(
                navController = navController,
                startDestination = Routes.HOME,
                modifier = if (immersive) {
                    Modifier.fillMaxSize()
                } else {
                    Modifier.fillMaxSize().padding(inner)
                },
            ) {
                composable(Routes.HOME) {
                    HomeScreen(
                        container = container,
                        imgDomains = imgDomains,
                        onAlbumClick = { navController.navigate(Routes.detail(it.id)) },
                        onSearchClick = { navController.navigate(Routes.SEARCH) },
                    )
                }

                composable(Routes.SHELF) {
                    ShelfScreen(
                        viewModel = viewModel(factory = ShelfViewModel.factory(container)),
                        imgDomains = imgDomains,
                        onOpenDetail = { navController.navigate(Routes.detail(it)) },
                        // 浏览记录点进去是「继续阅读」，直接进阅读器，少一跳
                        onContinueReading = { navController.navigate(Routes.reader(it)) },
                    )
                }

                composable(Routes.DOWNLOADS) {
                    DownloadsScreen(
                        viewModel = viewModel(factory = DownloadsViewModel.factory(container)),
                        imgDomains = imgDomains,
                        onOpenDetail = { navController.navigate(Routes.detail(it)) },
                    )
                }

                composable(Routes.SETTINGS) {
                    SettingsScreen(
                        viewModel = viewModel(factory = SettingsViewModel.factory(container)),
                        onOpenSection = { navController.navigate(Routes.settingsSection(it)) },
                    )
                }

                composable(
                    route = Routes.SETTINGS_SECTION,
                    arguments = listOf(
                        navArgument(Routes.ARG_SECTION) { type = NavType.StringType },
                    ),
                ) { entry ->
                    val section = SettingsSection.fromId(entry.arguments?.getString(Routes.ARG_SECTION))
                        ?: return@composable
                    // ★ 复用「设置」那一层的 ViewModel 实例，不要在这里新建。
                    // SettingsViewModel.init 会探测全部线路（真实的网络开销），
                    // 每个二级页各建一个实例的话，来回进出就会反复触发整轮探测。
                    // 用 getBackStackEntry(SETTINGS) 拿到的就是主页已经建好的那一个。
                    val settingsEntry = remember(entry) {
                        navController.getBackStackEntry(Routes.SETTINGS)
                    }
                    SettingsDetailScreen(
                        section = section,
                        viewModel = viewModel(
                            settingsEntry,
                            factory = SettingsViewModel.factory(container),
                        ),
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(
                    route = Routes.SEARCH,
                    arguments = listOf(
                        // 可选参数，形状同 READER 的 page：不带 kw 也能进（首页搜索框那条路径）
                        navArgument(Routes.ARG_KW) {
                            type = NavType.StringType
                            defaultValue = ""
                        },
                    ),
                ) { entry ->
                    SearchScreen(
                        viewModel = viewModel(factory = SearchViewModel.factory(container)),
                        imgDomains = imgDomains,
                        // NavController 自己会解码，这里拿到的是原文
                        initialQuery = entry.arguments?.getString(Routes.ARG_KW).orEmpty(),
                        onAlbumClick = { navController.navigate(Routes.detail(it.id)) },
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(
                    route = Routes.DETAIL,
                    arguments = listOf(navArgument(Routes.ARG_AID) { type = NavType.LongType }),
                ) { entry ->
                    val aid = entry.arguments?.getLong(Routes.ARG_AID) ?: return@composable
                    DetailScreen(
                        viewModel = viewModel(
                            factory = DetailViewModel.factory(container, aid),
                        ),
                        imgDomains = imgDomains,
                        onBack = { navController.popBackStack() },
                        onRead = { startPage -> navController.navigate(Routes.reader(aid, startPage)) },
                        // 点标签 = 搜这个词。push 而不是 popUpTo ——
                        // 系统返回键应该回到这本作品的详情页。
                        onTagClick = { tag -> navController.navigate(Routes.search(tag)) },
                        // 点详情页那行下载状态 = 去下载页。**不加 `popUpTo(HOME)`** ——
                        // 那是底栏切换用的（会把整条栈弹平），在这里会把详情页一起弹掉，
                        // 用户看完进度想回详情还得重新找。压在上面、返回回到详情才对。
                        onOpenDownloads = {
                            navController.navigate(Routes.DOWNLOADS) { launchSingleTop = true }
                        },
                    )
                }

                composable(
                    route = Routes.READER,
                    arguments = listOf(
                        navArgument(Routes.ARG_AID) { type = NavType.LongType },
                        navArgument(Routes.ARG_PAGE) {
                            type = NavType.IntType
                            defaultValue = Routes.NO_START_PAGE
                        },
                    ),
                ) { entry ->
                    val aid = entry.arguments?.getLong(Routes.ARG_AID) ?: return@composable
                    val startPage = entry.arguments
                        ?.getInt(Routes.ARG_PAGE)
                        ?.takeIf { it != Routes.NO_START_PAGE }
                    ReaderScreen(
                        viewModel = viewModel(
                            factory = ReaderViewModel.factory(container, aid, startPage),
                        ),
                        onBack = { navController.popBackStack() },
                    )
                }
            }
        }
    }
}
