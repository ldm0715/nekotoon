package com.nekotoon.app.ui.series

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.nekotoon.app.data.api.coverUrl
import com.nekotoon.app.data.api.dto.ChapterBrief
import com.nekotoon.app.data.db.DownloadEntity
import com.nekotoon.app.data.db.DownloadStatus
import com.nekotoon.app.data.db.DownloadVersion
import com.nekotoon.app.ui.common.DownloadVersionSheet
import com.nekotoon.app.ui.common.downloadSource
import com.nekotoon.app.ui.common.AiInlineBadges
import com.nekotoon.app.ui.common.colorStyleSummary
import com.nekotoon.app.ui.common.AlbumCover
import com.nekotoon.app.ui.common.GroupScroll
import com.nekotoon.app.ui.common.GroupSheetActions
import com.nekotoon.app.ui.common.GroupSheetBody
import com.nekotoon.app.ui.common.GroupSheetDivider
import com.nekotoon.app.ui.common.GroupSheetEmpty
import com.nekotoon.app.ui.common.ImmersiveDialogWindow
import com.nekotoon.app.ui.common.LoadingBox
import com.nekotoon.app.ui.common.LocalWorkMode
import com.nekotoon.app.ui.common.PillButton
import com.nekotoon.app.ui.common.chapterLabel
import com.nekotoon.app.ui.common.chapterSubtitles
import com.nekotoon.app.ui.common.maskedTitle
import com.nekotoon.app.ui.reader.chapterGapLabel
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.cardContainer

/** 章节目录的两种用法。 */
enum class ChapterSheetMode {
    /** 点一话就打开它（详情页「全部」、阅读器「目录」） */
    PICK,

    /** 多选加入下载 */
    DOWNLOAD,
}

/** 下载模式里已缓存 / 队列中的行不可再选，透明度同设置页禁用文字。 */
private const val DISABLED_ALPHA = 0.38f

/**
 * 章节目录的视图记忆：正序 / 倒序、列表 / 格子、各自滚到哪。**一个合集一份**，
 * 详情页、阅读器、合集下载页打开的目录共用 —— 关掉再开、切话之后再开都停在原处。
 *
 * 只在内存里记（同 `SeriesSession`）：进程被杀就回到默认，不值得为它写盘。
 * 滚动位置按视图分开存，列表和格子的像素偏移不能互换。
 */
private data class SheetMemory(
    val desc: Boolean = false,
    val grid: Boolean = false,
    val listScroll: Int = 0,
    val gridScroll: Int = 0,
)

private object ChapterSheetMemory {
    private val bySeries = HashMap<Long, SheetMemory>()

    @Synchronized
    fun of(sid: Long): SheetMemory = bySeries[sid] ?: SheetMemory()

    @Synchronized
    fun put(sid: Long, memory: SheetMemory) {
        bySeries[sid] = memory
    }
}

/**
 * 合集的章节目录。零件与书架那两个弹层同一套（`GroupSheetParts`），
 * 列表不用 `LazyColumn`（弹层给的是无限高约束），由 `GroupScroll` 限高。
 *
 * @param chapters 正序全部章节；`null` = 还在拉
 * @param downloads 这个合集已有的下载行，按章节 aid 标状态
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChapterSheet(
    mode: ChapterSheetMode,
    /** 所属合集。视图记忆按它存，见 [ChapterSheetMemory] */
    sid: Long,
    chapters: List<ChapterBrief>?,
    downloads: List<DownloadEntity>,
    currentAid: Long?,
    /** 合集标题：章节标题以它开头时去掉，只留每一话自己的副标题 */
    seriesTitle: String,
    /** 合集封面（原始 URL），章节没封面时缩略图用它 */
    seriesCover: String,
    imgDomains: List<String>,
    onPick: (ChapterBrief) -> Unit,
    onDownload: (List<ChapterBrief>, DownloadVersion) -> Unit,
    onDismiss: () -> Unit,
    /** 当前传入的 [chapters] 仅包含本机已缓存章节 */
    localOnly: Boolean = false,
    /** 合集已知总话数（用于展示「已缓存 X/N 话」） */
    totalChapters: Int = 0,
    /** 正在后台拉取全集目录 */
    refreshing: Boolean = false,
    /** 本地模式时允许用户手动尝试加载全集 */
    onRefreshRemote: (() -> Unit)? = null,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val saved = remember(sid) { ChapterSheetMemory.of(sid) }
    var desc by remember(sid) { mutableStateOf(saved.desc) }
    // 格子视图：一话一格只写序号，几百话也能一屏扫完
    var grid by remember(sid) { mutableStateOf(saved.grid) }
    // 全集模式下可按「仅已缓存」过滤，便于在长连载里快速定位分散下载的章节
    var filterCached by remember(sid, localOnly) { mutableStateOf(false) }
    // 两个视图各有一份滚动，切过去时各自回到上次的位置
    val listScroll = rememberScrollState(saved.listScroll)
    val gridScroll = rememberScrollState(saved.gridScroll)
    // 弹层离开组合（关掉 / 选了一话）时记下来。下载模式的勾选不记 —— 那是一次性操作
    DisposableEffect(sid) {
        onDispose {
            ChapterSheetMemory.put(
                sid,
                SheetMemory(desc, grid, listScroll.value, gridScroll.value),
            )
        }
    }
    var picked by remember(sid) { mutableStateOf(emptySet<Long>()) }
    var chooseVersion by remember(sid) { mutableStateOf(false) }
    val statusOf = remember(downloads) { downloads.associateBy({ it.aid }, { it.status }) }
    val workMode = LocalWorkMode.current

    val rawChapters = chapters.orEmpty()
    val cachedCount = remember(rawChapters, statusOf) {
        rawChapters.count { statusOf[it.id] == DownloadStatus.DONE }
    }
    val canFilterCached = mode == ChapterSheetMode.PICK && !localOnly && cachedCount > 0 && cachedCount < rawChapters.size
    val showingCachedOnly = localOnly || (canFilterCached && filterCached)
    val filtered = remember(rawChapters, filterCached, canFilterCached, statusOf) {
        if (canFilterCached && filterCached) {
            rawChapters.filter { statusOf[it.id] == DownloadStatus.DONE }
        } else {
            rawChapters
        }
    }
    val list = remember(filtered, desc) { if (desc) filtered.reversed() else filtered }
    val selectable = list.filter { statusOf[it.id] == null }
    // 只留每一话自己的那部分标题；去不掉就保留原样（见 `chapterSubtitles`）
    val subtitles = remember(chapters, seriesTitle) {
        chapterSubtitles(chapters.orEmpty().associate { it.id to it.title }, seriesTitle)
    }

    val chosen = rawChapters.filter { it.id in picked && statusOf[it.id] == null }
    if (chooseVersion && chosen.isNotEmpty()) {
        DownloadVersionSheet(
            sources = chosen.map { it.downloadSource() },
            onConfirm = { version ->
                onDownload(chosen, version)
                onDismiss()
            },
            onDismiss = { chooseVersion = false },
        )
        return
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        // 阅读器里开目录时系统栏是藏着的，弹层有自己的 window，得再藏一次
        ImmersiveDialogWindow()
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Text(
                    text = when {
                        mode == ChapterSheetMode.DOWNLOAD -> "下载章节"
                        chapters == null -> "全部章节"
                        localOnly && totalChapters > 0 -> "已下载章节（${chapters.size}/$totalChapters）"
                        localOnly -> "已下载章节（${chapters.size}）"
                        showingCachedOnly -> "已下载章节（${filtered.size}/${chapters.size}）"
                        chapters.isEmpty() -> "全部章节"
                        else -> "全部章节（${chapters.size}）"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (mode == ChapterSheetMode.DOWNLOAD && selectable.isNotEmpty()) {
                    val all = picked.size == selectable.size
                    PillButton(
                        text = if (all) "全不选" else "全选",
                        onClick = { picked = if (all) emptySet() else selectable.mapTo(HashSet()) { it.id } },
                        height = Sizes.ChipSmall,
                    )
                }
                PillButton(
                    text = if (desc) "倒序" else "正序",
                    onClick = { desc = !desc },
                    icon = Icons.Filled.SwapVert,
                    height = Sizes.ChipSmall,
                )
                // 图标画的是点下去会变成什么（同列表工具条的视图切换键）
                PillButton(
                    text = if (grid) "列表" else "格子",
                    onClick = { grid = !grid },
                    icon = if (grid) Icons.AutoMirrored.Filled.ViewList else Icons.Filled.GridView,
                    height = Sizes.ChipSmall,
                )
            }
            if (localOnly || canFilterCached) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    Text(
                        text = when {
                            localOnly && refreshing -> "正在尝试加载全部章节…"
                            localOnly -> "仅显示本机已下载章节"
                            filterCached -> "已筛选本机已下载的 $cachedCount 话"
                            else -> "本机已下载 $cachedCount 话"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (localOnly && onRefreshRemote != null) {
                        PillButton(
                            text = if (refreshing) "加载中" else "加载全部",
                            onClick = onRefreshRemote,
                            enabled = !refreshing,
                            icon = Icons.Filled.Refresh,
                            height = Sizes.ChipSmall,
                        )
                    } else if (canFilterCached) {
                        PillButton(
                            text = if (filterCached) "显示全部" else "仅看已下载",
                            onClick = { filterCached = !filterCached },
                            icon = Icons.Filled.DownloadDone,
                            height = Sizes.ChipSmall,
                        )
                    }
                }
            } else {
                Spacer(Modifier.height(Spacing.xs))
            }
            GroupSheetDivider()

            GroupSheetBody {
                when {
                    // ⚠️ 必须给定高：`LoadingBox` 是 `fillMaxSize`，只给下限会在弹层里撑满整屏，
                    // 数据回来再缩回去（读起来是「先飞满全屏才正常」）
                    chapters == null -> LoadingBox(Modifier.height(Sizes.EmptyArtwork * 2))
                    chapters.isEmpty() -> GroupSheetEmpty(
                        if (localOnly) "本机还没有已下载章节" else "这个合集还没有章节",
                    )
                    // ⚠️ 按视图换一个 `ScrollState`：格子与列表的内容高度差几倍，共用一份会落到错的位置
                    else -> GroupScroll(state = if (grid) gridScroll else listScroll) {
                        val onRowClick: (ChapterBrief) -> Unit = { chapter ->
                            if (mode == ChapterSheetMode.PICK) {
                                onPick(chapter)
                                onDismiss()
                            } else {
                                picked = if (chapter.id in picked) picked - chapter.id else picked + chapter.id
                            }
                        }
                        if (grid) {
                            ChapterGrid(
                                chapters = list,
                                currentAid = currentAid,
                                picked = picked.takeIf { mode == ChapterSheetMode.DOWNLOAD },
                                statusOf = statusOf,
                                onClick = onRowClick,
                            )
                        } else {
                            // 行直接铺在弹层底上、不套卡片：缩略图本身就是每一行的边界
                            Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                                list.forEachIndexed { index, chapter ->
                                    if (showingCachedOnly && index > 0) {
                                        val gap = chapterGapLabel(list[index - 1].idx, chapter.idx)
                                        if (gap != null) {
                                            ChapterGapSeparator(gap)
                                        }
                                    }
                                    val status = statusOf[chapter.id]
                                    ChapterRow(
                                        chapter = chapter,
                                        // 工作场合模式下 `maskedTitle` 给的是「作品 #id」，那时不显示副标题
                                        title = if (maskedTitle(chapter.title, chapter.id, workMode) == chapter.title) {
                                            subtitles[chapter.id].orEmpty()
                                        } else {
                                            ""
                                        },
                                        // 章节没封面就用合集封面兜底
                                        coverUrl = coverUrl(chapter.cover.ifBlank { seriesCover }, imgDomains),
                                        status = status,
                                        current = chapter.id == currentAid,
                                        checked = when (mode) {
                                            ChapterSheetMode.PICK -> null
                                            ChapterSheetMode.DOWNLOAD -> chapter.id in picked
                                        },
                                        enabled = mode == ChapterSheetMode.PICK || status == null,
                                        onClick = { onRowClick(chapter) },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (mode == ChapterSheetMode.DOWNLOAD) {
                GroupSheetActions(
                    onCancel = onDismiss,
                    onConfirm = { chooseVersion = true },
                    confirmEnabled = chosen.isNotEmpty(),
                    confirmText = if (chosen.isEmpty()) "选择版本" else "选择版本 (${chosen.size})",
                )
            }
        }
    }
}

/** 当前在读那一话的缩略图压一层黑，读起来是「这一话已经打开着」 */
private const val CURRENT_DIM_ALPHA = 0.35f

/**
 * 一话，版式照参考截图：左边缩略图，右边上面是「第 N 话 标题」、底边贴着「时间 · NP」。
 * 当前在读那一话：标题转主色、行尾一枚定位图标、缩略图压一层黑。
 *
 * 标题**照样显示**：同一合集里每一话的标题可能完全不同（不只是序号），
 * 只给「第 N 话」会让人认不出要找的那一话。最多两行，靠省略号控制高度。
 *
 * 缩略图保持 3:4 竖图：本站封面都是竖的，参考截图那种横图裁出来只剩中间一截。
 */
@Composable
private fun ChapterRow(
    chapter: ChapterBrief,
    title: String,
    coverUrl: String?,
    status: DownloadStatus?,
    current: Boolean,
    /** 多选态的勾选；`null` = 单选模式 */
    checked: Boolean?,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val thumbHeight = Sizes.ChapterThumbWidth / Sizes.CoverAspect
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AppShapes.Chip)
            .clickable(enabled = enabled, onClick = onClick)
            .alpha(if (enabled) 1f else DISABLED_ALPHA),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        if (checked != null) Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Box(
            modifier = Modifier
                .width(Sizes.ChapterThumbWidth)
                .height(thumbHeight)
                .clip(AppShapes.Cover),
        ) {
            AlbumCover(
                coverUrl = coverUrl,
                albumId = chapter.id,
                iconSize = Sizes.IconRow,
                badgeSize = Sizes.BadgeList,
                // 目录（单选）也标已缓存：右下角那枚 ⬇✓，和所有封面同一套语言。
                // 下载模式里队列状态由行尾图标交代，这里不重复画。
                cached = checked == null && status == DownloadStatus.DONE,
                modifier = Modifier.fillMaxSize(),
            )
            if (current) {
                Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = CURRENT_DIM_ALPHA)))
            }
        }
        // 与缩略图等高，标题顶对齐、元信息贴底
        Column(
            modifier = Modifier
                .weight(1f)
                .height(thumbHeight)
                .padding(vertical = Spacing.xs),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = listOf(chapterLabel(chapter.idx), title).filter { it.isNotBlank() }.joinToString("  "),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = listOfNotNull(
                chapter.time.takeIf { it.isNotBlank() },
                chapter.pages.takeIf { it > 0 }?.let { "${it}P" },
            )
            if (meta.isNotEmpty() || chapter.has_mtr || chapter.has_mcolor) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (meta.isNotEmpty()) {
                        Text(
                            text = meta.joinToString("   "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    if (chapter.has_mtr || chapter.has_mcolor || chapter.mcolor_styles.isNotEmpty()) {
                        AiInlineBadges(
                            hasMtr = chapter.has_mtr,
                            hasMcolor = chapter.has_mcolor || chapter.mcolor_styles.isNotEmpty(),
                            mcolorStyle = colorStyleSummary(chapter.mcolor_styles, chapter.mcolor_style),
                            showStyle = chapter.mcolor_styles.isNotEmpty() || chapter.mcolor_style.isNotBlank(),
                        )
                    }
                }
            }
        }
        // 目录（单选）行尾只标当前话；已缓存标在封面右下角。下载模式里行尾标队列状态。
        when {
            checked == null -> if (current) RowIcon(Icons.Filled.Place, "正在读", MaterialTheme.colorScheme.primary)
            status == DownloadStatus.DONE -> RowIcon(Icons.Filled.DownloadDone, "已下载")
            status != null -> RowIcon(Icons.Filled.Download, "在下载队列里")
        }
    }
}

/** 格子视图的列数，同参考截图 */
private const val GRID_COLUMNS = 4

/**
 * 格子视图：一话一格，只写话序。当前话 / 选中的格子换强调色描边与文字；
 * 下载模式里已缓存 / 队列中的格子置灰不可选。
 *
 * 手搭 `Row` 而不是 `LazyVerticalGrid`：外层是 `GroupScroll`（`verticalScroll`），
 * 懒网格拿到无限高约束会崩，理由同列表那一支。
 */
@Composable
private fun ChapterGrid(
    chapters: List<ChapterBrief>,
    currentAid: Long?,
    /** 下载模式的勾选集；`null` = 单选模式 */
    picked: Set<Long>?,
    statusOf: Map<Long, DownloadStatus>,
    onClick: (ChapterBrief) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        chapters.chunked(GRID_COLUMNS).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                row.forEach { chapter ->
                    val enabled = picked == null || statusOf[chapter.id] == null
                    val on = if (picked == null) chapter.id == currentAid else chapter.id in picked
                    ChapterCell(
                        chapter = chapter,
                        on = on,
                        enabled = enabled,
                        cached = statusOf[chapter.id] == DownloadStatus.DONE,
                        onClick = { onClick(chapter) },
                        modifier = Modifier.weight(1f),
                    )
                }
                // 末行补空位，格子才不会被拉宽
                repeat(GRID_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun ChapterCell(
    chapter: ChapterBrief,
    on: Boolean,
    enabled: Boolean,
    /** 已下完这一话。画在右上角，序号仍居中。 */
    cached: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = MaterialTheme.colorScheme.primary
    Surface(
        modifier = modifier
            .height(Sizes.ChipHeight + Spacing.sm)
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .clip(AppShapes.Chip)
            .clickable(enabled = enabled, onClick = onClick),
        shape = AppShapes.Chip,
        color = if (on) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.cardContainer,
        border = BorderStroke(Sizes.Stroke, if (on) accent else MaterialTheme.colorScheme.outlineVariant),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                // 话序缺失时退回标题，再缺就写「章节」
                text = chapter.idx.takeIf { it > 0 }?.toString() ?: chapterLabel(chapter.idx),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                color = if (on) accent else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            if (cached) {
                Icon(
                    imageVector = Icons.Filled.DownloadDone,
                    contentDescription = "已下载",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(Spacing.xs)
                        .size(Sizes.IconInline),
                )
            }
        }
    }
}

@Composable
private fun ChapterGapSeparator(label: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Box(
            Modifier
                .weight(1f)
                .height(Spacing.divider)
                .background(MaterialTheme.colorScheme.outlineVariant),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        Box(
            Modifier
                .weight(1f)
                .height(Spacing.divider)
                .background(MaterialTheme.colorScheme.outlineVariant),
        )
    }
}

@Composable
private fun RowIcon(
    icon: ImageVector,
    description: String,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Icon(
        imageVector = icon,
        contentDescription = description,
        tint = tint,
        modifier = Modifier
            .padding(start = Spacing.md)
            .size(Sizes.IconRow),
    )
}
