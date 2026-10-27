package com.nekotoon.app.ui.series

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import com.nekotoon.app.ui.common.LocalWorkMode
import com.nekotoon.app.ui.common.PillButton
import com.nekotoon.app.ui.common.RowActionButton
import com.nekotoon.app.ui.common.chapterLabel
import com.nekotoon.app.ui.common.maskedTitle
import com.nekotoon.app.ui.common.statusIcon
import com.nekotoon.app.ui.common.statusText
import com.nekotoon.app.ui.detail.chapterDownloadTitle
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
    var adding by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<DownloadEntity?>(null) }
    val workMode = LocalWorkMode.current

    LaunchedEffect(adding) { if (adding) viewModel.loadChapters() }

    Column(modifier.fillMaxSize()) {
        AppTopBar(
            onBack = onBack,
            title = series?.let { maskedTitle(it.title, it.aid, workMode) } ?: "合集下载",
            actions = {
                PillButton(text = "添加章节", onClick = { adding = true })
            },
        )
        if (rows.isEmpty()) {
            EmptyBox(
                icon = Icons.Outlined.CloudDownload,
                title = "这个合集还没有下载",
                description = "点右上角「添加章节」挑几话下载。",
                modifier = Modifier.weight(1f),
            )
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = Spacing.lg, vertical = Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                items(rows, key = { it.aid }) { row ->
                    SeriesDownloadRow(
                        item = row,
                        onRead = { onRead(row.aid) },
                        onStart = { viewModel.start(row.aid) },
                        onPause = { viewModel.pause(row.aid) },
                        onDelete = { pendingDelete = row },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
        TextButton(
            onClick = onOpenDetail,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        ) { Text("查看合集详情") }
    }

    if (adding) {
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
            onDismiss = { adding = false },
        )
    }

    pendingDelete?.let { row ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除${chapterLabel(row.chapterIdx)}？") },
            text = { Text("会把这一话移出下载，已下好的页图一起删掉，删了要重新下。") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.remove(row.aid)
                    pendingDelete = null
                }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("取消") } },
        )
    }
}

/** 一话的下载行：「第 N 话」+ 状态，行尾是阅读或开始 / 暂停，再一颗删除。 */
@Composable
private fun SeriesDownloadRow(
    item: DownloadEntity,
    onRead: () -> Unit,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val done = item.status == DownloadStatus.DONE
    val running = item.status == DownloadStatus.RUNNING || item.status == DownloadStatus.QUEUED
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = AppShapes.Card,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .then(if (done) Modifier.clickable(onClick = onRead) else Modifier)
                .padding(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Text(
                text = chapterLabel(item.chapterIdx),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = item.statusIcon(),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(end = Spacing.xs)
                        .size(Sizes.IconInline),
                )
                Text(
                    text = item.statusText(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                RowActionButton(
                    text = when {
                        done -> "阅读"
                        running -> "暂停"
                        else -> "开始"
                    },
                    onClick = when {
                        done -> onRead
                        running -> onPause
                        else -> onStart
                    },
                    modifier = Modifier.weight(1f),
                    primary = true,
                    icon = if (running) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                )
                RowActionButton(
                    text = "删除",
                    onClick = onDelete,
                    modifier = Modifier.weight(1f),
                    icon = Icons.Outlined.DeleteOutline,
                )
            }
        }
    }
}
