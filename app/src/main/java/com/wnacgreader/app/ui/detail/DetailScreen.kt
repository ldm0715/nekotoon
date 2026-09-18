package com.wnacgreader.app.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wnacgreader.app.data.api.coverUrl
import com.wnacgreader.app.data.api.dto.AlbumDetail
import com.wnacgreader.app.data.db.DownloadEntity
import com.wnacgreader.app.data.db.DownloadStatus
import com.wnacgreader.app.data.prefs.WorkMode
import com.wnacgreader.app.data.repo.ReaderPage
import com.wnacgreader.app.ui.common.AlbumCover
import com.wnacgreader.app.ui.common.AppTopBar
import com.wnacgreader.app.ui.common.COVER_ASPECT
import com.wnacgreader.app.ui.common.ErrorBox
import com.wnacgreader.app.ui.common.LoadingBox
import com.wnacgreader.app.ui.common.LocalWorkMode
import com.wnacgreader.app.ui.common.PrimaryButton
import com.wnacgreader.app.ui.common.freeTextSuppressed
import com.wnacgreader.app.ui.common.maskedTitle
import com.wnacgreader.app.ui.theme.AppShapes
import com.wnacgreader.app.ui.theme.Spacing

/** 超过这个页数就先弹体积确认。495 页的样本实测约 280MB。 */
private const val BIG_ALBUM_PAGES = 200

/** 首屏封面的宽度。竖版，配合 [COVER_ASPECT] 定高。 */
private val COVER_WIDTH = 126.dp

/**
 * 作品详情页。
 *
 * ## 层级
 *
 * 一屏里只有一个第一优先级元素（作品标题，`titleLarge` 22sp）和一个主按钮
 * （开始阅读）。下载和收藏都收进顶栏右上角的小图标。
 *
 * ## 下载为什么从内容区搬走了
 *
 * 之前内容区那个 `DownloadBlock` 一个按钮扛 6 种状态文案，还带进度条和取消按钮，
 * 和「开始阅读」抢视觉权重。现在顶栏那个图标是**纯开关**（加了没有、点了就加），
 * 进度和控制全在下载页 —— 但内容区留了一行只读状态，见 `DownloadStatusRow`。
 *
 * ## 为什么不再有卡片
 *
 * 之前是**三张同权重的 20dp 圆角卡片**竖着堆（信息卡片 / 标签卡片 / 简介卡片），
 * 每张都是「圆角块 + 内边距」，看不出哪里是重点。现在首屏信息、标签、简介
 * 直接铺在页面底色上，靠字号和间距分层。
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
    /** `startPage` 为 null 表示按保存的进度继续；给了值就落到那一页（从预览缩略图进来）。 */
    onRead: (startPage: Int?) -> Unit,
    /** 点标签 = 用这个词去搜。 */
    onTagClick: (String) -> Unit,
    /** 点内容区那行下载状态 = 去下载页看进度。 */
    onOpenDownloads: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    // 大本子先问一句：495 页 ≈ 280MB，写进内部存储前该让用户知道。
    // ⚠️ 这两个 state 必须在**这一层**：触发器在顶栏的 actions 里，
    // 对话框要盖住整页，放进 DetailContent 就跨了 composition 层级。
    var confirmBig by remember { mutableStateOf(false) }
    var pendingRemove by remember { mutableStateOf<DownloadEntity?>(null) }

    Column(modifier.fillMaxSize()) {
        // 返回入口必须在**所有**状态下都在 —— 错误态的 ErrorBox 是全屏的，
        // 没有它用户只能靠系统返回手势，而这个页面本来就是从列表点进来的，
        // 用户的心理模型是「有个返回按钮」。
        // 标题不传：作品标题在内容区里已经是 titleLarge，顶栏再来一个会打架。
        AppTopBar(
            onBack = onBack,
            actions = {
                // 收藏和下载都是纯本地的，但入队要拿 title / 封面 / 页数构造记录，
                // 详情没读出来之前这些都没有，所以加载完再显示。
                val detail = state.detail
                if (detail != null) {
                    val download = state.download
                    IconButton(
                        onClick = {
                            when {
                                download == null ->
                                    if (detail.pages > BIG_ALBUM_PAGES) {
                                        confirmBig = true
                                    } else {
                                        viewModel.addToQueue()
                                    }

                                // 一个字节都还没下 —— 没什么可删的，
                                // 拿「会删掉全部页图」的破坏性弹窗吓人是不诚实的
                                download.status == DownloadStatus.PAUSED && download.doneCount == 0 ->
                                    viewModel.removeFromQueue()

                                else -> pendingRemove = download
                            }
                        },
                    ) {
                        Icon(
                            imageVector = if (download == null) {
                                Icons.Outlined.Download
                            } else {
                                Icons.Filled.DownloadDone
                            },
                            contentDescription = if (download == null) "加入下载队列" else "从下载队列移除",
                            tint = if (download == null) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                        )
                    }

                    IconButton(onClick = viewModel::toggleFavorite) {
                        Icon(
                            imageVector = if (state.favorite) {
                                Icons.Filled.Favorite
                            } else {
                                Icons.Filled.FavoriteBorder
                            },
                            contentDescription = if (state.favorite) "取消收藏" else "收藏",
                            tint = if (state.favorite) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
            },
        )

        when {
            state.error != null -> ErrorBox(state.error!!, onRetry = viewModel::load)
            state.detail == null -> LoadingBox()
            else -> DetailContent(
                detail = state.detail!!,
                imgDomains = imgDomains,
                resumePage = state.resumePage,
                download = state.download,
                previewPages = state.previewPages,
                previewError = state.previewError,
                onRetryPreview = viewModel::retryPreview,
                onOpenDownloads = onOpenDownloads,
                onRead = onRead,
                onTagClick = onTagClick,
            )
        }
    }

    if (confirmBig) {
        state.detail?.let { detail ->
            AlertDialog(
                onDismissRequest = { confirmBig = false },
                title = { Text("加入下载队列？") },
                text = {
                    Text(
                        "这本有 ${detail.pages} 页，按每页平均 0.5 MB 估算约 " +
                            "${detail.pages / 2} MB，会存进应用私有目录。",
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        confirmBig = false
                        viewModel.addToQueue()
                    }) { Text("加入队列") }
                },
                dismissButton = {
                    TextButton(onClick = { confirmBig = false }) { Text("取消") }
                },
            )
        }
    }

    // 移除是不可逆的 —— 已下好的页会一起删掉。文案按「有没有东西可删」分两种：
    // 对一个刚加入队列、一个字节都没下的本说「会删掉 N 页」是假话。
    pendingRemove?.let { item ->
        val downloaded = item.status == DownloadStatus.DONE
        AlertDialog(
            onDismissRequest = { pendingRemove = null },
            title = { Text(if (downloaded) "删除已下载的缓存？" else "从下载队列移除？") },
            text = {
                Text(
                    if (downloaded) {
                        "这本的 ${item.pageCount} 页会从本机删掉，删了要重新下。"
                    } else {
                        "已下载的 ${item.doneCount} 页缓存会一起删掉，删了要重新下。"
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.removeFromQueue()
                    pendingRemove = null
                }) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemove = null }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun DetailContent(
    detail: AlbumDetail,
    imgDomains: List<String>,
    resumePage: Int?,
    download: DownloadEntity?,
    previewPages: List<ReaderPage>,
    previewError: String?,
    onRetryPreview: () -> Unit,
    onOpenDownloads: () -> Unit,
    onRead: (startPage: Int?) -> Unit,
    onTagClick: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg),
    ) {
        // 首屏：封面 + 资料。**没有外层卡片** —— 直接铺在页面底色上
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
            AlbumCover(
                coverUrl = coverUrl(detail.cover, imgDomains),
                albumId = detail.id,
                modifier = Modifier
                    .width(COVER_WIDTH)
                    .aspectRatio(COVER_ASPECT)
                    .clip(AppShapes.Cover),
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
                )

                // 元信息逐项带标签。之前是「分类 · 页数 · 日期」点号拼一行，
                // 唯独作者写了「作者：」——同一块信息两种规矩，扫读时找不准。
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    detailMeta(detail).forEach { (label, value) ->
                        MetaRow(label = label, value = value)
                    }
                }
            }
        }

        // 一本作品 = 一个平铺的图片列表，API 没有章节概念（用 495 页样本核实过）
        PrimaryButton(
            onClick = { onRead(null) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                if (resumePage != null) {
                    "继续阅读（第 ${resumePage + 1} / ${detail.pages} 页）"
                } else {
                    "开始阅读（${detail.pages} 页）"
                },
            )
        }

        // 下载队列的状态。顶栏那个开关按设计是**纯开关、不显示进度**，
        // 但一点反馈都不给的话，用户点完「加入队列」会以为没反应 ——
        // 而加入队列本来就不会立刻开始下，更容易被当成坏了。
        // 这里点它是去下载页，不在详情页做控制。
        download?.let { DownloadStatusRow(item = it, onClick = onOpenDownloads) }

        // 简介。**排在标签与内容预览之上** —— 预览是增值信息（只有 8 张，取不到还能
        // 整块消失），让一句正文压在它下面要划过整个九宫格才看得到，不合适。
        //
        // 空串就整块不出现，和 detailMeta 的「缺项直接不出现」同一条原则：
        // 实测样本 aid=385414 就是 ""，给一块只写「暂无简介」的死块不如让它消失。
        //
        // 隐蔽模式下同样整块收起 —— 简介里常常就是标题原文，标题都遮成「作品 #id」了，
        // 底下再叉一段原文等于白遮。
        if (detail.desc.isNotBlank() && !freeTextSuppressed(LocalWorkMode.current)) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Text("简介", style = MaterialTheme.typography.titleMedium)
                Text(text = detail.desc, style = MaterialTheme.typography.bodyMedium)
            }
        }

        // tags 可能为空数组，也可能有值 —— 两种都要能正常显示，
        // 空值整块不出现那条判断在 `TagBlock` 里
        TagBlock(tags = detail.tags, onTagClick = onTagClick)

        // 内容预览。拿不到就整块不出现 —— 它是增值信息，不该在详情页上留个错误块。
        // 但**加载失败要给出重试**，静默消失会让人以为这本没有页图。
        if (previewPages.isNotEmpty()) {
            PreviewGrid(
                pages = previewPages,
                totalPages = detail.pages,
                onOpenPage = { index -> onRead(index) },
                onOpenAll = { onRead(null) },
            )
        } else if (previewError != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "内容预览没加载出来",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onRetryPreview) { Text("重试") }
            }
        }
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
private fun detailMeta(detail: AlbumDetail): List<Pair<String, String>> = buildList {
    add("类型" to detail.category.ifBlank { "未分类" })
    if (detail.pages > 0) add("页数" to "${detail.pages}P")
    if (detail.author.isNotBlank()) add("作者" to detail.author)
    if (detail.time.isNotBlank()) add("上传" to detail.time)
}

/**
 * 一行元信息：标签弱、值正常。
 *
 * 标签不设固定宽度 —— 四个标签都是两个汉字，字宽天然一致，
 * 写死 dp 宽度反而会在系统大字体下被撑破。
 */
@Composable
private fun MetaRow(label: String, value: String) {
    Row {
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
    }
}

/**
 * 内容区那行下载状态。**只读** —— 点它是去下载页，控制全在那边。
 *
 * 措辞和下载页的 `statusText()` 刻意不同：那边列表里全是下载任务，
 * 「等待下载」已经够清楚；这里用户刚点完顶栏那个图标，需要一句话确认
 * **「加进去了，但还没开始下」**，所以 `PAUSED` 要写全。
 */
@Composable
private fun DownloadStatusRow(item: DownloadEntity, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = Spacing.md, end = Spacing.sm, top = Spacing.sm, bottom = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = item.queueSummary(),
                style = MaterialTheme.typography.bodySmall,
                color = if (item.status == DownloadStatus.FAILED) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun DownloadEntity.queueSummary(): String = when (status) {
    DownloadStatus.PAUSED ->
        if (doneCount > 0) "已加入下载队列 · 等待下载（已下 $doneCount / $pageCount）" else "已加入下载队列 · 等待下载"
    DownloadStatus.QUEUED -> "已加入下载队列 · 排队中"
    DownloadStatus.RUNNING -> "正在下载 $doneCount / $pageCount"
    DownloadStatus.DONE -> "已下载 $pageCount 页 · 可离线阅读"
    DownloadStatus.FAILED -> "下载失败：${error ?: "未知原因"}"
    DownloadStatus.CANCELLED -> "已加入下载队列 · 已取消"
}
