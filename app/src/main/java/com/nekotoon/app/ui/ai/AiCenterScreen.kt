package com.nekotoon.app.ui.ai

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nekotoon.app.data.api.dto.AiCrowdRow
import com.nekotoon.app.data.api.dto.AiMod
import com.nekotoon.app.data.api.dto.AiMyTasksCounts
import com.nekotoon.app.data.repo.AccountState
import com.nekotoon.app.ui.common.AccountLoginDialog
import com.nekotoon.app.ui.common.AiColorIcon
import com.nekotoon.app.ui.common.AiTranslateIcon
import com.nekotoon.app.ui.common.AppDropdownDivider
import com.nekotoon.app.ui.common.AppDropdownMenu
import com.nekotoon.app.ui.common.AppDropdownMenuItem
import com.nekotoon.app.ui.common.AppPullRefreshIndicator
import com.nekotoon.app.ui.common.AppTabRow
import com.nekotoon.app.ui.common.AppTopBar
import com.nekotoon.app.ui.common.CountPill
import com.nekotoon.app.ui.common.EmptyBox
import com.nekotoon.app.ui.common.ErrorBox
import com.nekotoon.app.ui.common.FilterChipButton
import com.nekotoon.app.ui.common.IconButtonSurface
import com.nekotoon.app.ui.common.LoadingBox
import com.nekotoon.app.ui.common.LocalNotifier
import com.nekotoon.app.ui.common.PrimaryButton
import com.nekotoon.app.ui.common.PullableState
import com.nekotoon.app.ui.common.entryFloat
import com.nekotoon.app.ui.common.rememberEntryBatchByIds
import com.nekotoon.app.ui.common.rememberTabPager
import com.nekotoon.app.ui.settings.SettingsViewModel
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.appGlass
import com.nekotoon.app.ui.theme.glassNeutralBody
import com.nekotoon.app.ui.theme.glassSolidBorder
import com.nekotoon.app.ui.theme.glassSolidColor

private const val LOAD_MORE_THRESHOLD = 4

/**
 * AI 中心二级页：顶栏下拉切 AI 翻译 / AI 上色，下方一层轻胶囊切「我的任务 / 任务大厅 / 众筹」。
 * 次级筛选与排序统一收进单枚下拉芯片，避免多层导航堆叠挤压首屏。
 */
@Composable
fun AiCenterScreen(
    viewModel: AiCenterViewModel,
    settingsViewModel: SettingsViewModel,
    imgDomains: List<String>,
    unreadInboxCount: Int,
    onBack: () -> Unit,
    onOpenInbox: () -> Unit,
    onOpenDetail: (Long) -> Unit,
    onOpenReader: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val account by settingsViewModel.account.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val tabPager = rememberTabPager(AiCenterTab.entries.size)
    val activeTab = AiCenterTab.entries[tabPager.index]
    val notify = LocalNotifier.current

    var showLogin by remember { mutableStateOf(false) }
    var showQuota by remember { mutableStateOf(false) }
    var pendingContrib by remember { mutableStateOf<AiCrowdRow?>(null) }

    LaunchedEffect(viewModel) {
        viewModel.notice.collect { msg -> notify(msg) }
    }

    LaunchedEffect(account) {
        when (account) {
            is AccountState.LoggedIn -> {
                viewModel.ensureSummaryLoaded()
                viewModel.ensureTabLoaded(activeTab)
            }
            AccountState.LoggedOut -> viewModel.onLoggedOut()
            AccountState.Unknown -> Unit
        }
    }

    LaunchedEffect(account, activeTab) {
        if (account is AccountState.LoggedIn) {
            viewModel.ensureTabLoaded(activeTab)
        }
    }

    Column(modifier.fillMaxSize()) {
        if (account is AccountState.LoggedIn) {
            AiCenterTopBar(
                mod = state.mod,
                hasUnreadInbox = unreadInboxCount > 0,
                onBack = onBack,
                onSelectMod = { mod -> viewModel.selectMod(mod, activeTab) },
                onOpenInbox = onOpenInbox,
                onOpenQuota = {
                    viewModel.ensureSummaryLoaded()
                    showQuota = true
                },
            )
        } else {
            AppTopBar(onBack = onBack, title = "AI 中心")
        }

        when (account) {
            AccountState.Unknown -> LoadingBox(Modifier.weight(1f))

            AccountState.LoggedOut -> EmptyBox(
                icon = Icons.Outlined.AutoAwesome,
                title = "未登录",
                description = "登录后可查看我的 AI 任务、任务大厅与众筹进度",
                action = {
                    PrimaryButton(onClick = { showLogin = true }) {
                        Text("登录")
                    }
                },
                modifier = Modifier.weight(1f),
            )

            is AccountState.LoggedIn -> {
                if (state.maintActive) {
                    AiMaintBanner(
                        message = state.maintMsg,
                        modifier = Modifier.padding(
                            start = Spacing.lg,
                            end = Spacing.lg,
                            bottom = Spacing.xs,
                        ),
                    )
                }

                val tabLabels = remember(state.mod) {
                    listOf("我的任务", "任务大厅", state.mod.crowdTabLabel)
                }
                AppTabRow(
                    labels = tabLabels,
                    selectedIndex = tabPager.index,
                    onSelect = { tabPager.select(it) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = Spacing.lg,
                            end = Spacing.lg,
                            bottom = Spacing.xs,
                        ),
                )

                HorizontalPager(
                    state = tabPager.pager,
                    userScrollEnabled = true,
                    beyondViewportPageCount = AiCenterTab.entries.size - 1,
                    key = { AiCenterTab.entries[it].name },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) { page ->
                    if (page !in tabPager.visited) {
                        Box(Modifier.fillMaxSize())
                        return@HorizontalPager
                    }
                    when (AiCenterTab.entries[page]) {
                        AiCenterTab.MY_TASKS -> MyTasksPane(
                            state = state,
                            imgDomains = imgDomains,
                            onSelectFilter = viewModel::selectMyFilter,
                            onRefresh = viewModel::refreshMyTasks,
                            onLoadMore = viewModel::loadMoreMyTasks,
                            onOpenDetail = onOpenDetail,
                            onOpenReader = onOpenReader,
                        )
                        AiCenterTab.HALL -> HallPane(
                            state = state,
                            imgDomains = imgDomains,
                            onSelectView = viewModel::selectHallView,
                            onRefresh = viewModel::refreshHall,
                            onLoadMore = viewModel::loadMoreHall,
                            onWatch = viewModel::watchHallItem,
                            onOpenDetail = onOpenDetail,
                        )
                        AiCenterTab.CROWD -> CrowdPane(
                            state = state,
                            imgDomains = imgDomains,
                            onSelectSort = viewModel::selectCrowdSort,
                            onRefresh = viewModel::refreshCrowd,
                            onLoadMore = viewModel::loadMoreCrowd,
                            onOpenDetail = onOpenDetail,
                            onAskContrib = { row ->
                                if (state.maintActive) {
                                    notify(state.maintMsg.ifBlank { "当前服务维护中，暂不可参与众筹" })
                                } else {
                                    pendingContrib = row
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    if (showLogin) {
        AccountLoginDialog(
            viewModel = settingsViewModel,
            onDismiss = { showLogin = false },
        )
    }

    if (showQuota && account is AccountState.LoggedIn) {
        AiQuotaDialog(
            summary = state.summary,
            loading = state.summaryLoading,
            onRefresh = { viewModel.refreshAll(activeTab) },
            onDismiss = { showQuota = false },
        )
    }

    pendingContrib?.let { target ->
        AiCrowdContribDialog(
            mod = state.mod,
            row = target,
            availQuota = state.availQuota,
            busy = state.contributingAid == target.aid,
            onConfirm = { pages ->
                viewModel.submitCrowdContrib(target.aid, pages) {
                    pendingContrib = null
                    settingsViewModel.refreshAiQuota()
                }
            },
            onDismiss = { pendingContrib = null },
        )
    }
}

/** 顶栏：整排严格对齐 40dp（Sizes.IconButtonSlot）的左 2 右 2 对称布局：返回 + 模块下拉 / 收件箱 + 额度。 */
@Composable
private fun AiCenterTopBar(
    mod: AiMod,
    hasUnreadInbox: Boolean,
    onBack: () -> Unit,
    onSelectMod: (AiMod) -> Unit,
    onOpenInbox: () -> Unit,
    onOpenQuota: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val pillColor = glassNeutralBody()
    val arrowRotation by animateFloatAsState(
        targetValue = if (menuOpen) 180f else 0f,
        animationSpec = Motion.Snappy,
        label = "aiModDropdownArrow",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Sizes.TouchTarget)
            .padding(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        IconButtonSurface(
            icon = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = "返回",
            onClick = onBack,
            size = Sizes.IconButtonSlot,
            iconSize = Sizes.IconBar,
        )

        Box {
            Surface(
                shape = AppShapes.Button,
                color = glassSolidColor(pillColor),
                border = glassSolidBorder(BorderStroke(Sizes.Stroke, MaterialTheme.colorScheme.outlineVariant)),
                modifier = Modifier
                    .height(Sizes.IconButtonSlot)
                    .appGlass(
                        shape = AppShapes.Button,
                        bodyColor = pillColor,
                        minDimension = Sizes.IconButtonSlot,
                    )
                    .clip(AppShapes.Button)
                    .clickable { menuOpen = true },
            ) {
                Row(
                    modifier = Modifier.padding(start = Spacing.md, end = Spacing.sm),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = if (mod == AiMod.MTR) AiTranslateIcon else AiColorIcon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(Sizes.IconInline),
                    )
                    Text(
                        text = mod.label,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Icon(
                        imageVector = Icons.Filled.KeyboardArrowDown,
                        contentDescription = "切换 AI 模块",
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f),
                        modifier = Modifier
                            .size(Sizes.IconRow)
                            .graphicsLayer { rotationZ = arrowRotation },
                    )
                }
            }

            AppDropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                alignEnd = false,
            ) {
                AiMod.entries.forEachIndexed { index, item ->
                    if (index > 0 && item != mod && AiMod.entries[index - 1] != mod) {
                        AppDropdownDivider()
                    }
                    AppDropdownMenuItem(
                        label = item.label,
                        leadingIcon = if (item == AiMod.MTR) AiTranslateIcon else AiColorIcon,
                        selected = item == mod,
                        onClick = {
                            menuOpen = false
                            onSelectMod(item)
                        },
                    )
                }
            }
        }

        Spacer(Modifier.weight(1f))

        IconButtonSurface(
            icon = if (hasUnreadInbox) Icons.Filled.Notifications else Icons.Outlined.NotificationsNone,
            contentDescription = if (hasUnreadInbox) "系统收件箱（有未读）" else "系统收件箱",
            emphasized = hasUnreadInbox,
            onClick = onOpenInbox,
            size = Sizes.IconButtonSlot,
            iconSize = Sizes.IconBar,
        )

        IconButtonSurface(
            icon = Icons.Outlined.AccountBalanceWallet,
            contentDescription = "查看 AI 额度",
            onClick = onOpenQuota,
            size = Sizes.IconButtonSlot,
            iconSize = Sizes.IconBar,
        )
    }
}

/** 列表顶部轻量筛选行：左侧单枚下拉取值芯片，右侧可选轻量读数胶囊。 */
@Composable
private fun <T> AiFilterToolbar(
    label: String,
    active: Boolean,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    trailingCount: String? = null,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = Sizes.ToolbarHeight),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Box {
            FilterChipButton(
                label = label,
                selected = active,
                onClick = { expanded = true },
            )
            AppDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                alignEnd = false,
            ) {
                options.forEachIndexed { index, (value, text) ->
                    val isSelected = value == selected
                    val prevSelected = index > 0 && options[index - 1].first == selected
                    if (index > 0 && !isSelected && !prevSelected) {
                        AppDropdownDivider()
                    }
                    AppDropdownMenuItem(
                        label = text,
                        selected = isSelected,
                        onClick = {
                            expanded = false
                            onSelect(value)
                        },
                    )
                }
            }
        }

        if (!trailingCount.isNullOrBlank()) {
            CountPill(text = trailingCount, height = Sizes.ChipHeight)
        }
    }
}

// ---------- Tab 1：我的任务 ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MyTasksPane(
    state: AiCenterUiState,
    imgDomains: List<String>,
    onSelectFilter: (MyTaskFilter) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenDetail: (Long) -> Unit,
    onOpenReader: (Long) -> Unit,
) {
    val page = state.myTasks
    val listState = rememberLazyListState()
    val refreshState = rememberPullToRefreshState()

    val shouldLoadMore by remember(page.hasMore, page.items.size) {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            page.hasMore && total > 0 && last >= total - LOAD_MORE_THRESHOLD
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) onLoadMore()
    }

    val filterOptions = remember(state.myCounts) {
        MyTaskFilter.entries.map { f ->
            val count = f.countOf(state.myCounts)
            f to if (count != null) "${f.label} ($count)" else f.label
        }
    }
    val currentLabel = if (state.myFilter == MyTaskFilter.ALL) {
        state.myFilter.label
    } else {
        filterOptions.firstOrNull { it.first == state.myFilter }?.second ?: state.myFilter.label
    }

    PullToRefreshBox(
        isRefreshing = page.refreshing,
        onRefresh = onRefresh,
        state = refreshState,
        indicator = {
            AppPullRefreshIndicator(
                state = refreshState,
                isRefreshing = page.refreshing,
                modifier = Modifier.align(Alignment.TopCenter),
            )
        },
        modifier = Modifier.fillMaxSize(),
    ) {
        if (page.items.isEmpty()) {
            Column(Modifier.fillMaxSize()) {
                MyTasksHeaderBlock(
                    counts = state.myCounts,
                    activeFilter = state.myFilter,
                    currentLabel = currentLabel,
                    filterOptions = filterOptions,
                    onSelectFilter = onSelectFilter,
                    modifier = Modifier.padding(start = Spacing.lg, top = Spacing.sm, end = Spacing.lg),
                )
                PullableState(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    when {
                        page.error != null -> ErrorBox(
                            error = page.error,
                            onRetry = onRefresh,
                            centerInWindow = false,
                        )
                        page.loading || page.loadedKey == null -> LoadingBox()
                        else -> EmptyBox(
                            icon = Icons.Outlined.TaskAlt,
                            title = "暂无任务",
                            description = "在阅读器点击「AI」即可发起翻译、上色或众筹",
                            centerInWindow = false,
                        )
                    }
                }
            }
        } else {
            val ids = remember(page.items) { page.items.map { it.aid } }
            val batch = rememberEntryBatchByIds(page.entryBatch, ids)
            val entering by remember(batch.timeline) { derivedStateOf { batch.timeline.value < 1f } }
            val liftPx = with(LocalDensity.current) { Motion.EntryStagger.Lift.toPx() }

            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = Spacing.lg,
                    top = Spacing.sm,
                    end = Spacing.lg,
                    bottom = Spacing.xl,
                ),
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                item("header") {
                    MyTasksHeaderBlock(
                        counts = state.myCounts,
                        activeFilter = state.myFilter,
                        currentLabel = currentLabel,
                        filterOptions = filterOptions,
                        onSelectFilter = onSelectFilter,
                    )
                }
                itemsIndexed(
                    items = page.items,
                    key = { _, it -> "${it.aid}-${it.time_str}" },
                ) { index, row ->
                    val fresh = remember(row.aid, batch) { batch.isFresh(row.aid) }
                    AiMyTaskCard(
                        row = row,
                        imgDomains = imgDomains,
                        onOpenDetail = { onOpenDetail(row.aid) },
                        onOpenReader = { onOpenReader(row.aid) },
                        modifier = Modifier
                            .animateItem()
                            .then(
                                if (fresh && entering) {
                                    Modifier.entryFloat(batch.timeline, if (batch.whole) index else 0, liftPx)
                                } else {
                                    Modifier
                                },
                            ),
                    )
                }
                item("footer") {
                    AiListFooter(
                        loadingMore = page.loadingMore,
                        error = page.loadMoreError,
                        hasMore = page.hasMore,
                        onRetry = onLoadMore,
                    )
                }
            }
        }
    }
}

/** 「我的任务」共用头部（4 格数据总览卡 + 筛选行），与任务大厅对齐。 */
@Composable
private fun MyTasksHeaderBlock(
    counts: AiMyTasksCounts?,
    activeFilter: MyTaskFilter,
    currentLabel: String,
    filterOptions: List<Pair<MyTaskFilter, String>>,
    onSelectFilter: (MyTaskFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        AiMyTasksSummaryCard(
            counts = counts,
            activeFilter = activeFilter,
            onSelectFilter = onSelectFilter,
        )
        AiFilterToolbar(
            label = currentLabel,
            active = activeFilter != MyTaskFilter.ALL,
            options = filterOptions,
            selected = activeFilter,
            onSelect = onSelectFilter,
            trailingCount = counts?.all?.let { "共 $it 项" },
        )
    }
}

// ---------- Tab 2：任务大厅（总览 + 排队中 / 最近完成） ----------

private val HALL_VIEW_OPTIONS = HallView.entries.map { it to it.label }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HallPane(
    state: AiCenterUiState,
    imgDomains: List<String>,
    onSelectView: (HallView) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onWatch: (Long) -> Unit,
    onOpenDetail: (Long) -> Unit,
) {
    val page = state.hall
    val refreshState = rememberPullToRefreshState()
    val totalDoneHint = state.effectiveHallSummary?.done_total?.let { "累计 $it 本" }

    PullToRefreshBox(
        isRefreshing = page.refreshing,
        onRefresh = onRefresh,
        state = refreshState,
        indicator = {
            AppPullRefreshIndicator(
                state = refreshState,
                isRefreshing = page.refreshing,
                modifier = Modifier.align(Alignment.TopCenter),
            )
        },
        modifier = Modifier.fillMaxSize(),
    ) {
        when {
            page.items.isEmpty() -> Column(Modifier.fillMaxSize()) {
                HallHeaderBlock(
                    summary = state.effectiveHallSummary,
                    hallView = state.hallView,
                    totalDoneHint = totalDoneHint,
                    onSelectView = onSelectView,
                    modifier = Modifier.padding(start = Spacing.lg, top = Spacing.sm, end = Spacing.lg),
                )
                PullableState(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    when {
                        page.error != null -> ErrorBox(
                            error = page.error,
                            onRetry = onRefresh,
                            centerInWindow = false,
                        )
                        page.loading || page.loadedKey == null -> LoadingBox()
                        state.hallView == HallView.QUEUE -> EmptyBox(
                            icon = Icons.Outlined.HourglassEmpty,
                            title = "当前没有排队任务",
                            description = "队列空闲，提交新任务会立即开始处理",
                            centerInWindow = false,
                        )
                        else -> EmptyBox(
                            icon = Icons.Outlined.TaskAlt,
                            title = "暂无最近完成作品",
                            centerInWindow = false,
                        )
                    }
                }
            }

            state.hallView == HallView.QUEUE -> {
                val ids = remember(page.items) { page.items.map { it.aid } }
                val batch = rememberEntryBatchByIds(page.entryBatch, ids)
                val entering by remember(batch.timeline) { derivedStateOf { batch.timeline.value < 1f } }
                val liftPx = with(LocalDensity.current) { Motion.EntryStagger.Lift.toPx() }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = Spacing.lg,
                        top = Spacing.sm,
                        end = Spacing.lg,
                        bottom = Spacing.xl,
                    ),
                    verticalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    item("header") {
                        HallHeaderBlock(
                            summary = state.effectiveHallSummary,
                            hallView = state.hallView,
                            totalDoneHint = totalDoneHint,
                            onSelectView = onSelectView,
                        )
                    }
                    itemsIndexed(
                        items = page.items,
                        key = { _, it -> "q-${it.aid}-${it.rank}" },
                    ) { index, row ->
                        val fresh = remember(row.aid, batch) { batch.isFresh(row.aid) }
                        AiHallQueueCard(
                            row = row,
                            imgDomains = imgDomains,
                            watchBusy = row.aid in state.watchingIds,
                            onOpenDetail = { onOpenDetail(row.aid) },
                            onWatch = { onWatch(row.aid) },
                            modifier = Modifier
                                .animateItem()
                                .then(
                                    if (fresh && entering) {
                                        Modifier.entryFloat(batch.timeline, if (batch.whole) index else 0, liftPx)
                                    } else {
                                        Modifier
                                    },
                                ),
                        )
                    }
                }
            }

            else -> HallDoneGrid(
                state = state,
                totalDoneHint = totalDoneHint,
                imgDomains = imgDomains,
                onSelectView = onSelectView,
                onLoadMore = onLoadMore,
                onOpenDetail = onOpenDetail,
            )
        }
    }
}

/** 任务大厅共用头部（总览卡 + 视图筛选行），三分支复用同一间距，切换「排队中 / 最近完成」时位置不抖动。 */
@Composable
private fun HallHeaderBlock(
    summary: com.nekotoon.app.data.api.dto.AiHallSummaryData?,
    hallView: HallView,
    totalDoneHint: String?,
    onSelectView: (HallView) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        AiHallSummaryCard(summary = summary)
        AiFilterToolbar(
            label = hallView.label,
            active = hallView != HallView.QUEUE,
            options = HALL_VIEW_OPTIONS,
            selected = hallView,
            onSelect = onSelectView,
            trailingCount = totalDoneHint,
        )
    }
}

@Composable
private fun HallDoneGrid(
    state: AiCenterUiState,
    totalDoneHint: String?,
    imgDomains: List<String>,
    onSelectView: (HallView) -> Unit,
    onLoadMore: () -> Unit,
    onOpenDetail: (Long) -> Unit,
) {
    val page = state.hall
    val gridState = rememberLazyGridState()
    val ids = remember(page.items) { page.items.map { it.aid } }
    val batch = rememberEntryBatchByIds(page.entryBatch, ids)
    val entering by remember(batch.timeline) { derivedStateOf { batch.timeline.value < 1f } }
    val liftPx = with(LocalDensity.current) { Motion.EntryStagger.Lift.toPx() }
    val shouldLoadMore by remember(page.hasMore, page.items.size) {
        derivedStateOf {
            val total = gridState.layoutInfo.totalItemsCount
            val last = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            page.hasMore && total > 0 && last >= total - LOAD_MORE_THRESHOLD
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) onLoadMore()
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(Sizes.GridCardMin),
        state = gridState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = Spacing.lg,
            top = Spacing.sm,
            end = Spacing.lg,
            bottom = Spacing.xl,
        ),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg),
    ) {
        item(key = "header", span = { GridItemSpan(maxLineSpan) }) {
            HallHeaderBlock(
                summary = state.effectiveHallSummary,
                hallView = state.hallView,
                totalDoneHint = totalDoneHint,
                onSelectView = onSelectView,
            )
        }
        gridItemsIndexed(
            items = page.items,
            key = { _, it -> "d-${it.aid}" },
        ) { index, row ->
            val fresh = remember(row.aid, batch) { batch.isFresh(row.aid) }
            AiHallDoneCard(
                row = row,
                mod = state.mod,
                imgDomains = imgDomains,
                onClick = { onOpenDetail(row.aid) },
                modifier = Modifier
                    .animateItem()
                    .then(
                        if (fresh && entering) {
                            Modifier.entryFloat(batch.timeline, if (batch.whole) index / 2 else 0, liftPx)
                        } else {
                            Modifier
                        },
                    ),
            )
        }
        item(key = "footer", span = { GridItemSpan(maxLineSpan) }) {
            AiListFooter(
                loadingMore = page.loadingMore,
                error = page.loadMoreError,
                hasMore = page.hasMore,
                onRetry = onLoadMore,
            )
        }
    }
}

// ---------- Tab 3：众筹翻译 / 众筹上色 ----------

private val CROWD_SORT_OPTIONS = CrowdSort.entries.map { it to it.label }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CrowdPane(
    state: AiCenterUiState,
    imgDomains: List<String>,
    onSelectSort: (CrowdSort) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenDetail: (Long) -> Unit,
    onAskContrib: (AiCrowdRow) -> Unit,
) {
    val page = state.crowd
    val listState = rememberLazyListState()
    val refreshState = rememberPullToRefreshState()

    val shouldLoadMore by remember(page.hasMore, page.items.size) {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            page.hasMore && total > 0 && last >= total - LOAD_MORE_THRESHOLD
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) onLoadMore()
    }

    PullToRefreshBox(
        isRefreshing = page.refreshing,
        onRefresh = onRefresh,
        state = refreshState,
        indicator = {
            AppPullRefreshIndicator(
                state = refreshState,
                isRefreshing = page.refreshing,
                modifier = Modifier.align(Alignment.TopCenter),
            )
        },
        modifier = Modifier.fillMaxSize(),
    ) {
        if (page.items.isEmpty()) {
            Column(Modifier.fillMaxSize()) {
                AiFilterToolbar(
                    label = state.crowdSort.label,
                    active = state.crowdSort != CrowdSort.NEAR,
                    options = CROWD_SORT_OPTIONS,
                    selected = state.crowdSort,
                    onSelect = onSelectSort,
                    trailingCount = state.quotaPillText,
                    modifier = Modifier.padding(start = Spacing.lg, top = Spacing.xs, end = Spacing.lg),
                )
                PullableState(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    when {
                        page.error != null -> ErrorBox(
                            error = page.error,
                            onRetry = onRefresh,
                            centerInWindow = false,
                        )
                        page.loading || page.loadedKey == null -> LoadingBox()
                        else -> EmptyBox(
                            icon = Icons.Outlined.Groups,
                            title = "暂无进行中的众筹",
                            description = "进入任意作品阅读器点击「AI」即可发起新众筹",
                            centerInWindow = false,
                        )
                    }
                }
            }
        } else {
            val ids = remember(page.items) { page.items.map { it.aid } }
            val batch = rememberEntryBatchByIds(page.entryBatch, ids)
            val entering by remember(batch.timeline) { derivedStateOf { batch.timeline.value < 1f } }
            val liftPx = with(LocalDensity.current) { Motion.EntryStagger.Lift.toPx() }

            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = Spacing.lg,
                    top = Spacing.xs,
                    end = Spacing.lg,
                    bottom = Spacing.xl,
                ),
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                item("sort") {
                    AiFilterToolbar(
                        label = state.crowdSort.label,
                        active = state.crowdSort != CrowdSort.NEAR,
                        options = CROWD_SORT_OPTIONS,
                        selected = state.crowdSort,
                        onSelect = onSelectSort,
                        trailingCount = state.quotaPillText,
                    )
                }
                itemsIndexed(
                    items = page.items,
                    key = { _, it -> "c-${it.aid}" },
                ) { index, row ->
                    val fresh = remember(row.aid, batch) { batch.isFresh(row.aid) }
                    AiCrowdCard(
                        row = row,
                        imgDomains = imgDomains,
                        maintActive = state.maintActive,
                        onOpenDetail = { onOpenDetail(row.aid) },
                        onContribute = { onAskContrib(row) },
                        modifier = Modifier
                            .animateItem()
                            .then(
                                if (fresh && entering) {
                                    Modifier.entryFloat(batch.timeline, if (batch.whole) index else 0, liftPx)
                                } else {
                                    Modifier
                                },
                            ),
                    )
                }
                item("footer") {
                    AiListFooter(
                        loadingMore = page.loadingMore,
                        error = page.loadMoreError,
                        hasMore = page.hasMore,
                        onRetry = onLoadMore,
                    )
                }
            }
        }
    }
}
