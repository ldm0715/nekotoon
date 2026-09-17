package com.wnacgreader.app.ui.nav

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.wnacgreader.app.ui.common.LocalImgDomains
import com.wnacgreader.app.ui.common.LocalWorkMode
import com.wnacgreader.app.ui.common.WorkModeDialog
import com.wnacgreader.app.ui.detail.DetailScreen
import com.wnacgreader.app.ui.detail.DetailViewModel
import com.wnacgreader.app.ui.home.HomeScreen
import com.wnacgreader.app.ui.reader.ReaderScreen
import com.wnacgreader.app.ui.reader.ReaderViewModel
import com.wnacgreader.app.ui.search.SearchScreen
import com.wnacgreader.app.ui.search.SearchViewModel
import com.wnacgreader.app.ui.settings.SettingsScreen
import com.wnacgreader.app.ui.settings.SettingsViewModel
import com.wnacgreader.app.ui.shelf.ShelfScreen
import com.wnacgreader.app.ui.shelf.ShelfViewModel
import kotlinx.coroutines.launch

object Routes {
    /** 底部导航三个 tab */
    const val HOME = "home"
    const val SHELF = "shelf"
    const val SETTINGS = "settings"

    /** 二级页 —— 带返回，不显示底栏 */
    const val SEARCH = "search"
    const val DETAIL = "detail/{aid}"
    const val READER = "reader/{aid}"

    fun detail(aid: Long) = "detail/$aid"
    fun reader(aid: Long) = "reader/$aid"

    const val ARG_AID = "aid"
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

// 只用核心图标集（material-icons-core 随 material3 一起来），
// 避免为几个图标拖进 10MB 的 material-icons-extended
private val TABS = listOf(
    Tab(Routes.HOME, "首页", Icons.Filled.Home),
    Tab(Routes.SHELF, "书架", Icons.Filled.List),
    Tab(Routes.SETTINGS, "设置", Icons.Filled.Settings),
)

private val TAB_ROUTES = TABS.map { it.route }.toSet()

@Composable
fun AppNavHost(container: AppContainer, modifier: Modifier = Modifier) {
    val navController = rememberNavController()
    val lineState by container.lineManager.state.collectAsStateWithLifecycle()
    // 有序：用户固定的图片域名排第一，其余按实测 TTFB 升序（见 LinesUiState.orderedImgDomains）。
    // 全 App 的封面都走 coverUrl(...) → first()，所以传这个就能让用户的选择自动生效。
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

    // 首次启动先问清楚显示级别 —— 这一步必须在任何图片请求之前
    if (!workModeAsked) {
        WorkModeDialog(
            onChoose = { mode -> scope.launch { container.settings.setWorkMode(mode) } },
        )
    }

    CompositionLocalProvider(
        LocalWorkMode provides workMode,
        // 阅读器的域名降级链要用它，穿透四层传参纯属噪声
        LocalImgDomains provides imgDomains,
    ) {
        Scaffold(
            modifier = modifier.fillMaxSize(),
            bottomBar = {
                if (showBottomBar) {
                    NavigationBar {
                        TABS.forEach { tab ->
                            NavigationBarItem(
                                selected = currentRoute == tab.route,
                                onClick = {
                                    if (currentRoute != tab.route) {
                                        navController.navigate(tab.route) {
                                            popUpTo(Routes.HOME) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
                                },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label) },
                            )
                        }
                    }
                }
            },
        ) { inner ->
            NavHost(
                navController = navController,
                startDestination = Routes.HOME,
                modifier = Modifier.fillMaxSize().padding(inner),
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

                composable(Routes.SETTINGS) {
                    SettingsScreen(
                        viewModel = viewModel(factory = SettingsViewModel.factory(container)),
                    )
                }

                composable(Routes.SEARCH) {
                    SearchScreen(
                        viewModel = viewModel(factory = SearchViewModel.factory(container.browseRepo)),
                        imgDomains = imgDomains,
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
                        onRead = { navController.navigate(Routes.reader(it.id)) },
                    )
                }

                composable(
                    route = Routes.READER,
                    arguments = listOf(navArgument(Routes.ARG_AID) { type = NavType.LongType }),
                ) { entry ->
                    val aid = entry.arguments?.getLong(Routes.ARG_AID) ?: return@composable
                    ReaderScreen(
                        viewModel = viewModel(
                            factory = ReaderViewModel.factory(container, aid),
                        ),
                        onBack = { navController.popBackStack() },
                    )
                }
            }
        }
    }
}
