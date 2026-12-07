package com.nekotoon.app.ui.detail

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material.icons.outlined.Whatshot
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nekotoon.app.data.api.coverUrl
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.data.api.dto.AlbumDetail
import com.nekotoon.app.data.api.dto.ChapterBrief
import com.nekotoon.app.ui.common.PillButton
import com.nekotoon.app.ui.common.SeriesIcon
import com.nekotoon.app.ui.common.chapterLabel
import com.nekotoon.app.ui.common.isolateHorizontalScroll
import com.nekotoon.app.ui.common.pagesLabel
import com.nekotoon.app.ui.common.seriesStatusLabel
import com.nekotoon.app.ui.series.ChapterSheet
import com.nekotoon.app.ui.series.ChapterSheetMode
import com.nekotoon.app.data.prefs.WorkMode
import com.nekotoon.app.data.repo.ReaderPage
import com.nekotoon.app.ui.common.AiInlineBadges
import com.nekotoon.app.ui.common.AlbumCover
import com.nekotoon.app.ui.common.AppTextButton
import com.nekotoon.app.ui.common.AppTopBar
import com.nekotoon.app.ui.common.DownloadToggle
import com.nekotoon.app.ui.common.ErrorBox
import com.nekotoon.app.ui.common.FavoriteGroupPickerSheet
import com.nekotoon.app.ui.common.GroupPickerIntent
import com.nekotoon.app.ui.common.FavoriteToggle
import com.nekotoon.app.ui.common.IconButtonSurface
import com.nekotoon.app.ui.shelf.TagGroupPickerSheet
import com.nekotoon.app.ui.common.LoadingBox
import com.nekotoon.app.ui.common.LocalMorphFlight
import com.nekotoon.app.ui.common.LocalNotifier
import com.nekotoon.app.ui.common.MorphContent
import com.nekotoon.app.ui.common.MorphFlight
import com.nekotoon.app.ui.common.coverMorphKey
import com.nekotoon.app.ui.common.LocalWorkMode
import com.nekotoon.app.ui.common.PrimaryButton
import com.nekotoon.app.ui.common.RowChevron
import com.nekotoon.app.ui.common.SectionTitle
import com.nekotoon.app.ui.common.freeTextSuppressed
import com.nekotoon.app.ui.common.maskedTitle
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.LocalWindowWidth
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.WindowWidth
import com.nekotoon.app.ui.theme.cardContainer

/**
 * 作品详情页。
 *
 * ## 层级
 *
 * 一屏里只有一个第一优先级元素（作品标题，`titleLarge`）和一个主按钮
 * （开始阅读）。下载和收藏都收进顶栏右上角的小图标。
 *
 * ## 下载为什么从内容区搬走了
 *
 * 之前内容区那个 `DownloadBlock` 一个按钮扛 6 种状态文案，还带进度条和取消按钮，
 * 和「开始阅读」抢视觉权重。现在顶栏那个图标是**纯开关**（加了没有、点了就加），
 * 进度和控制全在下载页。
 *
 * ⚠️ 内容区原来还留了一行只读状态（「已加入下载队列 · 等待下载」），2026-09-21 **删掉了**：
 * 那行信息是冗余的 —— 顶栏那枚 **图标本身就带状态**（`Download` ↔ `DownloadDone`），
 * 点完当场翻面就是反馈；进度和控制本来就在下载页。一页里为同一件事给两处提示，
 * 只会把读者从「开始阅读」上引开。
 *
 * ## 为什么不再有卡片
 *
 * 之前是**三张同权重的 20dp 圆角卡片**竖着堆（信息卡片 / 标签卡片 / 简介卡片），
 * 每张都是「圆角块 + 内边距」，看不出哪里是重点。
 *
 * 现在**只有首屏一张卡**（封面 + 标题 + 元信息），其余各块仍直接铺在页面底色上，
 * 靠字号和两级间距分层。页面里因此有一个明确的主块，而不是每块都裹一层圆角壳。
 * 卡用 `cardContainer` + [AppShapes.Card]（12dp）—— 与全 App 的内容卡同一档色与圆角。
 *
 * ⚠️ 按钮**不在卡里**：见 `PrimaryButton` 调用处那条说明。
 *
 * ## 顶栏
 *
 * 用共享的 [AppTopBar]（普通 `Row`，不是 `TopAppBar`，原因见它的注释）。
 * **不传标题** —— 作品标题在内容区里已经是 `titleLarge`，顶栏再来一个会打架。
 */
@Composable
fun DetailScreen(
    viewModel: DetailViewModel,
    imgDomains: List<String>,
    onBack: () -> Unit,
    /**
     * 一步退回首页，把压在详情上面的**所有**二级页一起弹掉。
     *
     * 存在的理由：详情页可以一路点推荐叠下去（详情 → 详情 → …），
     * 也可能从搜索/标签拐进来，连按返回键爬回首页要好几次。
     */
    onBackToHome: () -> Unit,
    /**
     * 打开阅读器。[aid] 是要读的那一本（合集时是某一话），`sid` 是所属合集（普通作品为 `null`），
     * `startPage` 为 null 表示按保存的进度继续。
     */
    onRead: (aid: Long, startPage: Int?, sid: Long?) -> Unit,
    /** 点标签 = 用这个词去搜。 */
    onTagClick: (String) -> Unit,
    /** 点「热门推荐」里的一本 = 进那本的详情页。 */
    onAlbumClick: (AlbumBrief) -> Unit,
    /** 点信息栏的上传者 = 查看这个投稿者的全部作品。 */
    onUploaderClick: (uid: Long, name: String) -> Unit,
    /** 标题弹窗里的「搜索」：把标题填进搜索框（不自动搜）。 */
    onSearchTitle: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var groupPickerOpen by remember { mutableStateOf(false) }
    var tagSelecting by remember { mutableStateOf(false) }
    var selectedTags by remember { mutableStateOf<Set<String>>(emptySet()) }
    var tagGroupSheetOpen by remember { mutableStateOf(false) }
    var shareOpen by remember { mutableStateOf(false) }
    var titleDialogOpen by remember { mutableStateOf(false) }
    var chapterSheet by remember { mutableStateOf<ChapterSheetMode?>(null) }
    val workMode = LocalWorkMode.current

    // 提示条全 App 只有 `AppNavHost` 上那一处，这里只取发送入口。
    val notify = LocalNotifier.current
    val context = LocalContext.current

    // 标签选择态是页面内的临时状态：返回键只退出选择，不离开详情页
    BackHandler(enabled = tagSelecting) {
        tagGroupSheetOpen = false
        tagSelecting = false
    }

    /**
     * 把一段文本写进剪贴板并给出反馈。分享面板的每一行都走这里。
     *
     * 走系统剪贴板而不是 Compose 的 `LocalClipboardManager`
     * （后者在 compose-ui 1.9 起已被 `LocalClipboard` 取代）。
     *
     * 提示不能省：Android 13+ 系统自己会弹一个剪贴板浮层，但 minSdk 26 —— 8~12 上什么都没有。
     */
    fun copy(text: String, label: String) {
        context.getSystemService(ClipboardManager::class.java)
            ?.setPrimaryClip(ClipData.newPlainText(label, text))
        notify("已复制「$label」")
    }

    Column(modifier.fillMaxSize()) {
        // 返回入口必须在**所有**状态下都在 —— 错误态的 ErrorBox 是全屏的，
        // 没有它用户只能靠系统返回手势，而这个页面本来就是从列表点进来的，
        // 用户的心理模型是「有个返回按钮」。
        // 标题不传：作品标题在内容区里已经是 titleLarge，顶栏再来一个会打架。
        AppTopBar(
            onBack = onBack,
            actions = {
                // 「回到首页」**无条件显示**，和下面那两个不一样 ——
                // 它的用途是「从任意深度一次出来」，详情没加载出来时（转圈/报错）
                // 恰恰是最想一键脱身的时候，这时候把它藏掉等于没有。
                IconButtonSurface(
                    icon = Icons.Outlined.Home,
                    contentDescription = "回到首页",
                    onClick = onBackToHome,
                )
                // 收藏和下载都是纯本地的，但入队要拿 title / 封面 / 页数构造记录，
                // 详情没读出来之前这些都没有，所以加载完再显示。
                //
                // `container = true`：详情页顶栏是普通 `Row`，按钮要自己的圆形底。
                // 阅读器那处**不传** —— 它顶栏本身已经是一条浮起胶囊。
                state.detail?.let { detail ->
                    // 分享面板要的标题 / 编号同样得等详情回来，所以和下面两个一起显示
                    IconButtonSurface(
                        icon = Icons.Outlined.Share,
                        contentDescription = "分享",
                        onClick = { shareOpen = true },
                    )
                    if (detail.is_series) {
                        // 合集不能整本入队，下载键改为打开章节多选
                        IconButtonSurface(
                            icon = Icons.Outlined.Download,
                            contentDescription = "下载章节",
                            onClick = { chapterSheet = ChapterSheetMode.DOWNLOAD },
                        )
                    } else {
                        DownloadToggle(
                            download = state.download,
                            pageCount = detail.pages,
                            onAdd = viewModel::addToQueue,
                            onRemove = viewModel::removeFromQueue,
                            container = true,
                        )
                    }
                    FavoriteToggle(
                        favorite = state.favorite,
                        onToggle = viewModel::toggleFavorite,
                        // 长按 = 组织到分组。**不在这里写收藏** —— 写入统一在弹层确认时完成，
                        // 否则「打开弹层又点取消」会留下一次用户没要的收藏。
                        onLongClick = { groupPickerOpen = true },
                        container = true,
                    )
                }
            },
        )

        when {
            // ⚠️ 三个分支都必须 `weight(1f)`：Column 给非 weight 子项的是完整入站
            // 高度约束，内容区（fillMaxSize）会拿满全屏高 —— 加上顶栏的高度，
            // 滚动区底部 ~56dp 被顶出屏幕，滑到底也看不到最后的预览行
            // （同 `ShelfScreen` 里那条注释）。加载 / 错误态给了 weight，
            // 居中点才落在顶栏以下的可视区中心。
            state.error != null -> ErrorBox(state.error!!, onRetry = viewModel::load, modifier = Modifier.weight(1f))
            // ⚠️ **数据没回来时也要先把封面画上**，不能用一片 LoadingBox 顶着。
            //
            // 理由不是好看，是**封面形变**：它得在第一帧就量到「该落到哪儿」。
            // 早先这里直接给了 `LoadingBox`，封面要等详情数据（约 0.4~0.6s）才组合，
            // 而形变那条弹簧 0.5s 就跑完了 —— 落点永远赶不上，用户看到的是「什么都没发生」。
            //
            // 封面 URL 在**点卡片的那一刻**就已知（`MorphFlight` 里带着），没必要等网络。
            // 位置也是稳的：封面 126×168dp，而卡片右栏通常比它矮（见首屏卡那段注释），
            // **卡片高度由封面决定**，所以提前画出来不会等数据回来时跳一下。
            state.detail == null -> {
                val stub = LocalMorphFlight.current
                if (stub != null) {
                    DetailCoverStub(modifier = Modifier.weight(1f), flight = stub)
                } else {
                    LoadingBox(modifier = Modifier.weight(1f))
                }
            }
            else -> DetailContent(
                modifier = Modifier.weight(1f),
                detail = state.detail!!,
                imgDomains = imgDomains,
                resumePage = state.resumePage,
                series = if (state.isSeries) {
                    SeriesBlockData(
                        chapters = state.chapters,
                        failed = state.chaptersFailed,
                        selected = state.selectedChapter,
                        selectedPage = state.chapterProgress?.pageIndex?.takeIf { it > 0 },
                        onSelect = viewModel::selectChapter,
                        onRetry = viewModel::retryChapters,
                        onOpenAll = { chapterSheet = ChapterSheetMode.PICK },
                    )
                } else {
                    null
                },
                previewPages = state.previewPages,
                previewLoading = state.previewLoading,
                previewFailed = state.previewFailed,
                onRetryPreview = viewModel::retryPreview,
                recommends = listOf(
                    RecommendSectionData(
                        title = "看过这本的人也看了",
                        icon = Icons.Outlined.Group,
                        albums = state.alsoRead,
                        failed = state.alsoReadFailed,
                        onRetry = viewModel::retryAlsoRead,
                    ),
                    RecommendSectionData(
                        title = "相似标签推荐",
                        icon = Icons.Outlined.Tag,
                        albums = state.tagRec,
                        failed = state.tagRecFailed,
                        onRetry = viewModel::retryTagRec,
                    ),
                    RecommendSectionData(
                        title = "热门推荐",
                        icon = Icons.Outlined.Whatshot,
                        albums = state.recommend,
                        failed = state.recommendFailed,
                        onRetry = viewModel::retryRecommend,
                    ),
                ),
                onRead = onRead,
                onTagClick = onTagClick,
                onManageTags = {
                    state.detail?.let { detail ->
                        // 进来时先勾上这本已经收藏的标签；取消勾选 = 取消收藏（全局）
                        selectedTags = detail.tags.filter { it in state.favoriteTags.keys }.toSet()
                        tagSelecting = true
                    }
                },
                selectingTags = tagSelecting,
                selectedTags = selectedTags,
                onTagToggle = { tag ->
                    selectedTags = if (tag in selectedTags) {
                        selectedTags - tag
                    } else {
                        selectedTags + tag
                    }
                },
                onCancelTagSelection = { tagSelecting = false },
                onConfirmTagSelection = {
                    if (selectedTags.isEmpty()) {
                        // 一个都没勾：把这一本上的标签全部取消收藏，不需要选分组
                        viewModel.setFavoriteTags(emptySet(), emptyMap())
                        tagSelecting = false
                    } else {
                        tagGroupSheetOpen = true
                    }
                },
                onAlbumClick = onAlbumClick,
                onUploaderClick = onUploaderClick,
                // 隐蔽 / 不出图档里标题是「作品 #id」，看全与拿去搜都没有意义，长按不响应。
                onTitleLongPress = if (workMode == WorkMode.OFF) {
                    { titleDialogOpen = true }
                } else {
                    null
                },
            )
        }
    }

    state.detail?.let { detail ->
        if (titleDialogOpen && workMode == WorkMode.OFF) {
            val title = maskedTitle(detail.title, detail.id, workMode)
            TitleDialog(
                title = title,
                onDismiss = { titleDialogOpen = false },
                onCopy = {
                    copy(title, "标题")
                    titleDialogOpen = false
                },
                onSearch = {
                    titleDialogOpen = false
                    onSearchTitle(title)
                },
            )
        }
    }

    chapterSheet?.let { mode ->
        ChapterSheet(
            mode = mode,
            sid = state.detail?.id ?: 0L,
            chapters = state.chapters,
            downloads = state.seriesDownloads,
            currentAid = state.selectedChapter?.id,
            seriesTitle = state.detail?.title.orEmpty(),
            seriesCover = state.detail?.cover.orEmpty(),
            imgDomains = imgDomains,
            onPick = viewModel::selectChapter,
            onDownload = viewModel::addChaptersToQueue,
            onDismiss = { chapterSheet = null },
        )
    }

    if (groupPickerOpen) {
        FavoriteGroupPickerSheet(
            groups = state.groups,
            checked = state.memberGroupIds,
            // 还没收藏时提示语要说清「勾了才会收藏」—— 这里不能为了好看撒谎。
            // 勾上任意分组再保存，`setGroups` 会顺手把这本一起收藏。
            intent = GroupPickerIntent.Single(favorited = state.favorite),
            onDismiss = { groupPickerOpen = false },
            onConfirm = { ids, newNames ->
                viewModel.setGroups(ids, newNames)
                groupPickerOpen = false
            },
        )
    }

    if (tagGroupSheetOpen) {
        state.detail?.let {
            val groups = state.tagGroups
            // 选中的标签若本来就同属一个分组，预选它；混合 / 未收藏 / 未分组则落在「未分组」
            val initialGroupId = selectedTags
                .map { name -> state.favoriteTags[name] }
                .distinct()
                .singleOrNull()
                ?.takeIf { id -> groups.any { g -> g.id == id } }

            TagGroupPickerSheet(
                title = "移入分组",
                hint = "选中的 ${selectedTags.size} 个标签会一起进这个分组。",
                initialGroupId = initialGroupId,
                groups = groups,
                ungroupedCount = state.favoriteTags.values.count { it == null },
                countOf = { id -> state.favoriteTags.values.count { it == id } },
                onDismiss = { tagGroupSheetOpen = false },
                onConfirm = { groupId, newGroupName ->
                    val groupName = newGroupName
                        ?: groups.firstOrNull { it.id == groupId }?.name
                    viewModel.setFavoriteTags(
                        selected = selectedTags,
                        groupByTag = selectedTags.associateWith { groupName },
                    )
                    tagGroupSheetOpen = false
                    tagSelecting = false
                },
            )
        }
    }

    // 分享面板。条目在组合期按当前作品算好 —— 隐蔽模式下标题已经被遮过（见 `shareItems`），
    // 所以面板里看到的、粘出去的，都是能见的那一份。
    state.detail?.let { detail ->
        if (shareOpen) {
            ShareSheet(
                items = shareItems(detail.title, detail.id, LocalWorkMode.current),
                onCopy = { item ->
                    copy(item.text, item.label)
                    shareOpen = false
                },
                onDismiss = { shareOpen = false },
            )
        }
    }
}

/**
 * 详情还没回来时的首屏：**只画封面那张卡**。
 *
 * 见 `DetailScreen` 里那段说明 —— 它存在的全部理由是给封面形变一个第一帧就能量到的落点。
 * 版面必须和 [DetailContent] 的首屏卡**逐项对齐**（外 Column 的边距、卡内 `Spacing.lg`、
 * 右栏 `weight(1f)`），否则落点会偏。
 */
@Composable
private fun DetailCoverStub(modifier: Modifier, flight: MorphFlight) {
    // 只有「飞行内容是封面」时才画得出来；标签那条腿跟这一页无关
    val cover = flight.content as? MorphContent.Cover ?: return
    val key = flight.key ?: return

    Column(modifier = modifier.padding(vertical = Spacing.sm)) {
        Column(
            modifier = Modifier.padding(horizontal = Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = AppShapes.Card,
                color = MaterialTheme.colorScheme.cardContainer,
            ) {
                Row(
                    modifier = Modifier.padding(Spacing.lg),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    AlbumCover(
                        coverUrl = cover.url,
                        albumId = cover.albumId,
                        modifier = Modifier
                            .width(Sizes.CoverDetail)
                            .aspectRatio(Sizes.CoverAspect)
                            .clip(AppShapes.Cover)
                            // 形变用：结构没变化，它得和 `DetailContent` 里那处一样报落点。
                            // ⚠️ **带上 key** —— 页面会叠好几层，报落点必须按 key
                            // 找自己那条腿，不能写栈顶（见 `MorphFlight.arrive`）。
                            .onGloballyPositioned { coords ->
                                flight.arrive(key, coords.boundsInWindow())
                            },
                    )
                    // 右栏留空即可 —— 它的高度其实不参与卡片高度（封面更高），
                    // 放个转圈反而会在数据回来时闪一下
                    Box(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun DetailContent(
    detail: AlbumDetail,
    imgDomains: List<String>,
    resumePage: Int?,
    /** 合集才有；普通作品为 `null` */
    series: SeriesBlockData?,
    previewPages: List<ReaderPage>,
    previewLoading: Boolean,
    previewFailed: Boolean,
    onRetryPreview: () -> Unit,
    recommends: List<RecommendSectionData>,
    onRead: (aid: Long, startPage: Int?, sid: Long?) -> Unit,
    onTagClick: (String) -> Unit,
    onManageTags: () -> Unit,
    selectingTags: Boolean,
    selectedTags: Set<String>,
    onTagToggle: (String) -> Unit,
    onCancelTagSelection: () -> Unit,
    onConfirmTagSelection: () -> Unit,
    onAlbumClick: (AlbumBrief) -> Unit,
    onUploaderClick: (uid: Long, name: String) -> Unit,
    /** 长按标题。`null` = 不响应（隐蔽 / 不出图档）。 */
    onTitleLongPress: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    // 封面形变用：把「该落到哪儿」报回去。不在飞行中时这里是 null，一行逻辑都不变。
    val flight = LocalMorphFlight.current

    // 宽屏下首屏改成两栏（封面卡 + 标签并排），见下面首屏那一段的说明。
    val wide = LocalWindowWidth.current != WindowWidth.COMPACT

    Column(
        // modifier 由调用方给 `weight(1f)`（限到顶栏以下的剩余空间，见调用处注释），
        // 这里再 fillMaxSize 把它撑满。
        //
        // ⚠️ **左右边距不在这层**，由各块自己加（`padding(horizontal = Spacing.lg)`）。
        // 唯一的原因是最底下那条「热门推荐」横向行必须**通栏**才能横滑到屏幕边缘 ——
        // 容器带边距的话它的视口就是收窄的，两侧各留一块永远划不到的空白。
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = Spacing.sm),
        // **两级间距**：块与块 24dp。块内是 8dp，分散在各块自己的 `spacedBy(Spacing.sm)` 里。
        //
        // 设置页是「组间 28 / 组内 2」、列表是「行间 8」—— 详情页这条是同一套思路的第三档，
        // 因为它的「块」既不是设置分组也不是列表行。原来全页只有一档 16dp，
        // 读起来是一道平推的流水，数不出有几块。
        verticalArrangement = Arrangement.spacedBy(Spacing.xl),
    ) {
        // 首屏：封面 + 标题 + 元信息，**一张卡**。
        //
        // 原来这三样直接铺在页面底色上（09-17 那次去掉了「三张同权重的卡片」）。
        // 现在只把首屏收进一张卡，其余各块仍裸铺 —— 页面里有一个明确的「主块」，
        // 而不是每块都裹一层圆角壳。
        //
        // ⚠️ 卡里**不放按钮**：`Buttons.kt` 的 `PageActionButton` 已定规矩 ——
        // 提交型主动作通栏铺页面背景，药丸悬在矩形卡里会形成视觉断层。
        //
        // 宽屏下首屏是一**横向**排：左列（封面卡 + 「开始阅读」）+ 右列（标签）。
        // 窄屏时右列不组合，剩下的这个 `Column` 撑满整行 —— 与原来的单列逐像素一致。
        // 左列的实际高度，量出来给右列封顶用。
        //
        // ⚠️ **不能用 `Modifier.height(IntrinsicSize.Min)`**：它要求整棵子树能回答
        // intrinsic 测量，而子树里只要有一个 `SubcomposeLayout`（`BoxWithConstraints`、
        // `FlowRow`、lazy 列表…）就会当场抛 `IllegalStateException`。实测崩过，
        // 崩在 `TagBlock` 的 `BoxWithConstraints` 上。
        //
        // 初值取**封面那一格的高度** —— 卡片至少这么高，首帧不会比实际矮太多。
        val density = LocalDensity.current
        var leftHeight by remember { mutableStateOf(Sizes.CoverDetail / Sizes.CoverAspect) }

        Row(
            modifier = Modifier.padding(horizontal = Spacing.lg),
            horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .onSizeChanged { leftHeight = with(density) { it.height.toDp() } },
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = AppShapes.Card,
                color = MaterialTheme.colorScheme.cardContainer,
            ) {
                Column(
                    modifier = Modifier.padding(Spacing.lg),
                    verticalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    Row(
                        // ⚠️ **垂直居中，不是默认的 Top。** 封面固定 168dp 高，右栏内容
                        // （标题最多 78dp + 元信息 70dp）通常矮得多 —— 顶端对齐的话，
                        // 右栏下面会空出一大截，看上去「东西全挤在上面」。
                        // 居中之后两边各自留白，封面也不再孤零零地往下伸一截。
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                    ) {
                        AlbumCover(
                            coverUrl = coverUrl(detail.cover, imgDomains),
                            albumId = detail.id,
                            modifier = Modifier
                                .width(Sizes.CoverDetail)
                                .aspectRatio(Sizes.CoverAspect)
                                .clip(AppShapes.Cover)
                                // 形变用：报上落点。只在本次飞行还没记到时写一次（`arrive` 里有守卫），
                                // 否则页面一滚动落点就跟着变，飞行中的封面会追着手指跑。
                                .onGloballyPositioned { coords ->
                                    flight?.arrive(coverMorphKey(detail.id), coords.boundsInWindow())
                                },
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                        ) {
                            Text(
                                // 标题是这一页唯一的第一优先级元素
                                text = maskedTitle(detail.title, detail.id, LocalWorkMode.current),
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.titleLongPress(onTitleLongPress),
                            )

                            // 元信息逐项带标签。之前是「分类 · 页数 · 日期」点号拼一行，
                            // 唯独作者写了「作者：」——同一块信息两种规矩，扫读时找不准。
                            //
                            // 紧跟在标题下面（而不是甩到封面行下方占满整宽）：四个标签等宽（都是
                            // 两个字），值天然对齐成一列 —— 这是这一块唯一的「扫读锚点」。
                            // 元信息本身不加图标（`ui-design.md` §三「无图标」）；唯一的例外是
                            // 上传者行尾那枚尖括号 —— 它标的是「点了会去别处」，不是字段图标。
                            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                                detailMeta(detail, onUploaderClick).forEach { item ->
                                    MetaRow(
                                        label = item.label,
                                        value = item.value,
                                        onClick = item.onClick,
                                    )
                                }
                            }
                        }
                    }

                    // AI 标签通栏放在封面行下方，避免在窄右栏里折成两行把封面显得偏小。
                    if (detail.has_mtr || detail.has_mcolor) {
                        AiInlineBadges(
                            hasMtr = detail.has_mtr,
                            hasMcolor = detail.has_mcolor,
                            mcolorStyle = detail.mcolor_style,
                            showStyle = true,
                        )
                    }
                }
            }

            // 撑满**左列**（上面的卡片同宽）。宽屏下它因为左列变窄而自然比原来小，
            // 窄屏下左列就是整行 —— 与原来的通栏一致。
            // 合集读的是「继续那一话」，章节没拉到之前按钮禁用
            val selectedChapter = series?.selected
            PrimaryButton(
                onClick = {
                    if (series == null) {
                        onRead(detail.id, null, null)
                    } else {
                        selectedChapter?.let { onRead(it.id, null, detail.id) }
                    }
                },
                enabled = series == null || selectedChapter != null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    // 和书架那两处「页数」meta 同一个书形图标，全 App 只有这一个「读书」语义
                    imageVector = Icons.AutoMirrored.Filled.MenuBook,
                    contentDescription = null,
                    // 走全 App 四档图标尺寸里的「行首」一档，不单开一个按钮专用值
                    modifier = Modifier.size(Sizes.IconRow),
                )
                Text(
                    text = when {
                        series != null -> seriesReadLabel(
                            chapter = series.selected,
                            firstChapterId = series.chapters?.firstOrNull()?.id,
                            page = series.selectedPage,
                        )
                        resumePage != null -> "继续阅读（第 ${resumePage + 1} / ${detail.pages} 页）"
                        else -> "开始阅读（${detail.pages} 页）"
                    },
                    modifier = Modifier.padding(start = Spacing.sm),
                )
            }
            }

            // 宽屏：标签挪到这一行的右边，高度**封顶在左列上**（=「开始阅读」的下缘），
            // 超出在这块里滑 —— 既不会把按钮推下去，也不像「展开」那样把多出来的标签藏起来。
            if (wide && detail.tags.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        // 封顶在左列的高度上（= 「开始阅读」的下缘）
                        .height(leftHeight)
                        .verticalScroll(rememberScrollState()),
                ) {
                    TagBlock(
                        tags = detail.tags,
                        onTagClick = onTagClick,
                        onManageTags = onManageTags,
                        collapsible = false,
                        selecting = selectingTags,
                        selectedTags = selectedTags,
                        onTagToggle = onTagToggle,
                        onCancelSelecting = onCancelTagSelection,
                        onConfirmSelecting = onConfirmTagSelection,
                    )
                }
            }
        }

        // 简介。**排在标签与内容预览之上** —— 预览是增值信息（只有 8 张，取不到还能
        // 整块消失），让一句正文压在它下面要划过整个九宫格才看得到，不合适。
        //
        // 空串就整块不出现，和 detailMeta 的「缺项直接不出现」同一条原则：
        // 实测样本 aid=385414 就是 ""，给一块只写「暂无简介」的死块不如让它消失。
        //
        // 隐蔽模式下同样整块收起 —— 简介里常常就是标题原文，标题都遮成「作品 #id」了，
        // 底下再叉一段原文等于白遮。
        if (detail.desc.isNotBlank() && !freeTextSuppressed(LocalWorkMode.current)) {
            Column(
                modifier = Modifier.padding(horizontal = Spacing.lg),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                SectionTitle(icon = Icons.AutoMirrored.Outlined.Article, text = "简介")
                // 只有正文可长按选中复制 —— `SelectionContainer` 只包这一段，
                // 封面卡 / 按钮 / 标签胶囊 / 九宫格 / 推荐行都不在选区里
                // （长按缩略图不该选中旁边那行字）。
                //
                // ⚠️ 门禁**不用另加**：这一整块本身就只在 `WorkMode.OFF` 下渲染
                // （见上面那个 if），隐蔽 / 不出图两档里根本不存在可复制的简介。
                SelectionContainer {
                    Text(text = detail.desc, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        // tags 可能为空数组，也可能有值 —— 两种都要能正常显示，
        // 空值整块不出现那条判断在 `TagBlock` 里
        //
        // ⚠️ 宽屏下它已经挪到首屏那一行的右边（见上），这里**不要**再画一份。
        if (!wide) {
            TagBlock(
                tags = detail.tags,
                onTagClick = onTagClick,
                onManageTags = onManageTags,
                modifier = Modifier.padding(horizontal = Spacing.lg),
                selecting = selectingTags,
                selectedTags = selectedTags,
                onTagToggle = onTagToggle,
                onCancelSelecting = onCancelTagSelection,
                onConfirmSelecting = onConfirmTagSelection,
            )
        }

        // 内容预览。拿不到就整块不出现 —— 它是增值信息，不该在详情页上留个错误块。
        // 但**加载失败要给出重试**，静默消失会让人以为这本没有页图。
        // 合集的章节区块：一排可切换的话，预览跟着选中的那一话走
        if (series != null) {
            SeriesBlock(
                series = series,
                imgDomains = imgDomains,
                seriesCover = detail.cover,
                firstPage = previewPages.firstOrNull(),
                modifier = Modifier.padding(horizontal = Spacing.lg),
            )
        }
        val previewAid = series?.selected?.id ?: detail.id
        val previewSid = series?.let { detail.id }
        // 合集切话时预览**不撤整块**：页列表还在路上就先摆出占位格，等图回来再填
        val previewPlaceholders = if (series != null && previewPages.isEmpty() && previewLoading) {
            series.selected?.pages ?: 0
        } else {
            0
        }
        if (previewPages.isNotEmpty() || previewPlaceholders > 0) {
            PreviewGrid(
                pages = previewPages,
                placeholders = previewPlaceholders,
                totalPages = series?.selected?.pages ?: detail.pages,
                onOpenPage = { index -> onRead(previewAid, index, previewSid) },
                onOpenAll = { onRead(previewAid, null, previewSid) },
                modifier = Modifier.padding(horizontal = Spacing.lg),
            )
        } else if (previewFailed) {
            InlineRetryRow(
                text = "内容预览没加载出来",
                onRetry = onRetryPreview,
                modifier = Modifier.padding(horizontal = Spacing.lg),
            )
        }

        // 三块推荐，顺序固定：两块新推荐（看过这本的人也看了 / 相似标签推荐）
        // 在「热门推荐」之前 —— 官方客户端的调用顺序如此。
        // 和内容预览同一套待遇：拿不到就整块不出现（它是增值信息，不该留错误块），
        // 但**加载失败要给出重试** —— 静默消失会被读成「这本没有推荐」。
        recommends.forEach { section ->
            RecommendSection(
                section = section,
                imgDomains = imgDomains,
                onAlbumClick = onAlbumClick,
            )
        }
    }
}

/**
 * 详情页的一块推荐。三块共用同一套渲染：有内容画横向推荐行，失败给一行重试，
 * 两者都没有就整块不出现。
 */
private data class RecommendSectionData(
    val title: String,
    val icon: ImageVector,
    val albums: List<AlbumBrief>,
    val failed: Boolean,
    val onRetry: () -> Unit,
)

@Composable
private fun RecommendSection(
    section: RecommendSectionData,
    imgDomains: List<String>,
    onAlbumClick: (AlbumBrief) -> Unit,
) {
    if (section.albums.isNotEmpty()) {
        // 不传左右边距：RecommendRow 内部通栏滑动，左右页边距在 contentPadding 里处理
        RecommendRow(
            title = section.title,
            icon = section.icon,
            albums = section.albums,
            imgDomains = imgDomains,
            onAlbumClick = onAlbumClick,
        )
    } else if (section.failed) {
        InlineRetryRow(
            text = "${section.title}没加载出来",
            onRetry = section.onRetry,
            modifier = Modifier.padding(horizontal = Spacing.lg),
        )
    }
}

/**
 * 「某某没加载出来 · 重试」那一行。详情页的增值信息（内容预览与三块推荐）
 * 共用同一种失败形态，抄几份迟早只改一处。
 *
 * 用 `bodySmall` + `onSurfaceVariant`：这是一句解释，不是错误 ——
 * 出错的区块本身已经整块消失了，再给它上 `error` 红会和「详情加载失败」
 * 那个全屏 `ErrorBox` 抢注意力。
 */
@Composable
private fun InlineRetryRow(
    text: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        AppTextButton(onClick = onRetry) { Text("重试") }
    }
}

/**
 * 首屏要展示的元信息，按「标签 to 值」给。
 *
 * 缺项直接不出现 —— `category` 可能空串（回落成「未分类」）、`pages` 可能 0、
 * `author` 可能空串、`time` 也可能空串。硬凑成固定四行会显示一堆「——」。
 *
 * 顺带说明 `time`：接口文档没写明它是上传时间还是更新时间（样本值是当天日期），
 * 这里按站内的通用语义标成「上传」。若哪天确认是别的含义，改这一个字符串即可。
 */
private fun detailMeta(
    detail: AlbumDetail,
    onUploaderClick: (uid: Long, name: String) -> Unit,
): List<MetaItem> = buildList {
    add(MetaItem("类型", detail.category.ifBlank { "未分类" }))
    // 与 `maskedTitle` 里 `albumId <= 0` 的守卫同一套：id 拿不到就不显示，
    // 不摆一行「编号 0」。复制入口在顶栏的分享面板里，这一行只负责显示。
    if (detail.id > 0L) add(MetaItem("编号", detail.id.toString()))
    if (detail.is_series) {
        pagesLabel(detail.chapterCount, true)?.let { add(MetaItem("章节", it)) }
        seriesStatusLabel(detail.series_status)?.let { add(MetaItem("状态", it)) }
    } else if (detail.pages > 0) {
        add(MetaItem("页数", "${detail.pages}P"))
    }
    // `author` / `uid` 是**投稿者**（常是汉化组 / 搬运号），不是原作者。
    // `uid = 0` 表示服务端没给，点进去只会是一页空白 —— 那种情况不挂跳转。
    if (detail.author.isNotBlank()) {
        add(
            MetaItem(
                label = "上传者",
                value = detail.author,
                onClick = if (detail.uid > 0L) {
                    { onUploaderClick(detail.uid, detail.author) }
                } else {
                    null
                },
            ),
        )
    }
    if (detail.time.isNotBlank()) add(MetaItem("上传", detail.time))
}

/** 元信息的一行。只有「点了会去别处」的行才带 [onClick]。 */
private data class MetaItem(
    val label: String,
    val value: String,
    val onClick: (() -> Unit)? = null,
)

/**
 * 标题的长按手势。`null` 时不挂任何节点（条件性地加修饰符，不是条件性地生效）。
 *
 * 走 `combinedClickable` 是为了吃 `LocalIndication`：Material 档是水波纹、简洁档是
 * `PressIndication` 的缩放，两档各自的按压反馈都不用在这里分支。长按自带震动。
 * 单击不做事，标题本来就不是入口。
 */
@Composable
private fun Modifier.titleLongPress(onLongPress: (() -> Unit)?): Modifier =
    if (onLongPress == null) {
        this
    } else {
        this
            // 先裁再挂手势，水波纹才不会露出圆角外
            .clip(AppShapes.Chip)
            .combinedClickable(
                onClick = {},
                onLongClickLabel = "查看完整标题",
                onLongClick = onLongPress,
            )
    }

/**
 * 一行元信息：标签弱、值正常。
 *
 * 标签不设固定宽度 —— 五个标签都是两个汉字，字宽天然一致，
 * 写死 dp 宽度反而会在系统大字体下被撑破。
 *
 * 可点的行（上传者）整行挂手势，行尾补一枚 `ChevronRight` ——
 * 尖括号只画在「点了会去别处」的地方，这是全 App 的约定。
 */
@Composable
private fun MetaRow(label: String, value: String, onClick: (() -> Unit)? = null) {
    Row(
        modifier = if (onClick == null) {
            Modifier
        } else {
            // 先裁再挂手势，水波纹才不会露出圆角外
            Modifier
                .clip(AppShapes.Chip)
                .clickable(onClick = onClick)
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = Spacing.sm),
        )
        if (onClick != null) {
            RowChevron(modifier = Modifier.size(Sizes.IconInline))
        }
    }
}

/**
 * 一张小章节卡：3:4 封面 + 下面一行「第 N 话」。选中时封面描一圈强调色、文字转主色。
 * 封面走 `AlbumCover`（工作场合模式的门禁在里面）。
 */
@Composable
private fun ChapterCard(
    chapter: ChapterBrief,
    coverUrl: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    Column(
        modifier = Modifier
            .width(Sizes.ChapterCardWidth)
            .clip(AppShapes.Chip)
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        AlbumCover(
            coverUrl = coverUrl,
            albumId = chapter.id,
            iconSize = Sizes.IconRow,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(Sizes.CoverAspect)
                .clip(AppShapes.Cover)
                .then(
                    if (selected) {
                        Modifier.border(Sizes.Stroke * 2, accent, AppShapes.Cover)
                    } else {
                        Modifier
                    },
                ),
        )
        Text(
            text = chapterLabel(chapter.idx),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** 详情页合集那一块要的数据与回调。 */
private data class SeriesBlockData(
    val chapters: List<ChapterBrief>?,
    val failed: Boolean,
    val selected: ChapterBrief?,
    /** 选中那一话读到的页（0 基）；没读过为 `null` */
    val selectedPage: Int?,
    val onSelect: (ChapterBrief) -> Unit,
    val onRetry: () -> Unit,
    val onOpenAll: () -> Unit,
)

/**
 * 合集的章节区块：标题行 +「全部 N 话」，下面一排横滑的小章节卡（封面 +「第 N 话」）。
 *
 * 封面取接口给的章节封面；没给时选中那一话用预览的第一张，其余退回合集封面 ——
 * 为每一话单独拉一次页列表只为一张缩略图，代价太大。
 */
@Composable
private fun SeriesBlock(
    series: SeriesBlockData,
    imgDomains: List<String>,
    /** 合集自己的封面，章节没封面时兜底 */
    seriesCover: String,
    /** 选中那一话的第一张页图，章节没封面时优先用它 */
    firstPage: ReaderPage?,
    modifier: Modifier = Modifier,
) {
    val chapters = series.chapters
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        SectionTitle(
            icon = SeriesIcon,
            text = "章节",
            action = if (!chapters.isNullOrEmpty()) {
                {
                    PillButton(
                        text = "全部 ${chapters.size} 话",
                        onClick = series.onOpenAll,
                        icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        height = Sizes.ChipSmall,
                    )
                }
            } else {
                null
            },
        )
        when {
            chapters == null && series.failed -> InlineRetryRow("章节没加载出来", series.onRetry)
            chapters == null -> LoadingBox(Modifier.height(Sizes.TouchTarget))
            chapters.isEmpty() -> Text(
                text = "这个合集还没有章节",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            else -> {
                val listState = rememberLazyListState()
                val selectedIndex = chapters.indexOfFirst { it.id == series.selected?.id }
                // 只在选中那张**不在屏上**时才挪（首次进页、或从目录里选了远处的一话）。
                // 点屏上看得见的卡片不动这一排 —— 原来无条件 `scrollToItem` 会把点的那张顶到最左
                LaunchedEffect(selectedIndex) {
                    if (selectedIndex < 0) return@LaunchedEffect
                    val info = listState.layoutInfo
                    val item = info.visibleItemsInfo.firstOrNull { it.index == selectedIndex }
                    val fullyVisible = item != null &&
                        item.offset >= info.viewportStartOffset &&
                        item.offset + item.size <= info.viewportEndOffset
                    if (!fullyVisible) listState.scrollToItem(selectedIndex)
                }
                LazyRow(
                    state = listState,
                    modifier = Modifier.isolateHorizontalScroll(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    items(chapters, key = { it.id }) { chapter ->
                        val selected = chapter.id == series.selected?.id
                        ChapterCard(
                            chapter = chapter,
                            coverUrl = when {
                                chapter.cover.isNotBlank() -> coverUrl(chapter.cover, imgDomains)
                                // 本地页没有 URL（`url` 为空），这时退回合集封面
                                selected && !firstPage?.url.isNullOrBlank() -> firstPage!!.urlFor(highSpeed = true)
                                else -> coverUrl(seriesCover, imgDomains)
                            },
                            selected = selected,
                            onClick = { series.onSelect(chapter) },
                        )
                    }
                }
            }
        }
    }
}
