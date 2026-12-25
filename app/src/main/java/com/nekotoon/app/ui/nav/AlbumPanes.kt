package com.nekotoon.app.ui.nav

import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.Sizes
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import com.nekotoon.app.di.AppContainer
import com.nekotoon.app.ui.common.LocalBottomBarOverlap
import com.nekotoon.app.ui.common.LocalSelectedAlbum
import com.nekotoon.app.ui.detail.DetailScreen
import com.nekotoon.app.ui.detail.DetailViewModel
import com.nekotoon.app.ui.theme.LocalImmersiveView
import com.nekotoon.app.ui.theme.supportsTwoPanes
import com.nekotoon.app.ui.theme.tabletLayout

/** 与来源页同寿命，每个来源只保留当前作品的 ViewModel。 */
internal class AlbumPaneState(private val saved: SavedStateHandle) : ViewModel(), ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()
    var aid by mutableStateOf(saved.get<Long>("aid"))
        private set
    var expanded by mutableStateOf(saved.get<Boolean>("expanded") ?: false)
        private set

    fun select(value: Long?) {
        if (aid == value) return
        viewModelStore.clear()
        saved["aid"] = value
        aid = value
        if (value == null) expand(false)
    }

    fun expand(value: Boolean) {
        saved["expanded"] = value
        expanded = value
    }

    fun back(canSplit: Boolean) {
        if (canSplit && expanded) expand(false) else select(null)
    }

    override fun onCleared() = viewModelStore.clear()
}

internal fun fitsAlbumPanes(available: Dp, fontScale: Float): Boolean =
    available >= Sizes.AlbumPaneMin * 2 * fontScale.coerceAtLeast(1f)

internal class AlbumNavigation(
    val container: AppContainer,
    val nav: NavHostController,
    val onHome: () -> Unit,
)

/** 让来源页始终留在原来的组合位置，收起或展开详情只改变测量宽度。 */
@Composable
internal fun AlbumPanes(
    navigation: AlbumNavigation,
    imgDomains: List<String>,
    modifier: Modifier,
    state: AlbumPaneState = viewModel(),
    active: Boolean = true,
    content: @Composable (open: (Long) -> Unit) -> Unit,
) {
    val tablet = tabletLayout
    val aid = state.aid
    val nav = navigation.nav
    BoxWithConstraints(modifier) {
        val canSplit = supportsTwoPanes && fitsAlbumPanes(maxWidth, LocalDensity.current.fontScale)
        val split = aid != null && canSplit && !state.expanded
        val covered = aid != null && !split
        val fraction = if (split) 0.5f else 1f
        Box(
            Modifier.fillMaxHeight().fillMaxWidth(fraction)
                .then(if (split) Modifier.clipToBounds() else Modifier)
                .then(if (covered) Modifier.clearAndSetSemantics {} else Modifier),
        ) {
            CompositionLocalProvider(LocalSelectedAlbum provides aid) {
                content { target ->
                    if (tablet || aid != null) state.select(target)
                    else nav.navigate(Routes.detail(target))
                }
            }
        }
        BackHandler(enabled = active && aid != null) { state.back(canSplit) }
        if (aid != null) {
            val reveal = remember(aid) { Animatable(0f) }
            LaunchedEffect(reveal) { reveal.animateTo(1f, Motion.fade()) }
            Box(
                Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(fraction)
                    .clipToBounds()
                    .background(MaterialTheme.colorScheme.background)
                    .blockTouches()
                    .graphicsLayer {
                        alpha = reveal.value
                        translationX = (1f - reveal.value) * Spacing.xl.toPx()
                    },
            ) {
                CompositionLocalProvider(LocalBottomBarOverlap provides 0.dp, LocalImmersiveView provides false) {
                    key(aid) {
                        DetailScreen(
                            viewModel = viewModel(
                                viewModelStoreOwner = state,
                                key = "pane-$aid",
                                factory = DetailViewModel.factory(navigation.container, aid),
                            ),
                            imgDomains = imgDomains,
                            onBack = { state.back(canSplit) },
                            onBackToHome = navigation.onHome,
                            onRead = { target, page, sid, cached ->
                                nav.navigate(Routes.reader(target, page, sid, cached))
                            },
                            onTagClick = { nav.navigate(Routes.search(it)) },
                            onAlbumClick = { state.select(it.id) },
                            onUploaderClick = { uid, name -> nav.navigate(Routes.uploader(uid, name)) },
                            onSearchTitle = { nav.navigate(Routes.search(it, fillOnly = true)) },
                            onExpand = if (split) ({ state.expand(true) }) else null,
                            backEnabled = active,
                        )
                    }
                }
            }
            if (split) VerticalDivider(Modifier.align(Alignment.Center), color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}
