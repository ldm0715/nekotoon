package com.nekotoon.app.ui.reader

import android.app.Activity
import android.Manifest
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.view.ViewTreeObserver
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nekotoon.app.data.db.DownloadStatus
import com.nekotoon.app.data.db.DownloadVersion
import com.nekotoon.app.ui.common.DownloadSource
import com.nekotoon.app.ui.common.DownloadVersionSheet
import com.nekotoon.app.data.prefs.AutoSpeed
import com.nekotoon.app.data.prefs.ImageAdjust
import com.nekotoon.app.data.prefs.ReaderDirection
import com.nekotoon.app.data.prefs.ReaderMode
import com.nekotoon.app.data.prefs.WorkMode
import com.nekotoon.app.data.repo.AccountState
import com.nekotoon.app.data.repo.RepairTarget
import com.nekotoon.app.data.repo.PageExport
import com.nekotoon.app.data.repo.ReaderPage
import com.nekotoon.app.data.repo.needsLegacyWritePermission
import com.nekotoon.app.ui.common.ErrorBox
import com.nekotoon.app.ui.common.FavoriteGroupPickerSheet
import com.nekotoon.app.ui.common.GroupPickerIntent
import com.nekotoon.app.ui.common.LoadingBox
import com.nekotoon.app.ui.common.LocalNotifier
import com.nekotoon.app.ui.common.LocalWorkMode
import com.nekotoon.app.ui.common.AccountLoginDialog
import com.nekotoon.app.ui.settings.SettingsViewModel
import com.nekotoon.app.ui.common.LocalPlayingPages
import com.nekotoon.app.ui.common.LocalReaderImmersive
import com.nekotoon.app.ui.common.PressPoint
import com.nekotoon.app.ui.common.ReaderImmersive
import com.nekotoon.app.ui.common.trackPressPoint
import com.nekotoon.app.ui.common.SeriesIcon
import com.nekotoon.app.ui.common.TonalButton
import com.nekotoon.app.ui.common.UiError
import com.nekotoon.app.ui.series.ChapterSheet
import com.nekotoon.app.ui.series.ChapterSheetMode
import com.nekotoon.app.ui.theme.LocalWindowWidth
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.glassActive
import com.nekotoon.app.ui.theme.tabletLayout
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.max

/**
 * 左右翻页模式下，左右各提前组合几页。1 足够 —— 再多就是白占内存。
 *
 * 注意这与 [rememberPrefetcher] 的**请求级**预热是两回事：这里只是让 pager 提前组合
 * 相邻页，那页的 `AsyncImage` 会自己发请求；预热是主动 enqueue，两者互补，别互相替代。
 */
private const val BEYOND_VIEWPORT_PAGES = 1

/**
 * 阅读器。
 *
 * 三种模式（上下滚动 / 单页 / 双页）**共享同一个页索引**，切换时位置保持。
 *
 * ## 懒加载与预热
 *
 * `LazyColumn` / `HorizontalPager` 只组合可见项，**组合即发起请求**，且 Coil 拿到的
 * 尺寸与真正显示时完全一致（走的是同一条请求路径），缓存必定命中。
 * 之前手写的那版给 Coil 的请求**没指定尺寸**，Coil 会按**原图尺寸**解码
 * （实测样本 `1813×2560` ≈ 18MB/张 ARGB_8888），预加载 4 张就 ~74MB；
 * 而且尺寸与显示时不一致，缓存也用不上。**那才是「一次加载过多」的根源。**
 *
 * 2026-09-19 补了**有界预热**：快速翻页时页图请求实际是串行的（一张 120~300ms），
 * 供给追不上翻页速度，每一页落地都是「刚加载出来」。现在三种模式共用
 * [rememberPrefetcher]，按显示尺寸预热**前后各 2 页**，滚到位时直接命中内存缓存。
 *
 * ## 跳页一律瞬移 ★
 *
 * 三种模式的 seek 都走 `scrollToItem` / `scrollToPage`（**瞬移**），没有一个是
 * `animateScrollToPage`。这不是为了快，是为了**别把中间的页全加载一遍**：
 * pager 做滚动动画时会真的扫过路径上每一页，每页都进视口、被组合、发一次请求 ——
 * 从第 5 页拖到第 200 页就是 195 个请求。进度条能拖动之后这条是硬约束。
 * （左右点击翻一页的 `step` 保留动画：只差一页，扫不动多少。）
 *
 * 495 页的长列表仍然靠三件事保证不 OOM：
 * - 只组合可见项，`key` + `contentType` 保证复用
 * - 每页按 `w`/`h` 预分配占位，Coil 拿到精确目标尺寸后做下采样
 * - 预热是**定长有界**的（前后各 2 页 × 按显示尺寸 ≈ 25MB），不是当年那种按原图解码的
 *   「预加载 4 张 ~74MB」；再往上有 [com.nekotoon.app.di.AppContainer] 的内存缓存上限兜底
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReaderScreen(
    viewModel: ReaderViewModel,
    settingsViewModel: SettingsViewModel,
    /** 章节目录的缩略图要换域名 */
    imgDomains: List<String>,
    onBack: () -> Unit,
    /** 切到同一合集的另一话。`page` 为 null 按进度继续，[LAST_PAGE] 落在最后一页。 */
    onOpenChapter: (aid: Long, page: Int?, cachedOnly: Boolean) -> Unit = { _, _, _ -> },
    /** 从阅读器 AI 弹层直达 AI 中心。 */
    onOpenAiCenter: (mod: String) -> Unit = {},
    /** 点击作品标题快速查看作品详情。 */
    onOpenDetail: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val aiState by viewModel.aiState.collectAsStateWithLifecycle()
    val pageIndex by viewModel.pageIndex.collectAsStateWithLifecycle()
    val seek by viewModel.seek.collectAsStateWithLifecycle()
    val turn by viewModel.turn.collectAsStateWithLifecycle()
    var groupPickerOpen by remember { mutableStateOf(false) }
    var tocOpen by remember { mutableStateOf(false) }
    var aiSheetOpen by remember { mutableStateOf(false) }
    var chooseVersion by remember(viewModel) { mutableStateOf(false) }
    val aiSheetVisible = aiSheetOpen && aiState.visible
    var aiSheetTab by rememberSaveable { mutableStateOf(AiSheetTab.TRANSLATE) }

    val repair by viewModel.repairs.state.collectAsStateWithLifecycle()
    val workMode = LocalWorkMode.current
    var loginForPage by remember(viewModel) { mutableStateOf<RepairTarget?>(null) }
    val notify = LocalNotifier.current
    LaunchedEffect(loginForPage, aiState.loggedIn, workMode, aiState.mcolor.state) {
        val target = loginForPage ?: return@LaunchedEffect
        if (workMode != WorkMode.OFF) {
            loginForPage = null
            return@LaunchedEffect
        }
        if (!aiState.loggedIn || aiState.mcolor.state == "loading") return@LaunchedEffect
        loginForPage = null
        if (!viewModel.openRepair(target)) notify("上色状态已变化，请重新长按所需页图")
    }
    LifecycleResumeEffect(viewModel) {
        viewModel.repairs.setActive(true)
        onPauseOrDispose { viewModel.repairs.setActive(false) }
    }

    // AI 完成 / 提交反馈提示
    LaunchedEffect(viewModel) {
        viewModel.aiNotice.collect { msg -> notify(msg) }
    }

    // 导出结果 → 提示条。真正干活的协程在 ViewModel 的 `appScope` 上（用户可能点完保存
    // 立刻返回上一页），页面这里只负责把结果念出来。
    LaunchedEffect(viewModel) {
        viewModel.export.collect { result ->
            notify(
                when (result) {
                    PageExport.Saved -> "已保存到相册"
                    PageExport.BlockedByWorkMode -> "工作场合模式下不可保存"
                    is PageExport.Failed -> result.message
                }
            )
        }
    }

    // ⚠️ 写公共目录只有 **API 26–28** 需要 `WRITE_EXTERNAL_STORAGE`（29+ 走 MediaStore 不要权限）。
    // 只在「确实没授权」时才申请 —— 授权之后 `checkSelfPermission` 一直是通过的，
    // 所以这个对话框正常情况下**一辈子只出现一次**；拒绝过的话下次还会再问一次，
    // 这正是 Android 的通行行为（用户误点还能补救），不额外记状态。
    val context = LocalContext.current
    var pendingSave by remember { mutableStateOf<Int?>(null) }
    val savePermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val index = pendingSave
        pendingSave = null
        if (granted && index != null) {
            viewModel.savePageToGallery(index)
        } else if (!granted) {
            notify("没有存储权限，无法保存")
        }
    }

    val savePage: (Int) -> Unit = { index ->
        if (needsLegacyWritePermission(context)) {
            pendingSave = index
            savePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            viewModel.savePageToGallery(index)
        }
    }

    // 切后台 / 被系统杀掉之前再落一次盘。防抖窗口是 500ms，光靠 onCleared 不够稳。
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) viewModel.flushProgress()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 阅读器**沉浸**：两条系统栏整段藏起来，边缘划一下才临时露出来。
    //
    // 只把图标设成浅色不够 —— 偏白的栏压在纯黑画面顶上，读起来始终隔着一层系统 UI。
    // 记原值 / 藏 / 还原那套在 [ReaderImmersive]（合集切话时两个实例会重叠，得它来计数）。
    val view = LocalView.current
    val window = remember(view) { view.context.findActivity()?.window }
    val controller = remember(window, view) { window?.let { WindowInsetsControllerCompat(it, view) } }
    DisposableEffect(view, controller) {
        if (controller != null) ReaderImmersive.enter(controller)

        // 重新拿到焦点时再藏一次：从别的 App 回来，以及关掉阅读器里的弹层之后 ——
        // `ModalBottomSheet` / `AlertDialog` 是独立 window，它们在前台时系统栏会露出来。
        val focusListener = ViewTreeObserver.OnWindowFocusChangeListener { focused ->
            if (focused && controller != null &&
                lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            ) {
                ReaderImmersive.hide(controller)
            }
        }
        view.viewTreeObserver.addOnWindowFocusChangeListener(focusListener)

        onDispose {
            view.viewTreeObserver.removeOnWindowFocusChangeListener(focusListener)
            if (controller != null) ReaderImmersive.exit(controller)
        }
    }

    // ⚠️ 返回时**先**还原系统栏，但**不能**用 `BackHandler` 截返回 ——
    // 那会把系统的返回手势动画一起吃掉（右滑退出的转场就没了）。
    // 改听阅读器这个 `NavBackStackEntry` 的 `ON_PAUSE`：它一离开前台就还原，
    // 早于 `onDispose`（`onDispose` 要等退出转场跑完）。
    // 合集切话时新旧阅读器重叠，`depth > 1`，`showForExit` 会跳过。
    DisposableEffect(lifecycleOwner, controller) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                controller?.let { ReaderImmersive.showForExit(it) }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 系统深浅色一切换，`MainActivity` 会重跑 `enableEdgeToEdge`、把图标明暗改回跟随主题，
    // 而阅读器的黑底不跟着变 —— 临时唤出的那条栏就成了深色图标。这里跟着 uiMode 再钉一次。
    // 挂在 `ReaderScreen`（阅读器根）上读 `LocalConfiguration` 是安全的，不是 lazy item 里的节点。
    val uiMode = LocalConfiguration.current.uiMode
    LaunchedEffect(uiMode) { window?.let { ReaderImmersive.reassert(it, view) } }

    // 阅读器自己的窗口背光：进门套上本次会话记的值，离开还给系统。
    //
    // ⚠️ 用 `LaunchedEffect` 而不是在组合里直接写：`state.brightness` 是异步从
    // 会话记忆里读回来的，第一帧还是默认的 `null`（= 跟随系统），直接写会把窗口先按 `-1f` 设一遍。
    //
    // ⚠️ 还原走 [ReaderBrightnessScope] 的计数：合集切话时新旧两个阅读器重叠，
    // 旧实例晚于新实例销毁，无条件还原会把新一话的亮度抹掉。
    LaunchedEffect(window, state.brightness) {
        window?.applyScreenBrightness(state.brightness)
    }
    DisposableEffect(window) {
        ReaderBrightnessScope.enter()
        onDispose { ReaderBrightnessScope.exit(window) }
    }

    // ⚠️ **黑底必须在门禁之外，这是「闪一下上一屏」的根治点。**
    //
    // 路由那边是 `ReaderEnter = EnterTransition.None`，它成立的**前提是这个路由
    // 第一帧就不透明** —— 否则 NavHost 下面那层（tab 层的 pager，恒常驻、不参与
    // 任何转场）会原样露出来，看起来就是「点进阅读器却回到了上一个 tab + 一个转圈」。
    //
    // 黑底原来住在 `ReaderContent` 里，而 `ReaderContent` 在 `ready` 之后才组合 ——
    // 于是从点击到页列表拉回来这一两秒里，整层是个**透明的洞**。
    // 两处 KDoc（`AppNav` 的 `ReaderEnter`、下面 `ReaderContent` 的进场动画）当时
    // 都把"第一帧就已经是纯黑"写成了既成事实，其实并没有。
    //
    // 现在黑底无条件铺在最外面：第一帧就到位，`LoadingBox` 的转圈和错误态都坐在它
    // 上面，内容出来之后再在它上面做缩放 + 淡入。
    //
    // `LocalReaderImmersive` 给这一层里的弹层用：它们是独立 window，得自己再藏一次
    // 状态栏（见 `ImmersiveDialogWindow`）。套在这一层而不是只套在 `ReaderContent` 上，
    // 是因为 `ChapterSheet` / `FavoriteGroupPickerSheet` 挂在**这个函数**里。
    CompositionLocalProvider(LocalReaderImmersive provides true) {
        Box(modifier.fillMaxSize().background(Color.Black)) {
            val openToc = {
                viewModel.loadChapters()
                tocOpen = true
            }
            val hasCachedChapters = remember(state.seriesDownloads) {
                state.seriesDownloads.any { it.status == DownloadStatus.DONE }
            }
            when {
                // ⚠️ 门禁是 ready 而不是「pages 非空」：页列表与进度**双双**就绪才允许组合
                // ReaderContent，否则 initialIndex 会先落在 0 上，恢复位置失效。
                !state.ready && state.error == null -> LoadingBox()
                state.error != null -> ReaderErrorOverlay(
                    error = state.error!!,
                    onRetry = { viewModel.load() },
                    onBack = onBack,
                    onOpenCachedChapters = if (state.isSeries && hasCachedChapters) openToc else null,
                )
                state.pages.isEmpty() -> ReaderErrorOverlay(
                    error = UiError("没有取到任何页"),
                    onRetry = { viewModel.load() },
                    onBack = onBack,
                    onOpenCachedChapters = if (state.isSeries && hasCachedChapters) openToc else null,
                )
                else -> ReaderContent(
                    state = state,
                    aiSheetVisible = aiSheetVisible,
                    repairVisible = repair != null || loginForPage != null,
                    onRepairPage = { index ->
                        state.pages.getOrNull(index)?.let { page ->
                            val target = RepairTarget(viewModel.albumId, aiState.mcolor.style, page.displayNumber)
                            if (!aiState.loggedIn) loginForPage = target
                            else if (!viewModel.openRepair(target)) notify("上色状态已变化，请重新长按所需页图")
                        }
                    },
                    aiState = aiState,
                    pageIndex = pageIndex,
                    seek = seek,
                    turn = turn,
                    onPageChanged = viewModel::onPageChanged,
                    onSeek = viewModel::seekTo,
                    onModeChange = viewModel::setMode,
                    onHighSpeedChange = viewModel::setHighSpeed,
                    onDirectionChange = viewModel::setDirection,
                    onToggleZoom = viewModel::setZoomEnabled,
                    onPreviewAdjust = viewModel::previewImageAdjust,
                    onCommitAdjust = viewModel::commitImageAdjust,
                    onBrightnessChange = viewModel::setBrightness,
                    onToggleAutoScroll = { viewModel.setAutoScroll(!state.autoScroll) },
                    onAutoScrollStop = { viewModel.setAutoScroll(false) },
                    onAutoSpeedChange = viewModel::setAutoSpeed,
                    onSavePage = savePage,
                    onToggleFavorite = { viewModel.toggleFavorite(notify) },
                    onLongClickFavorite = { groupPickerOpen = true },
                    onAddDownload = { chooseVersion = true },
                    onRemoveDownload = viewModel::removeFromQueue,
                    // 重载是为了换一份新鲜签名，位置要保住
                    onReload = { viewModel.load(keepCurrentIndex = true) },
                    onBack = onBack,
                    onOpenChapter = { target, page -> onOpenChapter(target, page, state.cachedOnly) },
                    onOpenToc = openToc,
                    onOpenAi = {
                        if (!aiState.hasMtr && aiState.hasMcolor) aiSheetTab = AiSheetTab.COLOR
                        else if (aiState.hasMtr && !aiState.hasMcolor) aiSheetTab = AiSheetTab.TRANSLATE
                        aiSheetOpen = true
                    },
                    onOpenDetail = {
                        viewModel.flushProgress()
                        onOpenDetail()
                    },
                    albumIdFallback = viewModel.albumId,
                )
            }
        }

        if (workMode == WorkMode.OFF) {
            if (loginForPage != null && !aiState.loggedIn) {
                AccountLoginDialog(settingsViewModel, onDismiss = {
                    if (settingsViewModel.account.value !is AccountState.LoggedIn) loginForPage = null
                })
            }
            repair?.let { RepairPanel(it, viewModel.repairs) }
        } else if (repair != null) {
            LaunchedEffect(repair?.writing) { viewModel.repairs.close() }
        }

        if (chooseVersion) {
            val color = aiState.mcolor
            val source = state.downloadSource ?: DownloadSource(viewModel.albumId, state.pages.size, false, emptyList())
            val available = source.withCompleted(
                translated = aiState.mtr.isReady || aiState.mtr.state == "done",
                styles = color.completedStyles,
            )
            DownloadVersionSheet(
                sources = listOf(available),
                initial = DownloadVersion(aiState.mtrActive, color.style.takeIf { aiState.colorActive }),
                refresh = state.downloadSource == null,
                onConfirm = {
                    chooseVersion = false
                    viewModel.addToQueue(it)
                },
                onDismiss = { chooseVersion = false },
            )
        }

        if (aiSheetVisible) {
            ReaderAiSheet(
                aiState = aiState,
                activeTab = aiSheetTab,
                onTabChange = { aiSheetTab = it },
                onMtrOnChange = viewModel::setMtrOn,
                onMtrLangChange = viewModel::setMtrLang,
                onMtrFontChange = viewModel::setMtrFont,
                onMtrBgChange = viewModel::setMtrBg,
                onMtrScaleDown = viewModel::stepMtrScaleDown,
                onMtrScaleReset = viewModel::resetMtrScale,
                onMtrScaleUp = viewModel::stepMtrScaleUp,
                onRetryFont = viewModel::retryMtrFont,
                onRequestMtr = viewModel::requestMtr,
                onMcolorOnChange = viewModel::setMcolorOn,
                onMcolorStyleChange = viewModel::setMcolorStyle,
                onRequestMcolor = viewModel::requestMcolor,
                onRetryMcolor = viewModel::retryMcolor,
                onOfflineColor = viewModel::changeOfflineColor,
                onCancelOfflineColor = viewModel::cancelOfflineColor,
                onOpenAiCenter = onOpenAiCenter,
                onDismiss = { aiSheetOpen = false },
            )
        }

        if (tocOpen) {
            val doneIds = remember(state.seriesDownloads) {
                state.seriesDownloads
                    .filter { it.status == DownloadStatus.DONE }
                    .mapTo(HashSet()) { it.aid }
            }
            ChapterSheet(
                mode = ChapterSheetMode.PICK,
                sid = state.seriesId ?: 0L,
                chapters = state.chapters,
                downloads = state.seriesDownloads,
                currentAid = state.album?.aid,
                seriesTitle = state.seriesTitle,
                seriesCover = state.album?.cover.orEmpty(),
                imgDomains = imgDomains,
                onPick = { chapter ->
                    // 缓存阅读模式下，如果用户主动加载全部并选了未缓存章节，切出 cachedOnly
                    val nextCachedOnly = state.cachedOnly && chapter.id in doneIds
                    onOpenChapter(chapter.id, null, nextCachedOnly)
                },
                onDownload = { _, _ -> },
                onDismiss = { tocOpen = false },
                localOnly = state.chaptersSource == ChapterSource.LOCAL,
                totalChapters = state.seriesTotal,
                refreshing = state.chaptersLoading,
                onRefreshRemote = { viewModel.loadChapters(forceRemote = true) },
            )
        }

        if (groupPickerOpen) {
            FavoriteGroupPickerSheet(
                groups = state.groups,
                checked = state.memberGroupIds,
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
    }
}

/**
 * 阅读器加载失败时的兜底页：左上角保留返回键，合集且本机有已缓存章节时提供目录逃生出口。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReaderErrorOverlay(
    error: UiError,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    onOpenCachedChapters: (() -> Unit)?,
) {
    Box(Modifier.fillMaxSize()) {
        ErrorBox(
            error = error,
            onRetry = onRetry,
            secondaryAction = onOpenCachedChapters?.let { open ->
                {
                    TonalButton(onClick = open) {
                        Icon(
                            imageVector = SeriesIcon,
                            contentDescription = null,
                            modifier = Modifier.size(Sizes.IconInline),
                        )
                        Spacer(Modifier.width(Spacing.xs))
                        Text("查看已下载章节")
                    }
                }
            },
        )
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .windowInsetsPadding(
                    WindowInsets.statusBarsIgnoringVisibility.union(WindowInsets.displayCutout),
                )
                .padding(start = Spacing.lg, top = Spacing.sm)
                .size(Sizes.ToolbarHeight)
                .readerDarkGlass(
                    shape = CircleShape,
                    backdrop = null,
                    minDimension = Sizes.ToolbarHeight,
                ),
            contentAlignment = Alignment.Center,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回",
                    tint = readerChromeTint(),
                    modifier = Modifier.size(Sizes.IconBar),
                )
            }
        }
    }
}

/**
 * 音量键在上下滚动模式下一次推进多少屏。
 *
 * 留一成重叠：正好推一屏时，视口切在图片中间的那一截会被直接跳过去 ——
 * 而漫画常常一屏放不下，切在中间是常态。重叠让那半截在下一屏里再露一次。
 */
private const val TURN_OVERLAP = 0.9f

@Composable
private fun ReaderContent(
    state: ReaderUiState,
    aiSheetVisible: Boolean,
    repairVisible: Boolean,
    onRepairPage: (Int) -> Unit,
    aiState: ReaderAiState,
    pageIndex: Int,
    seek: SeekRequest?,
    turn: TurnRequest?,
    onPageChanged: (Int) -> Unit,
    onSeek: (Int) -> Unit,
    onModeChange: (ReaderMode) -> Unit,
    onHighSpeedChange: (Boolean) -> Unit,
    onDirectionChange: (ReaderDirection) -> Unit,
    onToggleZoom: (Boolean) -> Unit,
    onPreviewAdjust: (ImageAdjust) -> Unit,
    onCommitAdjust: () -> Unit,
    onBrightnessChange: (Float) -> Unit,
    onToggleAutoScroll: () -> Unit,
    onAutoScrollStop: () -> Unit,
    onAutoSpeedChange: (AutoSpeed) -> Unit,
    /** 把第 N 页的原图存进系统相册。**权限已在这一层之外问过**。 */
    onSavePage: (Int) -> Unit,
    onToggleFavorite: () -> Unit,
    onLongClickFavorite: () -> Unit,
    onAddDownload: () -> Unit,
    onRemoveDownload: () -> Unit,
    onReload: () -> Unit,
    onBack: () -> Unit,
    onOpenChapter: (aid: Long, page: Int?) -> Unit,
    onOpenToc: () -> Unit,
    onOpenAi: () -> Unit,
    onOpenDetail: () -> Unit,
    albumIdFallback: Long,
    modifier: Modifier = Modifier,
) {
    var chromeVisible by remember { mutableStateOf(true) }

    // 合集：结尾页换成章节卡，两端到头后再拉切话（`ChapterPullBox`）
    val nav = state.series
    val goPrev = { nav?.prevAid?.let { onOpenChapter(it, LAST_PAGE) }; Unit }
    val goNext = { nav?.nextAid?.let { onOpenChapter(it, 0) }; Unit }
    val onEdge: (Boolean) -> Unit = { next -> if (next) goNext() else goPrev() }
    val endPage: @Composable (Modifier) -> Unit = { m ->
        if (nav != null) {
            ChapterEndCard(nav = nav, onPrev = goPrev, onNext = goNext, onToc = onOpenToc, modifier = m)
        } else {
            ReaderEndPage(m)
        }
    }
    var showSettings by remember { mutableStateOf(false) }
    val tablet = tabletLayout
    val controlsVisible = chromeVisible && !(tablet && (showSettings || aiSheetVisible || repairVisible))
    val toggleChrome: () -> Unit = { chromeVisible = !chromeVisible }

    // 弹层上次停在哪一段。状态必须留在这里：弹层每次 `showSettings = true` 才进组合树，
    // 放在它内部的话每次打开都会弹回默认段。
    var settingsSection by rememberSaveable { mutableStateOf(SheetSection.PICTURE) }

    // 触点取阅读器坐标，实际页码仍由各阅读模式判断。
    val pressPoint = remember { PressPoint() }
    var pageMenu by remember(albumIdFallback) { mutableStateOf<PageMenuAnchor?>(null) }
    val openPageMenu: (Int) -> Unit = { index ->
        pageMenu = PageMenuAnchor(index, pressPoint.offset)
    }
    val allowAutoScroll = state.autoScroll && pageMenu == null && !repairVisible

    // 本次实际用哪种排版 —— 宽屏下「单页」自动对开。**只在渲染层派生**，不回写 VM：
    // 它是「意图 + 窗口宽」的函数，存进 UiState 就有了第二份真相。
    // ⚠️ 窗口宽在**这一层**读一次：`ReaderContent` 是阅读器的根、不是 lazy item 里的节点，
    // 所以读 CompositionLocal 是安全的（`ZoomablePage` 里那两条禁令管不到这里）。
    val mode = effectiveReaderMode(
        state.mode,
        LocalWindowWidth.current,
        tabletPortrait = tablet && LocalConfiguration.current.orientation != Configuration.ORIENTATION_LANDSCAPE,
    )

    // 平板切换排版时从当前页重建，不重放上一次拖动或音量键指令。
    val initialSeekId = remember(mode) { seek?.id }
    val initialTurnId = remember(mode) { turn?.id }
    val activeSeek = seek?.takeUnless { tablet && it.id == initialSeekId }
    val activeTurn = turn?.takeUnless { tablet && it.id == initialTurnId }

    // 某一页被放大时锁住外层滚动，否则缩放手势和翻页手势会打架
    var zoomed by remember { mutableStateOf(false) }

    // 上下滚动模式放大时要**浮起**的那一页（存的是 `pages` 里的**下标**）+ 它的 ZoomState。
    //
    // ⚠️ 存下标而不是 `ReaderPage` 本身：`onReload` 会整份换掉 `pages`（换签名），
    // 攥着一个旧的 `ReaderPage` 会让浮层用过期 URL 去请求。
    //
    // 与列表项**共享同一个 `ZoomState` 实例**是这件事的命门：浮层是新组合出来的节点，
    // 拿不到用户正在进行的那次捏合（Compose 的命中路径在按下那一刻就固定了）。
    // 如果给浮层另起一个状态，用户捏到一半就会断档、必须抬手重捏。共享实例之后，
    // 手势仍然由列表项那个节点持有并持续驱动 `zoom.scale`，浮层只是换个容器把它画大。
    //
    // 单页 / 双页不会进来：它们本来就是一屏一单元，就地放大就是全屏。
    var floating by remember { mutableStateOf<Pair<Int, ZoomState>?>(null) }

    // 三个入口（列表项 / 单页 / 双页、以及浮层自己）统一收口到这里。
    //
    // ⚠️ `zoomed`（锁）与 `floating`（要浮起谁）是**两份必须同步的状态** —— 同
    // `reader-zoom-lock-desync.md` 那个「没有缩放却整本划不动」的老坑。下面三个
    // `LaunchedEffect` 每一处都要把它们一起复位，一个都不能漏。
    val onZoomChanged: (Int?, ZoomState) -> Unit = { index, zoom ->
        zoomed = zoom.isZoomed
        floating = if (zoom.isZoomed && index != null && mode == ReaderMode.VERTICAL) {
            index to zoom
        } else {
            null
        }
    }

    LaunchedEffect(pageIndex) { zoomed = false; floating = null }

    // ⚠️ 关掉缩放的瞬间必须把外层锁也解开。`zoomed` 只由 `onZoomChanged` 写，
    // 而关掉开关之后那一层压根不挂手势，就再也没有人来把它改回 false 了 ——
    // 留在 true 就是「滚动被永久锁死」。
    LaunchedEffect(state.zoomEnabled) { if (!state.zoomEnabled) { zoomed = false; floating = null } }

    // ⚠️ 切模式也必须解锁。真正的缩放状态在各 item 自己的 `remember { ZoomState() }`
    // 里，模式一换整棵 item 子树重建、缩放清零，但 `pageIndex` 不变 ——
    // 上面那个 effect 不会重跑，`zoomed = true` 会原样带进新模式：
    // 页面明明是未缩放的，滚动 / 翻页却永久关着。
    //
    // ⚠️ key 用**有效模式**而不是 `state.mode`：宽屏下旋转会把 `SINGLE` 升成 `DOUBLE`，
    // 触发的是同一条重建路径，而 `state.mode` 一点没变 —— 用后者就等于漏了这一支。
    LaunchedEffect(mode) { zoomed = false; floating = null }

    // 画面调节的滤镜。**必须按 adjust 缓存** —— 每帧新建一个
    // ColorMatrixColorFilter 会让 Coil 认为绘制参数变了而反复失效重绘。
    val colorFilter = remember(state.imageAdjust) { state.imageAdjust.toColorFilter() }

    // 系统背光的滑轨状态。**不进 `state`** —— 拖动时它每帧都变，进 UiState 会让这一整个
    // 函数（连同底下三个 reader 的 inline lambda）每帧重组。见 `BrightnessController`。
    val view = LocalView.current
    val brightness = remember(view) {
        BrightnessController(
            window = view.context.findActivity()?.window,
            systemBrightness = { systemScreenBrightness(view.context.contentResolver) },
        )
    }
    // 用 `SideEffect` 而不是在组合里直接赋值：被丢弃的那一次组合不该把它写进去。
    SideEffect {
        brightness.onCommit = onBrightnessChange
    }

    val pages = state.pages

    /**
     * 进场动画：**黑底瞬时铺满，内容自己缩放 + 淡入**。
     *
     * ## 为什么不整页淡入 ★
     *
     * 阅读器下面压着的是 **tab 层**，而 tab 层不在 NavHost 里、**不参与任何转场** ——
     * 它是原地不动的。所以「整页从 0 淡入」就等于：头 100ms 里上一屏 **100% 原样**
     * 露在底下。从「浏览记录」「已缓存」直接点进来时最明显，因为下面就是那个列表。
     *
     * 一度用「把淡入起点抬到 `initialAlpha = 0.85`」来盖住它 —— 那等于没有动画，
     * 点进去就是「啪」一下全黑。
     *
     * 正解是分工：**黑底不淡入**（路由那边 `enterTransition = None`，而且
     * `ReaderScreen` 最外层**无条件**铺了一层纯黑，所以第一帧就已经是黑的，
     * 不可能闪过上一屏），**动效交给内容**（0.94 → 1.0 缩放 + 淡入）。
     * 读起来是「画面沉入黑底」。
     *
     * ⚠️ 这层 `ReaderContent` 里的黑底是**第二道**，不是第一道 —— 真正保证
     * 「第一帧就黑」的是 `ReaderScreen` 门禁**外面**那层。这里留着是为了
     * `ReaderContent` 单独拿出来时也是自洽的。
     * **别把外面那层挪走**，见 `ReaderScreen` 里那段注释。
     *
     * 用两个 `animateFloatAsState` 而不是一个：缩放要弹簧（`Motion.Floor`），
     * 透明度不能用弹簧 —— 过冲会让 alpha 越过 1。
     */
    var arrived by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { arrived = true }

    val enterScale by animateFloatAsState(
        targetValue = if (arrived) 1f else 0.94f,
        animationSpec = Motion.Floor,
        label = "reader-enter-scale",
    )
    val enterAlpha by animateFloatAsState(
        targetValue = if (arrived) 1f else 0f,
        animationSpec = Motion.fade(Motion.Duration.Medium),
        label = "reader-enter-alpha",
    )

    Box(modifier.fillMaxSize().background(Color.Black).trackPressPoint(pressPoint)) {
        // 控制栏和长按菜单共用页图背景，无可见玻璃控件时停止录制。
        // ⚠️ 挂在这一层（`graphicsLayer` **之外**）而不是内容层之内：内容层带着
        // 进场的缩放变换，`layerBackdrop` 的录制边界算的是节点的**布局尺寸**（不含缩放），
        // 套在变换里面会让采样位置对不上。
        val glassOn = glassActive()
        val readerBackdrop = rememberLayerBackdrop(
            onDraw = remember { { drawRect(Color.Black); drawContent() } },
        )

        // ⚠️ 缩放只包**内容**，不包下面的控制层 —— 顶栏和底部面板跟着一起缩会显得
        // 整页在晃，而它们是「贴在屏幕边上」的东西。
        Box(
            Modifier
                .fillMaxSize()
                .then(
                    if (glassOn && (controlsVisible || pageMenu != null)) {
                        Modifier.layerBackdrop(readerBackdrop)
                    } else {
                        Modifier
                    },
                )
                .graphicsLayer {
                scaleX = enterScale
                scaleY = enterScale
                alpha = enterAlpha
                // ⚠️ 默认的 `Auto` 策略在 alpha < 1 时会给**整屏**开一个离屏缓冲，
                // 而这一层底下压着的正是阅读器的整个列表 —— 那笔开销恰好撞在列表
                // 首次 measure/layout + 首批解码的那几帧上，也就是「进阅读器那一下」。
                // `ModulateAlpha` 改成逐绘制指令乘 alpha，省掉那块缓冲。
                //
                // 能这么换的前提是**内容互不重叠**：阅读器一屏就是一张（双页模式下是
                // 并排两张）页图，不存在重叠处叠色的问题。观感与之前完全一致。
                compositingStrategy = CompositingStrategy.ModulateAlpha
            },
        ) {
            val tapLayout = readerTapLayout(tablet, mode == ReaderMode.VERTICAL, controlsVisible)
            // 页图和章节按钮优先处理点击，外层只接收两侧留白和尾页空白。
            val marginTap = if (tablet) {
                Modifier.pointerInput(Unit) {
                    detectTapGestures(onTap = { toggleChrome() })
                }
            } else Modifier
            // 合集两端的切话：列表到头后再拉，带阻尼，过线松手才切（见 `ChapterPullBox`）
            ChapterPullBox(
                axis = when {
                    mode == ReaderMode.VERTICAL -> PullAxis.VERTICAL
                    state.direction == ReaderDirection.RTL -> PullAxis.HORIZONTAL_RTL
                    else -> PullAxis.HORIZONTAL
                },
                nav = nav,
                onCommit = onEdge,
                modifier = Modifier.fillMaxSize().then(marginTap),
            ) {
                CompositionLocalProvider(LocalReaderTapLayout provides tapLayout) {
                    when (mode) {
                        ReaderMode.VERTICAL -> VerticalReader(
                            pages = pages,
                            aiState = aiState,
                            endPage = endPage,
                            highSpeed = state.highSpeed,
                            initialIndex = pageIndex,
                            seek = activeSeek,
                            turn = activeTurn,
                            colorFilter = colorFilter,
                            scrollEnabled = !zoomed,
                            zoomEnabled = state.zoomEnabled,
                            autoScroll = allowAutoScroll && !zoomed,
                            autoSpeed = state.autoSpeed,
                            onAutoScrollStop = onAutoScrollStop,
                            onLongPressPage = openPageMenu,
                            onPageChanged = onPageChanged,
                            onToggleChrome = toggleChrome,
                            onZoomChanged = { index, zoom -> onZoomChanged(index, zoom) },
                            onReload = onReload,
                        )

                        ReaderMode.SINGLE, ReaderMode.FIXED_SINGLE -> PagedReader(
                            pages = pages,
                            aiState = aiState,
                            endPage = endPage,
                            highSpeed = state.highSpeed,
                            direction = state.direction,
                            initialIndex = pageIndex,
                            seek = activeSeek,
                            turn = activeTurn,
                            colorFilter = colorFilter,
                            scrollEnabled = !zoomed,
                            zoomEnabled = state.zoomEnabled,
                            autoScroll = allowAutoScroll && !zoomed,
                            autoSpeed = state.autoSpeed,
                            onAutoScrollStop = onAutoScrollStop,
                            onLongPressPage = openPageMenu,
                            onPageChanged = onPageChanged,
                            onToggleChrome = toggleChrome,
                            onZoomChanged = { zoom -> onZoomChanged(null, zoom) },
                            onReload = onReload,
                        )

                        ReaderMode.DOUBLE -> DoubleReader(
                            pages = pages,
                            aiState = aiState,
                            endPage = endPage,
                            highSpeed = state.highSpeed,
                            direction = state.direction,
                            initialIndex = pageIndex,
                            seek = activeSeek,
                            turn = activeTurn,
                            colorFilter = colorFilter,
                            scrollEnabled = !zoomed,
                            zoomEnabled = state.zoomEnabled,
                            autoScroll = allowAutoScroll && !zoomed,
                            autoSpeed = state.autoSpeed,
                            onAutoScrollStop = onAutoScrollStop,
                            onLongPressPage = openPageMenu,
                            onPageChanged = onPageChanged,
                            onToggleChrome = toggleChrome,
                            onZoomChanged = { zoom -> onZoomChanged(null, zoom) },
                            onReload = onReload,
                        )
                    }
                }
            }
        }

        floating?.let { (index, zoom) ->
            pages.getOrNull(index)?.let { page ->
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    ZoomablePage(
                        page = page,
                        highSpeed = state.highSpeed,
                        zoom = zoom,
                        fillHeight = true,
                        colorFilter = colorFilter,
                        onClickLeft = {},
                        onClickRight = {},
                        onClickCenter = toggleChrome,
                        onZoomChanged = { z -> onZoomChanged(index, z) },
                        zoomEnabled = true,
                        onLongPress = { openPageMenu(index) },
                        onReload = onReload,
                        aiState = aiState,
                        totalPages = pages.size,
                    )
                }
            }
        }

        if (!tablet) {
            AnimatedVisibility(
                visible = chromeVisible,
                enter = slideInHorizontally(Motion.pageOffset) { -it } + fadeIn(Motion.fade()),
                exit = slideOutHorizontally(Motion.pageOffset) { -it } + fadeOut(Motion.fade()),
                modifier = Modifier.align(Alignment.CenterStart),
            ) {
                BrightnessRail(
                    controller = brightness,
                    remembered = state.brightness,
                    backdrop = readerBackdrop.takeIf { glassOn },
                )
            }
        }

        // 顶栏 / 底栏的进出。
        //
        // 以前是 `if (chromeVisible) { ... }` 硬切 —— 点一下中间，"啪"地整条消失，
        // 很硬。现在**从哪来回哪去**：顶栏从上边滑出去、底栏往下边滑出去，
        // 进场走反方向。
        //
        // 位移用 `Motion.pageOffset`、透明度用 `Motion.fade()`。
        // ⚠️ 这是**页内**的上下栏进出，不是页面转场 —— 后者已经改用
        // `MaterialTheme.motionScheme`（见 `AppNav.pageTransitions()`），两者不必同源。
        // 规格。`Motion` 的类注释要求这两者节奏一致，一个弹簧一个曲线会让动画
        // "上半身和下半身不同步"。
        AnimatedVisibility(
            visible = controlsVisible,
            enter = slideInVertically(Motion.pageOffset) { -it } + fadeIn(Motion.fade()),
            exit = slideOutVertically(Motion.pageOffset) { -it } + fadeOut(Motion.fade()),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            ReaderTopBar(
                onOpenToc = if (state.isSeries) onOpenToc else null,
                aiState = aiState,
                onOpenAi = onOpenAi,
                favorite = state.favorite,
                download = state.download,
                autoScroll = state.autoScroll,
                onBack = onBack,
                onToggleAutoScroll = onToggleAutoScroll,
                onToggleFavorite = onToggleFavorite,
                onLongClickFavorite = onLongClickFavorite,
                onAddDownload = onAddDownload,
                onRemoveDownload = onRemoveDownload,
                backdrop = readerBackdrop.takeIf { glassOn },
                tabletInfo = if (tablet) {
                    {
                        TabletReaderInfo(
                            title = readerCleanTitle(nav, state.album?.title.orEmpty(), state.seriesTitle),
                            albumId = state.album?.aid ?: albumIdFallback,
                            chapterTag = readerChapterBadge(nav),
                            offline = state.source == PageSource.LOCAL,
                            onOpenDetail = onOpenDetail,
                        )
                    }
                } else null,
            )
        }

        AnimatedVisibility(
            visible = controlsVisible,
            enter = slideInVertically(Motion.pageOffset) { it } + fadeIn(Motion.fade()),
            exit = slideOutVertically(Motion.pageOffset) { it } + fadeOut(Motion.fade()),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            if (tablet) {
                TabletReaderBottomBar(
                    brightness = brightness,
                    rememberedBrightness = state.brightness,
                    mode = mode,
                    pageIndex = pageIndex,
                    total = pages.size,
                    onSeek = onSeek,
                    onOpenSettings = { showSettings = true },
                    backdrop = readerBackdrop.takeIf { glassOn },
                )
            } else {
                ReaderBottomPanel(
                    title = readerCleanTitle(nav, state.album?.title.orEmpty(), state.seriesTitle),
                    albumId = state.album?.aid ?: albumIdFallback,
                    pageIndex = pageIndex,
                    total = pages.size,
                    offline = state.source == PageSource.LOCAL,
                    onSeek = onSeek,
                    onOpenSettings = { showSettings = true },
                    backdrop = readerBackdrop.takeIf { glassOn },
                    chapterTag = readerChapterBadge(nav),
                    onOpenDetail = onOpenDetail,
                )
            }
        }
        pageMenu?.let { anchor ->
            val index = anchor.index
            val workMode = LocalWorkMode.current
            PageActionMenu(
                anchor = anchor,
                pageNumber = pages.getOrNull(index)?.displayNumber ?: (index + 1),
                color = aiState.mcolor.takeIf { aiState.colorActive && workMode == WorkMode.OFF },
                backdrop = readerBackdrop.takeIf { glassOn && floating == null },
                onRepair = {
                    pageMenu = null
                    onRepairPage(index)
                },
                onSave = {
                    pageMenu = null
                    onSavePage(index)
                },
                onDismiss = { pageMenu = null },
            )
        }
    }

    if (showSettings) {
        ReaderSettingsSheet(
            mode = state.mode,
            highSpeed = state.highSpeed,
            direction = state.direction,
            zoomEnabled = state.zoomEnabled,
            autoSpeed = state.autoSpeed,
            adjust = state.imageAdjust,
            section = settingsSection,
            onModeChange = onModeChange,
            onHighSpeedChange = onHighSpeedChange,
            onDirectionChange = onDirectionChange,
            onToggleZoom = { onToggleZoom(!state.zoomEnabled) },
            onAutoSpeedChange = onAutoSpeedChange,
            onPreview = onPreviewAdjust,
            onCommit = onCommitAdjust,
            onSectionChange = { settingsSection = it },
            onDismiss = { showSettings = false },
        )
    }

}

/**
 * 上下连续滚动。
 *
 * ⚠️ `initialIndex` 自己夹紧：`LazyListState` 不像 `PagerState` 那样会纠正越界初值，
 * 传一个 > lastIndex 的索引会得到一片空白。
 *
 * 预热见 [rememberPrefetcher]（三种模式共用）。尾页见 [ReaderEndPage] ——
 * **它的高度是本模式进度条能不能报到最后一页的决定因素**，别按「和图片一样高」改。
 */
@Composable
private fun VerticalReader(
    pages: List<ReaderPage>,
    aiState: ReaderAiState,
    /** 结尾页：普通作品 [ReaderEndPage]，合集是章节卡 */
    endPage: @Composable (Modifier) -> Unit,
    highSpeed: Boolean,
    initialIndex: Int,
    seek: SeekRequest?,
    turn: TurnRequest?,
    colorFilter: ColorFilter?,
    scrollEnabled: Boolean,
    /** 是否允许手势缩放。`false` 时 `ZoomablePage` 那层不挂手势，只剩滚动 / 翻页。 */
    zoomEnabled: Boolean,
    /** 自动滚动。已经与 `!zoomed` 合并过 —— 放大时不该继续自动往前跑。 */
    autoScroll: Boolean,
    autoSpeed: AutoSpeed,
    onAutoScrollStop: () -> Unit,
    /** 长按了某一页（参数是**页下标**）。 */
    onLongPressPage: (Int) -> Unit,
    onPageChanged: (Int) -> Unit,
    onToggleChrome: () -> Unit,
    /** 带上**列表下标**：[ReaderContent] 靠它知道该把哪一页浮起来。 */
    onZoomChanged: (Int, ZoomState) -> Unit,
    onReload: () -> Unit,
) {
    // initialIndex 只在首次组合时生效 —— 正好是切模式重建列表时需要的语义。
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = initialIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0)),
    )

    AutoScrollEffect(
        listState = listState,
        enabled = autoScroll,
        speed = autoSpeed,
        onStop = onAutoScrollStop,
    )

    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collect(onPageChanged)
    }
    LaunchedEffect(listState, seek?.id) {
        val target = seek?.pageIndex ?: return@LaunchedEffect
        // 纵向列表用**瞬移**：跨几百项做一个滚动动画既慢又没意义
        listState.scrollToItem(target.coerceIn(0, (pages.size - 1).coerceAtLeast(0)))
    }
    // 音量键：推一屏。`scrollBy` 到底时返回 ≤0，不用额外判界 —— 它自己就是终点。
    LaunchedEffect(listState, turn?.id) {
        val delta = turn?.delta ?: return@LaunchedEffect
        val viewport = listState.layoutInfo.viewportSize.height
        if (viewport > 0) listState.scrollBy(viewport * TURN_OVERLAP * delta)
    }

    // 列表保留全屏滚动区域，平板横屏的页图宽度限制在窗口短边以内。
    val window = LocalConfiguration.current
    val tablet = tabletLayout
    val pageWidth = verticalPageWidthDp(tablet)
    val pageModifier = if (tablet) Modifier.widthIn(max = pageWidth.dp) else Modifier
    val pageWidthPx = rememberPageWidthPx(pageWidth)
    val prefetch = rememberPrefetcher(pages, highSpeed, pageWidthPx = pageWidthPx, aiState = aiState)
    LaunchedEffect(prefetch, listState) {
        snapshotFlow { listState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collect(prefetch)
    }

    // 尾页高度：`max(按末页宽高比算出的页高, 视口高)`。
    //
    // ⚠️ **不能只用「和图片一样高」**。见 [ReaderEndPage] 的推导：滚到底时视口顶部落在
    // `内容总高 + S − V`，要它落进末页需要 `S ≥ V − H`（H = 末页高，V = 视口高，
    // S = 尾页高）。宽扁的末页（H 很小）会让「S = H」不成立，进度条就还是差一页。
    // 取 max 之后 `S ≥ V > V − H` 恒成立。
    val density = LocalDensity.current
    val screenHeightPx = with(density) { window.screenHeightDp.dp.toPx() }.toInt()
    val endPageHeight = with(density) {
        max(prefetchHeightPx(pages.last(), pageWidthPx), screenHeightPx).toDp()
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = if (tablet) Alignment.CenterHorizontally else Alignment.Start,
        userScrollEnabled = scrollEnabled,
    ) {
        // `itemsIndexed` 而不是 `items`：浮起层要用**列表下标**去 `pages` 里现取那一页，
        // 而 `ReaderPage.index` 是「页在作品里的序号」这个业务字段，两者不保证恒等。
        itemsIndexed(
            items = pages,
            key = { _, page -> page.index },
            contentType = { _, _ -> "page" },
        ) { position, page ->
            val zoom = remember { ZoomState() }
            ZoomablePage(
                page = page,
                modifier = pageModifier,
                highSpeed = highSpeed,
                zoom = zoom,
                colorFilter = colorFilter,
                onClickLeft = {},
                onClickRight = {},
                onClickCenter = onToggleChrome,
                onZoomChanged = { onZoomChanged(position, it) },
                zoomEnabled = zoomEnabled,
                onLongPress = { onLongPressPage(position) },
                onReload = onReload,
                aiState = aiState,
                totalPages = pages.size,
            )
        }
        item(key = END_PAGE_KEY, contentType = "end") {
            endPage(Modifier.fillMaxWidth().height(endPageHeight))
        }
    }
}

/**
 * 左右翻页，一屏一页。
 *
 * ⚠️ 跳页用 `scrollToPage`（瞬移）而不是 `animateScrollToPage`。见 `ReaderScreen` 顶部
 * 「跳页一律瞬移」—— 动画会把路径上每一页都组合一遍、各发一次请求。
 */
@Composable
private fun PagedReader(
    pages: List<ReaderPage>,
    aiState: ReaderAiState,
    /** 结尾页：普通作品 [ReaderEndPage]，合集是章节卡 */
    endPage: @Composable (Modifier) -> Unit,
    highSpeed: Boolean,
    direction: ReaderDirection,
    initialIndex: Int,
    seek: SeekRequest?,
    turn: TurnRequest?,
    colorFilter: ColorFilter?,
    scrollEnabled: Boolean,
    /** 是否允许手势缩放。`false` 时 `ZoomablePage` 那层不挂手势，只剩滚动 / 翻页。 */
    zoomEnabled: Boolean,
    /** 自动翻页。已经与 `!zoomed` 合并过 —— 放大时不该继续自动往前跑。 */
    autoScroll: Boolean,
    autoSpeed: AutoSpeed,
    onAutoScrollStop: () -> Unit,
    /** 长按了某一页（参数是**页下标**）。 */
    onLongPressPage: (Int) -> Unit,
    onPageChanged: (Int) -> Unit,
    onToggleChrome: () -> Unit,
    onZoomChanged: (ZoomState) -> Unit,
    onReload: () -> Unit,
) {
    // 最后一屏是尾页，所以是 `pages.size + 1`。`currentPage` 落在尾页上时
    // `onPageChanged` 会被它自己的越界守卫丢掉，进度条自然停在上一个真实页。
    val pagerState = rememberPagerState(
        initialPage = initialIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0)),
        pageCount = { pages.size + 1 },
    )
    val scope = rememberCoroutineScope()

    // 停在最后一个**真实**页上，不把用户推到「到头了」那一屏。
    AutoPageEffect(
        pagerState = pagerState,
        lastIndex = pages.size - 1,
        enabled = autoScroll,
        speed = autoSpeed,
        onStop = onAutoScrollStop,
    )

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .collect(onPageChanged)
    }
    LaunchedEffect(pagerState, seek?.id) {
        val target = seek?.pageIndex ?: return@LaunchedEffect
        pagerState.scrollToPage(target.coerceIn(0, pages.lastIndex))
    }
    // 音量键：翻一屏。复用点击翻页那枚扩展，语义与点击完全一致（都允许翻到尾页黑板）。
    LaunchedEffect(pagerState, turn?.id) {
        val delta = turn?.delta ?: return@LaunchedEffect
        pagerState.step(scope, delta, pages.size)
    }

    val prefetch = rememberPrefetcher(pages, highSpeed, aiState = aiState)
    LaunchedEffect(prefetch, pagerState) {
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .collect(prefetch)
    }

    // 只有当前页的动图在播。相邻页仍然被 `beyondViewportPageCount` 组合着（划过去就有图），
    // 但它们已经组合、不在组合生命周期里被回收，所以得显式按住。
    // `derivedStateOf` 让集合只在**跨页**时换新实例，滚动途中不触发重组。
    val playingPages by remember(pagerState) {
        derivedStateOf { setOf(pagerState.currentPage) }
    }

    CompositionLocalProvider(LocalPlayingPages provides playingPages) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            userScrollEnabled = scrollEnabled,
            // 从右往左：第 0 页落在右边，向内滑（手指从右往左）翻到下一页。
            //
            // ⚠️ 用 `reverseLayout` 而不是 `LocalLayoutDirection`：后者会把这一层的
            // **文字**也镜像过来（页码、提示语统统反着写），而这里要翻的只有页序。
            reverseLayout = direction == ReaderDirection.RTL,
            // 提前组合相邻页 —— 那一页的 AsyncImage 会提前发起请求，
            // 且尺寸与真正显示时一致（走的是同一条请求路径），等于预加载且不浪费
            beyondViewportPageCount = BEYOND_VIEWPORT_PAGES,
        ) { index ->
            if (index == pages.size) {
                endPage(Modifier.fillMaxSize())
            } else {
                val page = pages[index]
                val zoom = remember { ZoomState() }
                // RTL 下「下一页在左边」，所以左右点击区对调 —— 页序翻了个方向，
                // 但点击区是按**屏幕**分的，不跟着翻就得反着点。
                val stepForward = { pagerState.step(scope, +1, pages.size) }
                val stepBack = { pagerState.step(scope, -1, pages.size) }
                ZoomablePage(
                    page = page,
                    highSpeed = highSpeed,
                    zoom = zoom,
                    fillHeight = true,
                    colorFilter = colorFilter,
                    onClickLeft = if (direction == ReaderDirection.RTL) stepForward else stepBack,
                    onClickRight = if (direction == ReaderDirection.RTL) stepBack else stepForward,
                    onClickCenter = onToggleChrome,
                    onZoomChanged = onZoomChanged,
                    zoomEnabled = zoomEnabled,
                    onLongPress = { onLongPressPage(index) },
                    onReload = onReload,
                    aiState = aiState,
                    totalPages = pages.size,
                )
            }
        }
    }
}

/**
 * 双页：一屏并排两页，**首屏独占**（第 1 页单独一屏，之后 2-3、4-5…）。
 *
 * ⚠️ `pageIndex` 依然是**页下标**，跨页号只在这一层换算。翻页时回报
 * [firstPageOfSpread]，所以从双页切到单页会落在刚才那屏的**左半页**上，
 * 而不是跳到别的页。换算本身在 `PageSpread.kt`（纯函数，有单测）。
 *
 * 跳页同样是 `scrollToPage` 瞬移，理由见 `ReaderScreen` 顶部的「跳页一律瞬移」。
 */
@Composable
private fun DoubleReader(
    pages: List<ReaderPage>,
    aiState: ReaderAiState,
    /** 结尾页：普通作品 [ReaderEndPage]，合集是章节卡 */
    endPage: @Composable (Modifier) -> Unit,
    highSpeed: Boolean,
    direction: ReaderDirection,
    initialIndex: Int,
    seek: SeekRequest?,
    turn: TurnRequest?,
    colorFilter: ColorFilter?,
    scrollEnabled: Boolean,
    /** 是否允许手势缩放。`false` 时 `ZoomablePage` 那层不挂手势，只剩滚动 / 翻页。 */
    zoomEnabled: Boolean,
    /** 自动翻页。已经与 `!zoomed` 合并过 —— 放大时不该继续自动往前跑。 */
    autoScroll: Boolean,
    autoSpeed: AutoSpeed,
    onAutoScrollStop: () -> Unit,
    /** 长按了某一页（参数是**页下标**）。 */
    onLongPressPage: (Int) -> Unit,
    onPageChanged: (Int) -> Unit,
    onToggleChrome: () -> Unit,
    onZoomChanged: (ZoomState) -> Unit,
    onReload: () -> Unit,
) {
    // ⚠️ 真实的跨页数来自 `spreadCount`（纯函数、有单测），尾页那个 `+1` **只加在这里**，
    // 别去改 `PageSpread.kt` —— 那会让「第 N 页属于哪一屏」的换算跟着变，把单测和切模式
    // 的位置保持一起带歪。
    val realSpreads = spreadCount(pages.size)
    val totalSpreads = realSpreads + 1
    val pagerState = rememberPagerState(
        initialPage = spreadOf(initialIndex).coerceIn(0, (realSpreads - 1).coerceAtLeast(0)),
        pageCount = { totalSpreads },
    )
    val scope = rememberCoroutineScope()

    // 停在最后一跨页上，不把用户推到「到头了」那一屏。
    AutoPageEffect(
        pagerState = pagerState,
        lastIndex = realSpreads - 1,
        enabled = autoScroll,
        speed = autoSpeed,
        onStop = onAutoScrollStop,
    )

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .collect { spread -> onPageChanged(firstPageOfSpread(spread)) }
    }
    LaunchedEffect(pagerState, seek?.id) {
        val target = seek?.pageIndex ?: return@LaunchedEffect
        pagerState.scrollToPage(spreadOf(target).coerceIn(0, (realSpreads - 1).coerceAtLeast(0)))
    }
    // 音量键：翻一屏（两页）。⚠️ 这里正是「拿 `seekTo(pageIndex + 1)` 顶替」会退化的地方 ——
    // 页级 +1 经常落在同一个跨页上，等于按了没反应。
    LaunchedEffect(pagerState, turn?.id) {
        val delta = turn?.delta ?: return@LaunchedEffect
        pagerState.step(scope, delta, totalSpreads - 1)
    }

    // 预热以当前跨页的**左半页**为窗口中心，前后各 2 页 —— 对双页来说正好覆盖
    // 上一屏和下一屏，比自己算跨页边界简单且不会漏。
    // 单独的封面和尾页也保持半宽，预热和显示共用相同尺寸。
    val tablet = tabletLayout
    val prefetch = rememberPrefetcher(pages, highSpeed, pageWidthPx = rememberPageWidthPx() / 2, aiState = aiState)
    LaunchedEffect(prefetch, pagerState) {
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .collect { spread -> prefetch(firstPageOfSpread(spread)) }
    }

    // 同一屏里的两页都在可视范围内，一起播；相邻屏被组合着但不动（理由同 `PagedReader`）。
    val playingPages by remember(pagerState, realSpreads, pages.size) {
        derivedStateOf {
            val spread = pagerState.currentPage
            if (spread >= realSpreads) {
                emptySet()
            } else {
                setOfNotNull(firstPageOfSpread(spread), secondPageOfSpread(spread, pages.size))
            }
        }
    }

    CompositionLocalProvider(LocalPlayingPages provides playingPages) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            userScrollEnabled = scrollEnabled,
            // 见 `PagedReader` 同名参数：只翻页序，不镜像文字。
            reverseLayout = direction == ReaderDirection.RTL,
            beyondViewportPageCount = BEYOND_VIEWPORT_PAGES,
        ) { spread ->
            if (spread >= realSpreads) {
                // 尾页独占一屏：最后一屏本来常常只有半页，再并一个「到头了」会很挤
                endPage(Modifier.fillMaxSize())
            } else {
                val firstIndex = firstPageOfSpread(spread)
                val secondIndex = secondPageOfSpread(spread, pages.size)
                // RTL 下同一屏里**页号大的在左边**。`PageSpread` 算的只是「哪两页配一对」，
                // 与屏幕左右无关（那条不变量由 `PageSpreadTest` 钉着，别去动它）——
                // 左右由 `ZoomableSpread` 的 `rtl` 决定。
                val rtl = direction == ReaderDirection.RTL
                // 整个跨页共用一个 ZoomState —— 两页各自缩放的话，放大后夹取范围按半屏算，会错位
                val zoom = remember { ZoomState() }
                val stepForward = { pagerState.step(scope, +1, totalSpreads - 1) }
                val stepBack = { pagerState.step(scope, -1, totalSpreads - 1) }
                val centerSingle = tablet && secondIndex == null
                ZoomableSpread(
                    left = pages[firstIndex],
                    right = secondIndex?.let { pages[it] },
                    centerSingle = centerSingle,
                    rtl = rtl,
                    highSpeed = highSpeed,
                    zoom = zoom,
                    colorFilter = colorFilter,
                    onClickLeft = if (rtl) stepForward else stepBack,
                    onClickRight = if (rtl) stepBack else stepForward,
                    onClickCenter = onToggleChrome,
                    onZoomChanged = onZoomChanged,
                    zoomEnabled = zoomEnabled,
                    onLongPress = { fraction ->
                        spreadPageAt(fraction, firstIndex, secondIndex, rtl, centerSingle)?.let(onLongPressPage)
                    },
                    onReload = onReload,
                    aiState = aiState,
                    totalPages = pages.size,
                )
            }
        }
    }
}

/** 左右点击区域翻页；越界就不动。 */
private fun PagerState.step(
    scope: kotlinx.coroutines.CoroutineScope,
    delta: Int,
    lastIndex: Int,
) {
    val target = currentPage + delta
    if (target in 0..lastIndex) scope.launch { animateScrollToPage(target) }
}

/** 沿 `ContextWrapper` 链向上找宿主 Activity。找不到就返回 null（系统栏 / 背光那两件事跳过即可）。 */
internal fun Context.findActivity(): Activity? {
    var ctx: Context = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}
