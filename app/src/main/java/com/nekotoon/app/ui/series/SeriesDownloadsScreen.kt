package com.nekotoon.app.ui.series

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.nekotoon.app.data.api.dto.ChapterBrief
import com.nekotoon.app.data.db.AlbumEntity
import com.nekotoon.app.data.db.DownloadEntity
import com.nekotoon.app.data.db.DownloadStatus
import com.nekotoon.app.data.download.DownloadScheduler
import com.nekotoon.app.di.AppContainer
import com.nekotoon.app.ui.common.AppTopBar
import com.nekotoon.app.ui.common.EmptyBox
import com.nekotoon.app.ui.common.LocalBottomBarOverlap
import com.nekotoon.app.ui.common.LocalWorkMode
import com.nekotoon.app.ui.common.SelectionToolbar
import com.nekotoon.app.ui.common.chapterLabel
import com.nekotoon.app.ui.common.maskedTitle
import com.nekotoon.app.ui.detail.chapterDownloadTitle
import com.nekotoon.app.ui.downloads.DownloadRow
import com.nekotoon.app.ui.downloads.DownloadSelectionActions
import com.nekotoon.app.ui.downloads.DownloadsSummaryBar
import com.nekotoon.app.ui.downloads.QueueActionsMenu
import com.nekotoon.app.ui.theme.Spacing
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 一个合集的下载管理：各话的缓存 / 队列状态，逐话阅读、暂停、删除，或再挑几话加进来。 */
class SeriesDownloadsViewModel(private val container: AppContainer, val sid: Long) : ViewModel() {
    private val repo = container.downloadRepo

    val rows: StateFlow<List<DownloadEntity>> = repo.observeSeries(sid)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _series = MutableStateFlow<AlbumEntity?>(null)
    val series: StateFlow<AlbumEntity?> = _series.asStateFlow()

    private val _chapters = MutableStateFlow<List<ChapterBrief>?>(null)
    val chapters: StateFlow<List<ChapterBrief>?> = _chapters.asStateFlow()

    init {
        viewModelScope.launch { _series.value = runCatching { container.libraryRepo.albumOf(sid) }.getOrNull() }
    }

    /** 「添加章节」弹层打开时才拉。 */
    fun loadChapters() {
        if (_chapters.value != null) return
        viewModelScope.launch {
            _chapters.value = runCatching { container.detailRepo.allChapters(sid) }.getOrNull()
        }
    }

    fun start(aid: Long) = DownloadScheduler.start(container.appContext, repo, container.appScope, aid)

    fun pause(aid: Long) = DownloadScheduler.pause(container.appContext, repo, container.appScope, aid)

    fun remove(aid: Long) = DownloadScheduler.remove(container.appContext, repo, container.appScope, aid)

    /** 多选开始：名单顺序就是界面从上到下的顺序。 */
    fun startMany(aids: List<Long>) {
        if (aids.isEmpty()) return
        DownloadScheduler.startMany(container.appContext, repo, container.appScope, aids)
    }

    /** 只暂停这个合集里指定的几话 —— 不用 `pauseAll`，那个会连别的书一起停。 */
    fun pauseMany(aids: List<Long>) {
        aids.forEach { DownloadScheduler.pause(container.appContext, repo, container.appScope, it) }
    }

    fun removeMany(aids: List<Long>) {
        aids.forEach { DownloadScheduler.remove(container.appContext, repo, container.appScope, it) }
    }

    fun add(chosen: List<ChapterBrief>) {
        val title = _series.value?.title.orEmpty()
        chosen.forEach { chapter ->
            DownloadScheduler.addToQueue(
                repo = repo,
                scope = container.appScope,
                aid = chapter.id,
                title = chapterDownloadTitle(title, chapter),
                cover = chapter.cover.ifBlank { _series.value?.cover.orEmpty() },
                pageCount = chapter.pages,
                seriesId = sid,
                chapterIdx = chapter.idx,
            )
        }
    }

    companion object {
        fun factory(container: AppContainer, sid: Long): ViewModelProvider.Factory = viewModelFactory {
            initializer { SeriesDownloadsViewModel(container, sid) }
        }
    }
}

@Composable
fun SeriesDownloadsScreen(
    viewModel: SeriesDownloadsViewModel,
    imgDomains: List<String>,
    onBack: () -> Unit,
    onRead: (aid: Long) -> Unit,
    onOpenDetail: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rows by viewModel.rows.collectAsStateWithLifecycle()
    val series by viewModel.series.collectAsStateWithLifecycle()
    val chapters by viewModel.chapters.collectAsStateWithLifecycle()
    var downloading by remember { mutableStateOf(false) }
    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var pendingDelete by remember { mutableStateOf<List<DownloadEntity>?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val workMode = LocalWorkMode.current

    LaunchedEffect(downloading) { if (downloading) viewModel.loadChapters() }

    // 选中项与当前行求交：下完 / 被删掉的话会从 rows 里消失，别让选中集指向屏幕外
    LaunchedEffect(rows) {
        val ids = rows.mapTo(HashSet()) { it.aid }
        if (!ids.containsAll(selected)) selected = selected intersect ids
    }
    BackHandler(enabled = selecting) {
        selecting = false
        selected = emptySet()
    }

    val selectedRows = rows.filter { it.aid in selected }
    val allSelected = rows.isNotEmpty() && selected.size == rows.size
    val startableCount = selectedRows.count { it.status.canStart }

    // 「定位」的目标：正在下载的那一话。没有在下的就不显示按钮 —— 没有目标可跳。
    val runningRow = rows.firstOrNull { it.status == DownloadStatus.RUNNING }
    val scope = rememberCoroutineScope()

    // 浮起舱只管还没下完的话（DONE 的行没有可做的队列动作）
    val activeRows = rows.filter { it.status != DownloadStatus.DONE }
    val allRunning = activeRows.isNotEmpty() && !activeRows.any { it.status.canStart }
    val showMenu = !selecting
    LaunchedEffect(showMenu) { if (!showMenu) menuOpen = false }
    // 一开始滚就收起 —— 与下载页同一个行为
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }
            .filter { it }
            .collect { menuOpen = false }
    }

    Column(modifier.fillMaxSize()) {
        AppTopBar(
            onBack = onBack,
            title = series?.let { maskedTitle(it.title, it.aid, workMode) } ?: "合集下载",
        )

        // 同一槽位两态：平时是队列读数，多选时换成工具条 —— 两者等高（48dp + 上 8dp），
        // 换进换出时列表一个像素都不动。以前这里只在多选时**凭空多出一行**，列表会往下跳。
        if (selecting) {
            SelectionToolbar(
                selectedCount = selected.size,
                allSelected = allSelected,
                onToggleSelectAll = {
                    selected = if (allSelected) emptySet() else rows.mapTo(HashSet()) { it.aid }
                },
                onExit = {
                    selecting = false
                    selected = emptySet()
                },
                // 与下面的读数条同槽位、同高：紧贴顶栏，换进换出不跳
                flushTop = true,
            )
        } else {
            DownloadsSummaryBar(
                // 只数还没下完的：DONE 不在「队列」里
                runningCount = activeRows.count { it.status == DownloadStatus.RUNNING },
                waitingCount = activeRows.count { it.status != DownloadStatus.RUNNING },
                onGoCached = null,
                // 紧跟顶栏：去掉自带的 8dp，读数条贴住顶栏
                flushTop = true,
                onLocate = runningRow?.let { target ->
                    {
                        val index = rows.indexOfFirst { it.aid == target.aid }
                        // 瞬移：几百话的列表不做滚动动画
                        if (index >= 0) scope.launch { listState.scrollToItem(index) }
                    }
                },
            )
        }

        Box(Modifier.weight(1f)) {
            if (rows.isEmpty()) {
                EmptyBox(
                    icon = Icons.Outlined.CloudDownload,
                    title = "这个合集还没有下载",
                    description = "点右下角的加号，选「下载」挑几话。",
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = Spacing.lg, vertical = Spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    items(rows, key = { it.aid }) { row ->
                        // 每一话就是一条普通下载 —— 与下载页共用同一个行组件
                        DownloadRow(
                            item = row,
                            category = null,
                            imgDomains = imgDomains,
                            selecting = selecting,
                            selected = row.aid in selected,
                            favorite = false,
                            modifier = Modifier.animateItem(),
                            onClick = {
                                when {
                                    selecting -> selected =
                                        if (row.aid in selected) selected - row.aid
                                        else selected + row.aid

                                    row.status == DownloadStatus.DONE -> onRead(row.aid)
                                }
                            },
                            onStart = { viewModel.start(row.aid) },
                            onPause = { viewModel.pause(row.aid) },
                            onDelete = { pendingDelete = listOf(row) },
                            onRead = { onRead(row.aid) },
                        )
                    }
                }
            }

            // 与下载页**同一枚浮起舱、同一套动作**（开始 / 多选），合集页多一枚「下载」。
            // 队列为空时也保留（只剩「下载」一枚）—— 这一页的核心入口就是往队列里加话。
            if (showMenu) {
                QueueActionsMenu(
                    expanded = menuOpen,
                    onExpandedChange = { menuOpen = it },
                    allRunning = allRunning,
                    onToggleQueue = if (activeRows.isEmpty()) {
                        null
                    } else {
                        {
                            if (allRunning) {
                                viewModel.pauseMany(activeRows.filter { it.status.canPause }.map { it.aid })
                            } else {
                                viewModel.startMany(activeRows.filter { it.status.canStart }.map { it.aid })
                            }
                        }
                    },
                    onSelectMode = if (rows.isEmpty()) {
                        null
                    } else {
                        {
                            menuOpen = false
                            selecting = true
                            selected = emptySet()
                        }
                    },
                    onDownload = {
                        menuOpen = false
                        downloading = true
                    },
                    onOpenDetail = {
                        menuOpen = false
                        onOpenDetail()
                    },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(
                            end = Spacing.lg,
                            bottom = Spacing.md + LocalBottomBarOverlap.current,
                        ),
                )
            }

            if (selecting && rows.isNotEmpty()) {
                DownloadSelectionActions(
                    selectedCount = selected.size,
                    startableCount = startableCount,
                    onStart = {
                        viewModel.startMany(selectedRows.filter { it.status.canStart }.map { it.aid })
                        selecting = false
                        selected = emptySet()
                    },
                    onDelete = { pendingDelete = selectedRows },
                    modifier = Modifier.align(Alignment.BottomEnd),
                )
            }
        }
    }

    if (downloading) {
        ChapterSheet(
            mode = ChapterSheetMode.DOWNLOAD,
            sid = viewModel.sid,
            chapters = chapters,
            downloads = rows,
            currentAid = null,
            seriesTitle = series?.title.orEmpty(),
            seriesCover = series?.cover.orEmpty(),
            imgDomains = imgDomains,
            onPick = {},
            onDownload = viewModel::add,
            onDismiss = { downloading = false },
        )
    }

    pendingDelete?.let { items ->
        val single = items.singleOrNull()
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = {
                Text(
                    if (single != null) "删除${chapterLabel(single.chapterIdx)}？"
                    else "删除选中的 ${items.size} 话下载？",
                )
            },
            text = {
                Text(
                    if (single != null) {
                        "会把这一话移出下载，已下好的页图一起删掉，删了要重新下。"
                    } else {
                        "会把这几话移出下载，已下好的页图一起删掉，删了要重新下。"
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.removeMany(items.map { it.aid })
                    selected = selected - items.map { it.aid }.toSet()
                    pendingDelete = null
                }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("取消") } },
        )
    }
}
