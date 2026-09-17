package com.wnacgreader.app.ui.shelf

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wnacgreader.app.data.db.ShelfRow
import com.wnacgreader.app.data.repo.toBrief
import com.wnacgreader.app.ui.common.AlbumGrid
import com.wnacgreader.app.ui.common.EmptyBox

private val SHELF_TABS = listOf("收藏", "浏览记录", "缓存下载")

/**
 * 书架。
 *
 * - **收藏**：手动标记的，点卡片进详情页（这是内容管理，不是续读）
 * - **浏览记录**：读过的和看过的，点卡片**直接进阅读器**（这是「继续阅读」的主入口）
 * - **缓存下载**：Phase 6
 *
 * ⚠️ tab 内容必须包在 `Box(Modifier.weight(1f))` 里。`Column` 给非 weighted 子项的
 * 高度约束是「剩余高度之外的全部」，`fillMaxSize` 的列表会溢出到屏幕外。
 */
@Composable
fun ShelfScreen(
    viewModel: ShelfViewModel,
    imgDomains: List<String>,
    onOpenDetail: (Long) -> Unit,
    onContinueReading: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()

    Column(modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = tab) {
            SHELF_TABS.forEachIndexed { index, label ->
                Tab(
                    selected = tab == index,
                    onClick = { tab = index },
                    text = { Text(label) },
                )
            }
        }

        Box(Modifier.weight(1f)) {
            when (tab) {
                0 -> ShelfTab(
                    rows = favorites,
                    imgDomains = imgDomains,
                    emptyText = "还没有收藏。\n\n在作品详情页点 ♥ 就加进来了。",
                    onClick = onOpenDetail,
                )

                1 -> ShelfTab(
                    rows = history,
                    imgDomains = imgDomains,
                    emptyText = "还没有浏览记录。\n\n看过的作品会自动出现在这里。",
                    onClick = onContinueReading,
                )

                else -> DownloadTab(
                    items = downloads,
                    imgDomains = imgDomains,
                    onOpen = onContinueReading,
                    onPause = viewModel::pauseDownload,
                    onResume = viewModel::resumeDownload,
                    onCancel = viewModel::cancelDownload,
                    onDelete = viewModel::deleteDownload,
                )
            }
        }
    }
}

@Composable
private fun ShelfTab(
    rows: List<ShelfRow>,
    imgDomains: List<String>,
    emptyText: String,
    onClick: (Long) -> Unit,
) {
    if (rows.isEmpty()) {
        EmptyBox(emptyText)
        return
    }

    // AlbumGrid 只吃 AlbumBrief，进度得靠 aid 反查。建一次 map，别在每张卡片里线性扫。
    val progressByAid = remember(rows) { rows.associateBy { it.album.aid } }

    AlbumGrid(
        albums = rows.map { it.album.toBrief() },
        imgDomains = imgDomains,
        onAlbumClick = { onClick(it.id) },
        subtitleOf = { brief ->
            progressByAid[brief.id]
                ?.takeIf { it.hasProgress }
                ?.let { "读到 ${(it.pageIndex ?: 0) + 1} / ${it.pageCount ?: it.album.pages}" }
        },
    )
}
