package com.nekotoon.app.ui.uploader

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FilterAltOff
import androidx.compose.material.icons.outlined.PersonOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.data.api.dto.UserBrief
import com.nekotoon.app.ui.common.AlbumListPane
import com.nekotoon.app.ui.common.AppTopBar
import com.nekotoon.app.ui.common.EmptyBox
import com.nekotoon.app.ui.common.ListToolbar
import com.nekotoon.app.ui.common.ListTopConnection
import com.nekotoon.app.ui.common.LoadingBox
import com.nekotoon.app.ui.common.LocalListTopConnection
import com.nekotoon.app.ui.common.ToolbarFilter
import com.nekotoon.app.ui.common.UserAvatar
import com.nekotoon.app.ui.home.rememberHeaderTopConnection
import com.nekotoon.app.ui.search.FacetKind
import com.nekotoon.app.ui.search.SearchFacetSheet
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import kotlin.math.roundToInt

/**
 * 投稿者页：某一投稿者上传的全部作品。
 *
 * 布局与搜索页相近 —— 头部（头像 / 名字 / 投稿数）+ 工具条（两枚取值 chip +
 * 视图切换）+ 分页列表。**筛选是客户端对已加载作品的投影**，服务端不支持，见 VM。
 *
 * 下滑时**只收起头部**（头像 / 名字 / 投稿数），顶栏常驻并淡入上传者名字；
 * 工具条固定在列表上方，始终可用。收起量走 M3 的 `exitUntilCollapsedScrollBehavior`，
 * 与首页同一套记账。
 *
 * 数据是 cursor 分页，见 `UploaderViewModel`。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UploaderScreen(
    viewModel: UploaderViewModel,
    name: String,
    imgDomains: List<String>,
    onBack: () -> Unit,
    onAlbumClick: (AlbumBrief) -> Unit,
    modifier: Modifier = Modifier,
) {
    val page by viewModel.page.collectAsStateWithLifecycle()
    val facets by viewModel.facets.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val viewMode by viewModel.viewMode.collectAsStateWithLifecycle()
    val user by viewModel.user.collectAsStateWithLifecycle()

    // 路由带来的名字只用于第一帧；接口回来之后以 `user.name` 为准（可能改过名）。
    val uploaderName = user?.name?.takeIf { it.isNotBlank() } ?: name

    var openFacet by remember { mutableStateOf<FacetKind?>(null) }

    // 有已加载的作品就摆工具条 —— 哪怕筛完为空，也得留着这两枚 chip 让用户换取值。
    // 首屏加载中仍显示，否则内容落地时整块会往下跳 48dp。
    val showToolbar = facets.loaded > 0 || (!page.loadedOnce && page.error == null)

    // ---- 滚动收起（与首页同一套 M3 记账） ----
    //
    // 顶栏常驻、只显示名字；它下面的「头部」跟着手指收掉，工具条不参与。
    // 收起量全部由 M3 的 `exitUntilCollapsedScrollBehavior` 累加，不自研增量记账。
    val behavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val behaviorState = behavior.state

    // 可收起块（**只有头部**，工具条不跟着收）的实测高。
    // **只在布局期读**，否则每滚一帧都重组整块。
    var collapsiblePx by remember { mutableIntStateOf(0) }
    // 75% 而不是过半：头部里那行名字在自己那块偏下的位置，只收一半时它还在屏幕上。
    // 等它基本被裁掉再淡入顶栏的名字，避免两行同名同时可见。
    val collapsed by remember {
        derivedStateOf {
            collapsiblePx > 0 && -behaviorState.heightOffset > collapsiblePx * 0.75f
        }
    }
    // 头部名字基本离场后，名字才淡入顶栏。
    val titleAlpha by animateFloatAsState(
        targetValue = if (collapsed) 1f else 0f,
        animationSpec = Motion.fade(),
        label = "uploaderTitleAlpha",
    )

    // 下拉到底的余量必须先展开头部（连接挂在 PTR 内容里才收得到），
    // 程序性复位（换筛选回顶）则靠位置上报 —— 两件事与首页同源。
    val headerConnection = rememberHeaderTopConnection(behavior)
    val listTop = remember(behavior, headerConnection) {
        ListTopConnection(
            nestedScroll = headerConnection,
            onAtTop = { atTop ->
                if (atTop && behaviorState.heightOffset < 0f) {
                    behaviorState.heightOffset = 0f
                    behaviorState.contentOffset = 0f
                }
            },
        )
    }

    CompositionLocalProvider(LocalListTopConnection provides listTop) {
        Column(modifier.fillMaxSize()) {
            AppTopBar(
                onBack = onBack,
                title = uploaderName.ifBlank { "上传者" },
                titleAlpha = titleAlpha,
            )

            // 可收起块：只有头部。高度跟着收起量缩，内容同步上移。
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clipToBounds()
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        val collapse = if (collapsiblePx == 0) {
                            0
                        } else {
                            (-behaviorState.heightOffset).roundToInt()
                                .coerceIn(0, collapsiblePx)
                        }
                        layout(placeable.width, (placeable.height - collapse).coerceAtLeast(0)) {
                            placeable.place(0, -collapse)
                        }
                    },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        // 量的是自然高，不受上面那层裁剪影响。
                        .onSizeChanged { size ->
                            if (size.height != collapsiblePx) {
                                collapsiblePx = size.height
                                behaviorState.heightOffsetLimit = -size.height.toFloat()
                            }
                        },
                ) {
                    UploaderHeader(user = user, fallbackName = uploaderName)
                }
            }

            // 工具条**不参与收起** —— 筛选与视图切换要一直够得着。
            if (showToolbar) {
                // 与搜索页同一套：服务端没有筛选参数，这两维筛的是**已加载的作品**。
                // 没选时显示维度名（「类型」「语言」），不写「全部」—— 两枚并排时
                // 写两遍「全部」说不清是哪个维度的全部。
                ListToolbar(
                    viewMode = viewMode,
                    onViewModeChange = viewModel::setViewMode,
                    filters = listOf(
                        ToolbarFilter(
                            label = filter.type ?: FacetKind.TYPE.title,
                            active = filter.type != null,
                            onClick = { openFacet = FacetKind.TYPE },
                        ),
                        ToolbarFilter(
                            label = filter.variant ?: FacetKind.VARIANT.title,
                            active = filter.variant != null,
                            onClick = { openFacet = FacetKind.VARIANT },
                        ),
                    ),
                )
            }

            AlbumListPane(
                page = page,
                imgDomains = imgDomains,
                onAlbumClick = onAlbumClick,
                onRetry = viewModel.pager::retry,
                onLoadMore = viewModel.pager::loadMore,
                onRefresh = viewModel.pager::pullRefresh,
                viewMode = viewMode,
                emptyContent = {
                    if (filter.active) {
                        // 续拉正在跑（`UploaderViewModel` 的 init）：这一格马上会有东西。
                        if (page.loading) {
                            LoadingBox(Modifier.fillMaxWidth())
                        } else {
                            EmptyBox(
                                icon = Icons.Outlined.FilterAltOff,
                                title = "已加载的结果里没有符合的",
                                description = "换个取值试试。",
                            )
                        }
                    } else {
                        EmptyBox(
                            icon = Icons.Outlined.PersonOff,
                            title = "该用户暂无投稿",
                        )
                    }
                },
                // 换取值不会清空列表（投的是同一摞作品的另一个投影），
                // `cleared` 那条兜不住 —— 交给 resetKey 回顶。
                resetKey = filter,
                onAddDownload = viewModel::addToQueue,
                onAddFavorite = viewModel::addFavorite,
                onRemoveFavorite = viewModel::removeFavorite,
                // 同分类 / 搜索页：Column 给非 weight 子项的是完整入站高度约束，
                // 不加 weight 列表会拿满全屏高、底部被顶出屏幕。
                // 收起记账挂在列表的外层（M3 走 pre-scroll），展开那一半见 listTop。
                modifier = Modifier
                    .weight(1f)
                    .nestedScroll(behavior.nestedScrollConnection),
            )
        }
    }

    openFacet?.let { kind ->
        SearchFacetSheet(
            kind = kind,
            group = when (kind) {
                FacetKind.TYPE -> facets.types
                FacetKind.VARIANT -> facets.variants
            },
            selected = when (kind) {
                FacetKind.TYPE -> filter.type
                FacetKind.VARIANT -> filter.variant
            },
            loaded = facets.loaded,
            onSelect = { value ->
                when (kind) {
                    FacetKind.TYPE -> viewModel.selectType(value)
                    FacetKind.VARIANT -> viewModel.selectVariant(value)
                }
                openFacet = null
            },
            onDismiss = { openFacet = null },
        )
    }
}

/**
 * 页面头部：头像 + 名字 + 投稿总数。
 *
 * 接口的 `user` 只有 `id` / `name` / `avatar` / `tougao` 四个字段，**没有个性签名**，
 * 所以这里不再硬凑一行副标题。
 *
 * 头像 / 名字先按路由带来的值显示，接口回来后再以 `user` 为准（可能改过名）。
 */
@Composable
private fun UploaderHeader(user: UserBrief?, fallbackName: String) {
    val name = user?.name?.takeIf { it.isNotBlank() } ?: fallbackName

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        UserAvatar(
            url = user?.avatar,
            modifier = Modifier.size(Sizes.Avatar),
        )
        Text(
            text = name.ifBlank { "未知上传者" },
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
        if (user != null && user.tougao > 0) {
            Text(
                text = "已投稿 ${user.tougao} 部作品",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}
