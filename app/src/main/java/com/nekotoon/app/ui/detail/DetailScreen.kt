package com.nekotoon.app.ui.detail

import androidx.compose.ui.unit.Dp
import com.nekotoon.app.ui.common.LocalTabletHeroHeight
import com.nekotoon.app.ui.theme.tabletLayout
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.layout.widthIn
import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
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
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Download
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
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
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.data.api.dto.AlbumDetail
import com.nekotoon.app.data.api.dto.ChapterBrief
import com.nekotoon.app.data.db.DownloadEntity
import com.nekotoon.app.data.db.DownloadStatus
import com.nekotoon.app.ui.common.chapterLabel
import com.nekotoon.app.ui.common.isolateHorizontalScroll
import com.nekotoon.app.ui.common.pagesLabel
import com.nekotoon.app.ui.common.seriesStatusLabel
import com.nekotoon.app.ui.series.ChapterSheet
import com.nekotoon.app.ui.series.ChapterSheetMode
import com.nekotoon.app.data.prefs.WorkMode
import com.nekotoon.app.data.repo.ReaderPage
import com.nekotoon.app.ui.common.AlbumCover
import com.nekotoon.app.ui.common.AlbumMetaRow
import com.nekotoon.app.ui.common.colorStyleSummary
import com.nekotoon.app.ui.common.AppTextButton
import com.nekotoon.app.ui.common.AppTopBar
import com.nekotoon.app.ui.common.DownloadToggle
import com.nekotoon.app.ui.common.DownloadVersionSheet
import com.nekotoon.app.ui.common.downloadSource
import com.nekotoon.app.ui.common.ErrorBox
import com.nekotoon.app.ui.common.FavoriteGroupPickerSheet
import com.nekotoon.app.ui.common.GroupPickerIntent
import com.nekotoon.app.ui.common.FavoriteToggle
import com.nekotoon.app.ui.common.IconButtonSurface
import com.nekotoon.app.ui.shelf.TagGroupPickerSheet
import com.nekotoon.app.ui.common.LoadingBox
import com.nekotoon.app.ui.common.LocalMorphFlight
import com.nekotoon.app.ui.common.LocalNotifier
import com.nekotoon.app.ui.common.LocalTopBarOverlap
import com.nekotoon.app.ui.common.FloatingTopBarScaffold
import com.nekotoon.app.ui.common.MorphContent
import com.nekotoon.app.ui.common.MorphFlight
import com.nekotoon.app.ui.common.coverMorphKey
import com.nekotoon.app.ui.common.LocalWorkMode
import com.nekotoon.app.ui.common.NoticeTone
import com.nekotoon.app.ui.common.PillButton
import com.nekotoon.app.ui.common.PrimaryButton
import com.nekotoon.app.ui.common.RowChevron
import com.nekotoon.app.ui.common.SectionActionLink
import com.nekotoon.app.ui.common.SectionTitle
import com.nekotoon.app.ui.common.WarningBanner
import com.nekotoon.app.ui.common.freeTextSuppressed
import com.nekotoon.app.ui.common.maskedTitle
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.LocalImmersiveView
import com.nekotoon.app.ui.theme.LocalWindowWidth
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.WindowWidth
import kotlinx.coroutines.flow.distinctUntilChanged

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
     * `startPage` 为 null 表示按保存的进度继续，`cachedOnly` 为 true 时仅串联本地已缓存章节。
     */
    onRead: (aid: Long, startPage: Int?, sid: Long?, cachedOnly: Boolean) -> Unit,
    /** 点标签 = 用这个词去搜。 */
    onTagClick: (String) -> Unit,
    /** 点「热门推荐」里的一本 = 进那本的详情页。 */
    onAlbumClick: (AlbumBrief) -> Unit,
    /** 点信息栏的上传者 = 查看这个投稿者的全部作品。 */
    onUploaderClick: (uid: Long, name: String) -> Unit,
    /** 标题弹窗里的「搜索」：把标题填进搜索框（不自动搜）。 */
    onSearchTitle: (String) -> Unit,
    modifier: Modifier = Modifier,
    onExpand: (() -> Unit)? = null,
    backEnabled: Boolean = true,
    paneTopInset: Dp? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var groupPickerOpen by remember { mutableStateOf(false) }
    var tagSelecting by remember { mutableStateOf(false) }
    var selectedTags by remember { mutableStateOf<Set<String>>(emptySet()) }
    var tagGroupSheetOpen by remember { mutableStateOf(false) }
    var shareOpen by remember { mutableStateOf(false) }
    var titleDialogOpen by remember { mutableStateOf(false) }
    var chapterSheet by remember { mutableStateOf<ChapterSheetMode?>(null) }
    var chooseVersion by remember(viewModel) { mutableStateOf(false) }
    var heroAtTop by remember { mutableStateOf(true) }
    val workMode = LocalWorkMode.current
    val immersive = LocalImmersiveView.current
    val statusTop = if (immersive) {
        paneTopInset ?: WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    } else {
        0.dp
    }

    // 提示条全 App 只有 `AppNavHost` 上那一处，这里只取发送入口。
    val notify = LocalNotifier.current
    val context = LocalContext.current
    val correctionUid = state.accountId?.takeUnless { state.offlineFallback || state.loading }
    val allowRename = workMode == WorkMode.OFF

    // 标签选择态是页面内的临时状态：返回键只退出选择，不离开详情页
    BackHandler(enabled = backEnabled && tagSelecting) {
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

    val topBarBlock: @Composable () -> Unit = {
        // 沉浸式有详情数据时，回首页与分享收进 Hero 动作图标行，顶栏只留返回键让位给头图
        val showImmersiveMinimalTopBar = immersive && !tabletLayout && state.detail != null
        AppTopBar(
            onBack = onBack,
            title = if (tabletLayout && !(immersive && heroAtTop)) "作品详情" else null,
            actions = if (showImmersiveMinimalTopBar) {
                null
            } else {
                {
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        if (onExpand != null) {
                            IconButtonSurface(
                                icon = Icons.Outlined.OpenInFull,
                                contentDescription = "展开详情",
                                onClick = onExpand,
                                size = Sizes.IconButtonSlot,
                                iconSize = Sizes.IconBar,
                            )
                        }
                        IconButtonSurface(
                            icon = Icons.Outlined.Home,
                            contentDescription = "回到首页",
                            onClick = onBackToHome,
                            size = Sizes.IconButtonSlot,
                            iconSize = Sizes.IconBar,
                        )
                        if (state.detail != null) {
                            IconButtonSurface(
                                icon = Icons.Outlined.Share,
                                contentDescription = "分享",
                                onClick = { shareOpen = true },
                                size = Sizes.IconButtonSlot,
                                iconSize = Sizes.IconBar,
                            )
                        }
                    }
                }
            },
        )
    }

    val bodyBlock: @Composable (Modifier) -> Unit = { bodyModifier ->
        when {
            state.error != null -> ErrorBox(state.error!!, onRetry = viewModel::load, modifier = bodyModifier)
            state.detail == null -> {
                val stub = LocalMorphFlight.current
                if (!immersive && stub != null) {
                    DetailCoverStub(modifier = bodyModifier, flight = stub)
                } else {
                    LoadingBox(modifier = bodyModifier)
                }
            }
            else -> DetailContent(
                modifier = bodyModifier,
                inPane = onExpand != null,
                detail = state.detail!!,
                imgDomains = imgDomains,
                resumePage = state.resumePage,
                favorite = state.favorite,
                download = state.download,
                onToggleFavorite = { viewModel.toggleFavorite(notify) },
                onOpenGroupPicker = { groupPickerOpen = true },
                onAddDownload = { chooseVersion = true },
                onRemoveDownload = viewModel::removeFromQueue,
                onOpenDownloadChapters = { chapterSheet = ChapterSheetMode.DOWNLOAD },
                onShare = { shareOpen = true },
                onBackToHome = onBackToHome,
                immersive = immersive,
                offlineFallback = state.offlineFallback,
                onRetryOffline = viewModel::load,
                onHeroAtTopChanged = { heroAtTop = it },
                series = if (state.isSeries) {
                    SeriesBlockData(
                        chapters = state.chapters,
                        downloads = state.seriesDownloads,
                        localOnly = state.chaptersLocalOnly,
                        totalChapters = state.detail?.chapterCount ?: 0,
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
                recommends = if (state.offlineFallback) {
                    emptyList()
                } else {
                    listOf(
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
                    )
                },
                onRead = { target, startPage, sid ->
                    onRead(target, startPage, sid, state.offlineFallback || state.chaptersLocalOnly)
                },
                onTagClick = onTagClick,
                onAddTags = correctionUid?.let { uid ->
                    state.detail?.takeIf { it.can_tag_edit }?.let { detail ->
                        { viewModel.corrections.open(uid, detail, CorrectionMode.ADD) }
                    }
                },
                onCorrect = correctionUid?.let { uid ->
                    state.detail?.takeIf { it.tags.isNotEmpty() || allowRename }?.let { detail ->
                        val mode = if (detail.tags.isEmpty()) CorrectionMode.RENAME else CorrectionMode.REPORT
                        { viewModel.corrections.open(uid, detail, mode) }
                    }
                },
                onManageTags = {
                    state.detail?.let { detail ->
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
                        viewModel.setFavoriteTags(emptySet(), emptyMap())
                        tagSelecting = false
                    } else {
                        tagGroupSheetOpen = true
                    }
                },
                onAlbumClick = onAlbumClick,
                onUploaderClick = onUploaderClick,
                onTitleLongPress = if (workMode == WorkMode.OFF) {
                    { titleDialogOpen = true }
                } else {
                    null
                },
            )
        }
    }

    val hideTopScrim = immersive && state.detail != null && heroAtTop
    val scrimAlpha by animateFloatAsState(
        targetValue = if (hideTopScrim) 0f else 1f,
        animationSpec = Motion.fade(Motion.Duration.Medium),
        label = "detailTopScrimAlpha",
    )

    FloatingTopBarScaffold(
        topBarHeight = Sizes.TouchTarget + Spacing.md,
        topInset = statusTop,
        immersive = immersive,
        scrimAlpha = scrimAlpha,
        topBar = topBarBlock,
        modifier = if (tabletLayout && immersive && paneTopInset == null) modifier.navigationBarsPadding() else modifier,
    ) {
        bodyBlock(Modifier.fillMaxSize())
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

    CorrectionSheet(viewModel.corrections, allowRename)

    if (chooseVersion) {
        state.detail?.let { detail ->
            DownloadVersionSheet(
                sources = listOf(detail.downloadSource()),
                onConfirm = {
                    chooseVersion = false
                    viewModel.addToQueue(it)
                },
                onDismiss = { chooseVersion = false },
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
            localOnly = state.chaptersLocalOnly,
            totalChapters = state.detail?.chapterCount ?: 0,
            onRefreshRemote = if (state.offlineFallback) viewModel::load else viewModel::retryChapters,
        )
    }

    if (groupPickerOpen) {
        FavoriteGroupPickerSheet(
            groups = state.groups,
            checked = state.memberGroupIds,
            // 还没收藏时提示语要说清「勾了才会收藏」—— 这里不能为了好看撒谎。
            // 勾上任意分组再保存，`setGroups` 会顺手把这本一起收藏。
            intent = GroupPickerIntent.Single(favorited = state.favorite),
            singleChoice = state.shelfMode == com.nekotoon.app.data.prefs.ShelfMode.OFFICIAL,
            defaultGroupId = state.defaultGroupId,
            lastPickedGroupId = state.lastPickedGroupId,
            onDismiss = { groupPickerOpen = false },
            onConfirm = { ids, newNames ->
                viewModel.setGroups(ids, newNames, notify)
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
    val cover = flight.content as? MorphContent.Cover ?: return
    val key = flight.key ?: return

    Column(
        modifier = modifier.padding(
            top = Spacing.sm + LocalTopBarOverlap.current,
            bottom = Spacing.sm,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
        ) {
            AlbumCover(
                coverUrl = cover.url,
                albumId = cover.albumId,
                modifier = Modifier
                    .width(Sizes.CardRow)
                    .aspectRatio(Sizes.CoverAspect)
                    .clip(AppShapes.Card)
                    .onGloballyPositioned { coords ->
                        flight.arrive(key, coords.boundsInWindow())
                    },
            )
            Box(Modifier.weight(1f))
        }
    }
}

@Composable
private fun DetailContent(
    inPane: Boolean,
    detail: AlbumDetail,
    imgDomains: List<String>,
    resumePage: Int?,
    favorite: Boolean,
    download: DownloadEntity?,
    onToggleFavorite: () -> Unit,
    onOpenGroupPicker: () -> Unit,
    onAddDownload: () -> Unit,
    onRemoveDownload: () -> Unit,
    onOpenDownloadChapters: () -> Unit,
    onShare: () -> Unit,
    onBackToHome: () -> Unit,
    immersive: Boolean,
    offlineFallback: Boolean,
    onRetryOffline: () -> Unit,
    onHeroAtTopChanged: (Boolean) -> Unit,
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
    onAddTags: (() -> Unit)?,
    onCorrect: (() -> Unit)?,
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

    // 宽屏下首屏改成两栏（封面卡 + 标签并排），沉浸式视图下保持居中 Hero 构图不拆栏。
    val wide = LocalWindowWidth.current != WindowWidth.COMPACT
    val pinned = tabletLayout
    val splitTagsToSide = !immersive && !inPane && LocalWindowWidth.current == WindowWidth.EXPANDED &&
        detail.tags.isNotEmpty()
    val scrollState = rememberScrollState()
    val topOverlap = LocalTopBarOverlap.current
    val density = LocalDensity.current
    val heroHeight = LocalTabletHeroHeight.current
        ?: if (wide) Sizes.ImmersiveDetailHeroHeightWide else Sizes.ImmersiveDetailHeroHeight
    val heroFadeThresholdPx = remember(density, heroHeight, topOverlap) {
        with(density) { (heroHeight - topOverlap - Spacing.xxl).coerceAtLeast(Spacing.xxl).toPx() }
    }
    LaunchedEffect(scrollState, immersive, heroFadeThresholdPx) {
        if (!immersive) {
            onHeroAtTopChanged(false)
            return@LaunchedEffect
        }
        snapshotFlow { scrollState.value < heroFadeThresholdPx }
            .distinctUntilChanged()
            .collect(onHeroAtTopChanged)
    }

    val selectedChapter = series?.selected
    val firstPreviewPage = previewPages.firstOrNull()
    val heroCoverModel = remember(detail.cover, selectedChapter, firstPreviewPage, imgDomains) {
        chapterCoverModel(
            chapter = selectedChapter,
            seriesCover = detail.cover,
            firstPage = firstPreviewPage,
            imgDomains = imgDomains,
        )
    }
    val readLabel = when {
        series != null -> seriesReadLabel(
            chapter = series.selected,
            firstChapterId = series.chapters?.firstOrNull()?.id,
            page = series.selectedPage,
        )
        resumePage != null -> "继续阅读 · ${resumePage + 1}/${detail.pages}"
        else -> "开始阅读 · ${detail.pages}P"
    }
    val readEnabled = series == null || selectedChapter != null
    val onReadClick: () -> Unit = {
        if (series == null) {
            onRead(detail.id, null, null)
        } else {
            selectedChapter?.let { onRead(it.id, null, detail.id) }
        }
    }

    val actions: @Composable () -> Unit = {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PrimaryButton(
                onClick = onReadClick,
                enabled = readEnabled,
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.MenuBook,
                    contentDescription = null,
                    modifier = Modifier.size(Sizes.IconRow),
                )
                Text(
                    text = readLabel,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = Spacing.sm),
                )
            }

            FavoriteToggle(
                favorite = favorite,
                onToggle = onToggleFavorite,
                onLongClick = onOpenGroupPicker,
                container = true,
                containerSize = Sizes.ToolbarHeight,
                containerIconSize = Sizes.IconBar,
            )

            if (detail.is_series) {
                if (!offlineFallback) {
                    IconButtonSurface(
                        icon = Icons.Outlined.Download,
                        contentDescription = "下载章节",
                        onClick = onOpenDownloadChapters,
                        size = Sizes.ToolbarHeight,
                        iconSize = Sizes.IconBar,
                    )
                }
            } else {
                DownloadToggle(
                    download = download,
                    onAdd = onAddDownload,
                    onRemove = onRemoveDownload,
                    container = true,
                    containerSize = Sizes.ToolbarHeight,
                    containerIconSize = Sizes.IconBar,
                )
            }
        }
    }

    DetailBody(modifier, pinned, immersive, actions) { bodyModifier ->
        Column(
            // modifier 由调用方给 `weight(1f)`（限到顶栏以下的剩余空间，见调用处注释），
            // 这里再 fillMaxSize 把它撑满。
            //
            // ⚠️ **左右边距不在这层**，由各块自己加（`padding(horizontal = Spacing.lg)`）。
            // 唯一的原因是最底下那条「热门推荐」横向行必须**通栏**才能横滑到屏幕边缘 ——
            // 容器带边距的话它的视口就是收窄的，两侧各留一块永远划不到的空白。
            modifier = bodyModifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .then(if (immersive && !pinned) Modifier.navigationBarsPadding() else Modifier)
                .padding(
                    top = if (immersive) 0.dp else Spacing.sm + LocalTopBarOverlap.current,
                    bottom = if (immersive) Spacing.lg else Spacing.sm,
                ),
            // **两级间距**：块与块 24dp。块内是 8dp，分散在各块自己的 `spacedBy(Spacing.sm)` 里。
            //
            // 设置页是「组间 28 / 组内 2」、列表是「行间 8」—— 详情页这条是同一套思路的第三档，
            // 因为它的「块」既不是设置分组也不是列表行。原来全页只有一档 16dp，
            // 读起来是一道平推的流水，数不出有几块。
            verticalArrangement = Arrangement.spacedBy(Spacing.xl),
        ) {
            if (immersive) {
                ImmersiveDetailHero(
                    detail = detail,
                    heroHeight = heroHeight,
                    coverModel = heroCoverModel,
                    readLabel = readLabel,
                    readEnabled = readEnabled,
                    onReadClick = onReadClick,
                    favorite = favorite,
                    download = download,
                    onToggleFavorite = onToggleFavorite,
                    onOpenGroupPicker = onOpenGroupPicker,
                    onAddDownload = onAddDownload,
                    onRemoveDownload = onRemoveDownload,
                    onOpenDownloadChapters = onOpenDownloadChapters,
                    onShare = onShare,
                    onBackToHome = onBackToHome,
                    onUploaderClick = onUploaderClick,
                    onTitleLongPress = onTitleLongPress,
                    showSeriesDownload = !offlineFallback,
                )
                if (offlineFallback) {
                    WarningBanner(
                        text = "当前离线，仅显示本机已下载内容",
                        tone = NoticeTone.Caution,
                        icon = Icons.Outlined.CloudOff,
                        action = {
                            PillButton(
                                text = "重试",
                                onClick = onRetryOffline,
                                height = Sizes.ChipSmall,
                            )
                        },
                    )
                }
            } else {
                if (offlineFallback) {
                    WarningBanner(
                        text = "当前离线，仅显示本机已下载内容",
                        tone = NoticeTone.Caution,
                        icon = Icons.Outlined.CloudOff,
                        action = {
                            PillButton(
                                text = "重试",
                                onClick = onRetryOffline,
                                height = Sizes.ChipSmall,
                            )
                        },
                    )
                }
                // 首屏：封面 + 标题 + 元信息，宽屏下右栏并排标签。
                var leftHeight by remember { mutableStateOf(Sizes.CardRow / Sizes.CoverAspect) }

                Row(
                    modifier = Modifier.padding(horizontal = Spacing.lg),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .onSizeChanged { leftHeight = with(density) { it.height.toDp() } },
                        verticalArrangement = Arrangement.spacedBy(Spacing.lg),
                    ) {
                        // 封面右侧展示标题、上传者和作品信息。
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
                        ) {
                            AlbumCover(
                                coverUrl = null,
                                coverModel = heroCoverModel,
                                albumId = detail.id,
                                modifier = Modifier
                                    .width(Sizes.CardRow)
                                    .aspectRatio(Sizes.CoverAspect)
                                    .clip(AppShapes.Card)
                                    .onGloballyPositioned { coords ->
                                        flight?.arrive(coverMorphKey(detail.id), coords.boundsInWindow())
                                    },
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                            ) {
                                Text(
                                    text = maskedTitle(detail.title, detail.id, LocalWorkMode.current),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.titleLongPress(onTitleLongPress),
                                )

                                if (detail.author.isNotBlank()) {
                                    UploaderLinkRow(
                                        name = detail.author,
                                        onClick = if (detail.uid > 0L) {
                                            { onUploaderClick(detail.uid, detail.author) }
                                        } else {
                                            null
                                        },
                                    )
                                }

                                DetailMetaBadges(detail)

                                val secondaryMeta = remember(detail) { detailSecondaryMeta(detail) }
                                if (secondaryMeta.isNotEmpty()) {
                                    Text(
                                        text = secondaryMeta,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }

                        if (!pinned) actions()
                    }

                    // 宽屏：标签挪到这一行的右边，高度封顶在左列上（=「开始阅读」的下缘）
                    if (splitTagsToSide) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(leftHeight)
                                .verticalScroll(rememberScrollState()),
                        ) {
                            TagBlock(
                                tags = detail.tags,
                                onTagClick = onTagClick,
                                onManageTags = onManageTags,
                                onAddTags = onAddTags,
                                onCorrect = onCorrect,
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
            }

            // 简介：沉浸式模式下已直接紧贴四枚图标下方，此处仅标准模式渲染；仅在 WorkMode.OFF 下显示。
            if (!immersive && detail.desc.isNotBlank() && !freeTextSuppressed(LocalWorkMode.current)) {
                DescriptionBlock(
                    desc = detail.desc,
                    modifier = Modifier.padding(horizontal = Spacing.lg),
                )
            }

            // 宽屏标准模式下标签已挪到首屏右栏，此处不重复绘制
            if (!splitTagsToSide) {
                TagBlock(
                    tags = detail.tags,
                    onTagClick = onTagClick,
                    onManageTags = onManageTags,
                    onAddTags = onAddTags,
                    onCorrect = onCorrect,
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
}

@Composable
private fun DetailBody(
    modifier: Modifier,
    pinned: Boolean,
    immersive: Boolean,
    actions: @Composable () -> Unit,
    content: @Composable (Modifier) -> Unit,
) {
    if (!pinned) {
        content(modifier)
        return
    }
    Column(modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        val width = if (immersive) Modifier.fillMaxWidth() else Modifier.widthIn(max = Sizes.DetailMaxWidth)
        content(Modifier.weight(1f).then(width))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Box(Modifier.widthIn(max = Sizes.ContentMaxWidth).padding(horizontal = Spacing.lg, vertical = Spacing.sm)) {
            actions()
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

/** 简介折叠态最多展示行数。 */
private const val DESC_COLLAPSED_LINES = 3

/**
 * 详情页简介区块：默认最多展示 [DESC_COLLAPSED_LINES] 行，文本溢出时在标题右侧提供展开/收起。
 * `SelectionContainer` 仅包裹正文，门禁由调用方 `freeTextSuppressed` 保证。
 */
@Composable
private fun DescriptionBlock(
    desc: String,
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable(desc) { mutableStateOf(false) }
    var overflowed by remember(desc) { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(Motion.settleSize),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        SectionTitle(
            text = "简介",
            modifier = Modifier.fillMaxWidth(),
            action = if (overflowed || expanded) {
                {
                    SectionActionLink(
                        text = if (expanded) "收起" else "展开",
                        icon = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        onClick = { expanded = !expanded },
                    )
                }
            } else {
                null
            },
        )
        SelectionContainer {
            Text(
                text = desc,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = if (expanded) Int.MAX_VALUE else DESC_COLLAPSED_LINES,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { result ->
                    if (!expanded) {
                        overflowed = result.hasVisualOverflow
                    }
                },
            )
        }
    }
}

/** 首屏核心元信息（类别、页数/话数、合集连载状态），以轻胶囊突出展示。 */
private fun detailPrimaryBadges(detail: AlbumDetail): List<String> = buildList {
    add(detail.category.ifBlank { "未分类" })
    if (detail.is_series) {
        pagesLabel(detail.chapterCount, true)?.let { add(it) }
        seriesStatusLabel(detail.series_status)?.let { add(it) }
    } else if (detail.pages > 0) {
        add("${detail.pages}P")
    }
}

/** 首屏次要元信息（上传日期 · 编号），单行弱色展示。 */
private fun detailSecondaryMeta(detail: AlbumDetail): String = buildList {
    if (detail.time.isNotBlank()) add(detail.time)
    if (detail.id > 0L) add("#${detail.id}")
}.joinToString(" · ")

@Composable
private fun DetailMetaBadges(detail: AlbumDetail) {
    val badges = remember(detail) { detailPrimaryBadges(detail) }
    AlbumMetaRow(
        hasMtr = detail.has_mtr,
        hasMcolor = detail.has_mcolor || detail.mcolor_styles.isNotEmpty(),
        mcolorStyle = colorStyleSummary(detail.mcolor_styles, detail.mcolor_style),
    ) {
        badges.forEach { text ->
            Surface(
                shape = AppShapes.Chip,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(
                        horizontal = Spacing.sm,
                        vertical = Spacing.xs,
                    ),
                )
            }
        }
    }
}

@Composable
private fun UploaderLinkRow(name: String, onClick: (() -> Unit)?) {
    Row(
        modifier = if (onClick == null) {
            Modifier
        } else {
            Modifier
                .clip(AppShapes.Button)
                .clickable(onClick = onClick)
                .padding(vertical = Spacing.hairline)
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = if (onClick != null) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (onClick != null) {
            RowChevron(modifier = Modifier.size(Sizes.IconInline))
        }
    }
}

@Composable
private fun Modifier.titleLongPress(onLongPress: (() -> Unit)?): Modifier =
    if (onLongPress == null) {
        this
    } else {
        this
            .clip(AppShapes.Chip)
            .combinedClickable(
                onClick = {},
                onLongClickLabel = "查看完整标题",
                onLongClick = onLongPress,
            )
    }

@Composable
private fun ChapterCard(
    chapter: ChapterBrief,
    coverModel: Any?,
    selected: Boolean,
    downloadStatus: DownloadStatus?,
    onClick: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    Column(
        modifier = Modifier
            .width(Sizes.ChapterCardWidth)
            .clip(AppShapes.Card)
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        AlbumCover(
            coverUrl = null,
            coverModel = coverModel,
            albumId = chapter.id,
            iconSize = Sizes.IconRow,
            badgeSize = Sizes.BadgeList,
            cached = downloadStatus == DownloadStatus.DONE,
            queued = downloadStatus != null && downloadStatus != DownloadStatus.DONE,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(Sizes.CoverAspect)
                .clip(AppShapes.Cover)
                .then(
                    if (selected) {
                        Modifier.border(Sizes.Stroke * 1.5f, accent, AppShapes.Cover)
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

private data class SeriesBlockData(
    val chapters: List<ChapterBrief>?,
    val downloads: List<DownloadEntity>,
    val localOnly: Boolean,
    val totalChapters: Int,
    val failed: Boolean,
    val selected: ChapterBrief?,
    val selectedPage: Int?,
    val onSelect: (ChapterBrief) -> Unit,
    val onRetry: () -> Unit,
    val onOpenAll: () -> Unit,
)

@Composable
private fun SeriesBlock(
    series: SeriesBlockData,
    imgDomains: List<String>,
    seriesCover: String,
    firstPage: ReaderPage?,
    modifier: Modifier = Modifier,
) {
    val chapters = series.chapters
    val statusOf = remember(series.downloads) {
        series.downloads.associateBy({ it.aid }, { it.status })
    }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        SectionTitle(
            text = "章节",
            action = if (!chapters.isNullOrEmpty()) {
                {
                    SectionActionLink(
                        text = when {
                            series.localOnly && series.totalChapters > 0 ->
                                "已下载 ${chapters.size}/${series.totalChapters} 话"
                            series.localOnly -> "已下载 ${chapters.size} 话"
                            else -> "全部 ${chapters.size} 话"
                        },
                        icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        onClick = series.onOpenAll,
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
                            coverModel = chapterCoverModel(
                                chapter = chapter,
                                seriesCover = seriesCover,
                                firstPage = firstPage.takeIf { selected },
                                imgDomains = imgDomains,
                            ),
                            selected = selected,
                            downloadStatus = statusOf[chapter.id],
                            onClick = { series.onSelect(chapter) },
                        )
                    }
                }
            }
        }
    }
}
