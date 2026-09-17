package com.wnacgreader.app.ui.shelf

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.PrimaryTabRow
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
import com.wnacgreader.app.ui.theme.Spacing

private val SHELF_TABS = listOf("收藏", "浏览记录", "缓存下载")

/**
 * 书架。
 *
 * - **收藏**：手动标记的，点卡片进详情页（这是内容管理，不是续读）
 * - **浏览记录**：读过的和看过的，点卡片**直接进阅读器**（这是「继续阅读」的主入口）
 * - **缓存下载**：下载到本机，可断网阅读
 *
 * ## 为什么有说明头，以及它为什么有独立底色
 *
 * 这是全 App 唯一一个顶部直接就是 tab 条的页面（首页有搜索栏，设置页有区块标题），
 * 从状态栏直接切到三个 tab 显得很突兀。所以补一个页面标题，
 * 外加一行说明 —— 说明写的是**三个 tab 点开行为不一样**这件事：
 * 「收藏」点开是作品详情（内容管理），「浏览记录」点开直接接着读。
 * 这个区别光看标签看不出来，比写「这里放收藏和记录」有信息量，
 * 也不会和空状态的文案重复。
 *
 * 层次靠**底色明度差**做（这套主题的分层手法，见 `Colors.kt`）：
 * 整个头部块 —— 标题、说明、tab 条 —— 坐在 `surfaceContainerLow`（卡片面）上，
 * 内容留在页面底色 `GroupedBg` 上。之前三者同底，标题、说明、tab、网格
 * 全都糊在一层平面里，读不出哪里是「页头」哪里是「内容」。
 *
 * ⚠️ `PrimaryTabRow` **必须**显式传 `containerColor` —— 它的默认值是 `surface`
 * （页面底色），不传就会在头部块中间横切出一条异色带。
 * `divider = {}` 则是去掉它默认那条通栏分割线。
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
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerLow),
        ) {
            Column(
                modifier = Modifier.padding(
                    start = Spacing.lg,
                    end = Spacing.lg,
                    top = Spacing.lg,
                    bottom = Spacing.md,
                ),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                Text("书架", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "收藏点开是作品详情，浏览记录点开直接接着读。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            PrimaryTabRow(
                selectedTabIndex = tab,
                divider = {},
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                SHELF_TABS.forEachIndexed { index, label ->
                    Tab(
                        selected = tab == index,
                        onClick = { tab = index },
                        text = { Text(label) },
                        // 同 HomeScreen：不显式传的话三个标签全是主色
                        selectedContentColor = MaterialTheme.colorScheme.primary,
                        unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // 头部块与内容区的分界。深色下 `surfaceContainerLow`(#1A1C1E) 和页面底
        // (#101112) 只差一点，光靠明度差不够，补一条细线把边界钉住。
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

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
