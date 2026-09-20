package com.wnacgreader.app.ui.reader

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wnacgreader.app.data.db.DownloadEntity
import com.wnacgreader.app.data.prefs.ReaderMode
import com.wnacgreader.app.ui.common.DownloadToggle
import com.wnacgreader.app.ui.common.FavoriteToggle
import com.wnacgreader.app.ui.common.LocalWorkMode
import com.wnacgreader.app.ui.common.maskedTitle
import com.wnacgreader.app.ui.theme.Sizes
import com.wnacgreader.app.ui.theme.Spacing
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * 阅读器的控制层。**上下各一块**，中间留给画面。
 *
 * 为什么分两处而不是全堆在顶栏：手机顶栏拇指够不着，而这里每一样（翻页方式、画质、
 * 进度）都是阅读中会反复碰的。返回 / 收藏 / 下载是低频动作，留在顶栏。
 *
 * ⚠️ 阅读器的底色是纯黑，控制条用主题卡片色 —— 所以 `AppNavHost` 对阅读器这一条路由
 * **不加 Scaffold 的内边距**，由这里自己 `statusBarsPadding()` / `navigationBarsPadding()`。
 * 不这样做的话，状态栏下面会露出一条主题底色（浅色主题下就是一条白带）。
 *
 * 两块都用半透明，让画面在下面透出来一点，切换显隐时不会「啪」地整块变。
 */
private const val CHROME_ALPHA = 0.95f

/**
 * 拖动进度条时「实时跳页」的节流参数（毫秒）。
 *
 * 前沿 [SEEK_THROTTLE_MS] 压住请求速率（上限 10 次/秒），尾沿 [SEEK_SETTLE_MS] 在手指停住时
 * 补跳一次。两个都只是预览 —— 落点永远是松手那一次。详见 [ReaderBottomPanel] 的说明。
 */
private const val SEEK_THROTTLE_MS = 100L
private const val SEEK_SETTLE_MS = 120L

/** 进度条轨道的粗细与滑块半径（自绘，见 [PageProgressBar]）。 */
private val BAR_TRACK_HEIGHT = 4.dp
private val BAR_THUMB_RADIUS = 7.dp

/** 三种阅读方式的分段控件文案。顺序即展示顺序。 */
private val MODE_LABELS = listOf(
    ReaderMode.VERTICAL to "滑动",
    ReaderMode.SINGLE to "单页",
    ReaderMode.DOUBLE to "双页",
)

/**
 * 顶栏：返回 · 作品标题 · 收藏 · 下载。
 *
 * 标题是这一层唯一的「这是什么」的信息，所以给它 `weight(1f)` 吃掉剩余宽度，
 * 单行省略 —— 作品标题普遍很长，折行会把控制条撑成两行。
 *
 * ⚠️ 标题**必须过 [maskedTitle]**。工作场合模式下只糊图不糊标题等于没做：
 * 一行大字卡在顶上，比图还显眼。
 *
 * [onLongClickFavorite] = 组织到分组。三个页面（详情 / 阅读器 / 书架）共用同一个弹层，
 * 也就是同一个 `FavoriteGroupPickerSheet`。
 */
@Composable
fun ReaderTopBar(
    title: String,
    albumId: Long,
    favorite: Boolean,
    download: DownloadEntity?,
    pageCount: Int,
    onBack: () -> Unit,
    onToggleFavorite: () -> Unit,
    onLongClickFavorite: () -> Unit,
    onAddDownload: () -> Unit,
    onRemoveDownload: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // ⚠️ 用普通 `Box` + `background`，**不要换成 `Surface`**。
    //
    // M3 的非点击 `Surface` 内部会挂一个空的 `pointerInput` 节点（防点击穿透），
    // 而 Compose 的命中测试**遇到顶层兄弟节点命中就停下**，不再往下面的兄弟走 ——
    // 于是这一条盖住的范围里，拖动**永远到不了**底下的 `LazyColumn`：
    // 从这一条上起手想滚页，什么都不会发生。
    //
    // 这正是项目在 `ui/common/AppTopBar.kt` 里已经踩过的坑、也已经定好的规矩：
    // 「普通 `Row` 不碰 window insets，也就没有这个问题」。
    // 内容色不用管：`Surface` 原本因为 color 带 alpha 也解析不出 `on*`，
    // 回落的同样是 `LocalContentColor`（= 主题根那层 Surface 给的 `onBackground`）。
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = CHROME_ALPHA)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = Spacing.xs, vertical = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
            }
            Text(
                text = maskedTitle(title, albumId, LocalWorkMode.current),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(horizontal = Spacing.sm),
            )
            FavoriteToggle(
                favorite = favorite,
                onToggle = onToggleFavorite,
                onLongClick = onLongClickFavorite,
            )
            DownloadToggle(
                download = download,
                pageCount = pageCount,
                onAdd = onAddDownload,
                onRemove = onRemoveDownload,
            )
        }
    }
}

/**
 * 底部面板：进度 · 阅读方式 · 画质 · 画面调节。
 *
 * ## 滑块的「跟手」与「真跳」是两件事
 *
 * 拖动时 [scrub]（0..1 的归一化位置）**每帧更新**，进度条永远跟着手指走；
 * 列表的跳转另外走一条路，而且**节流**（见下）。
 *
 * ## 拖动中为什么可以实时跳页 ★
 *
 * 一开始只在松手时跳，理由是「每拖过一个像素就去滚动列表，`LazyColumn` 会疯狂重排、
 * `Pager` 会不断打断动画」。那个担心有一半是对的，但解法不是不跳，而是**把跳页变成瞬移**
 * （`ReaderScreen` 里三种模式的 seek 都改成了 `scrollToItem` / `scrollToPage`）——
 * 瞬移不经过中间项，不会组合、不会发请求，重排的代价就只剩目标页那一次。
 *
 * 于是现在拖动时列表跟着走，手感是「滑到哪就加载哪」。节流是两层：
 * - **前沿**：[SEEK_THROTTLE_MS] 一次，保证起步立刻有反馈，同时把请求速率压到 10/s 以内；
 * - **尾沿**：手指停住不动时补跳一次（[SEEK_SETTLE_MS]），否则快速拖到最后那几十页会被
 *   前沿节流吃掉，松手前画面停在半路。
 *
 * ⚠️ 这两层都只是**预览**。真正的落点永远是松手（`onScrubFinished`）那一次。
 *
 * ⚠️ 进度条是自绘的 [PageProgressBar]，**不是 M3 的 `Slider`** —— 为什么见那个函数的
 * KDoc，那是一段不能凭直觉推翻的结论。
 *
 * @param offline 本地已下载完整，完全离线在读
 */
@Composable
fun ReaderBottomPanel(
    pageIndex: Int,
    total: Int,
    offline: Boolean,
    mode: ReaderMode,
    highSpeed: Boolean,
    onSeek: (Int) -> Unit,
    onModeChange: (ReaderMode) -> Unit,
    onToggleHighSpeed: () -> Unit,
    onOpenAdjust: () -> Unit,
    modifier: Modifier = Modifier,
    /** 是否允许手势缩放。关掉之后 `ZoomablePage` 那一层不挂手势。 */
    zoomEnabled: Boolean = true,
    onToggleZoom: () -> Unit = {},
) {
    var scrub by remember { mutableStateOf<Float?>(null) }

    // 上次前沿跳页的时刻。写成 State 是安全的：没有任何读取方，快照系统记下这次写
    // 也不会引起任何重组；用 `remember` 是为了跨重组保活（普通 `var` 会每次归零）。
    val lastSeekAt = remember { mutableLongStateOf(0L) }

    /** 0..1 的归一化位置 → 页下标。 */
    fun pageOf(fraction: Float): Int =
        (fraction * (total - 1)).roundToInt().coerceIn(0, (total - 1).coerceAtLeast(0))

    // 尾沿补跳：手指停住时把列表补到滑块的位置。拖动结束（scrub 归 null）时自然作废。
    LaunchedEffect(scrub) {
        val value = scrub ?: return@LaunchedEffect
        delay(SEEK_SETTLE_MS)
        onSeek(pageOf(value))
    }

    // ⚠️ 同样用普通 `Column` + `background`，理由见 `ReaderTopBar` 上那段 ——
    // 这一条有两百来 dp 高，正好是拇指歇着的位置，`Surface` 会把它整块变成死区。
    // 里面那些控件（滑块 / 分段控件 / 胶囊）各自是 pointer 节点，交互不受影响。
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = CHROME_ALPHA)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = Spacing.md, vertical = Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            if (total > 1) {
                Row(
                    // ⚠️ 高度必须**写在 Row 上**，不能只写在进度条上。
                    // `Modifier.weight(1f)` 默认 `fill = true`，会把子项的十字轴尺寸钉成
                    // Row 的高度，而 Row 的高度只由非 weight 子项（右边那个 `Text`，约 17dp）
                    // 决定 —— 进度条自己写的 `.height(48.dp)` 会被 `constraints.constrain`
                    // 压回 17dp，触达区白白缩水三分之二。M3 的 `Slider` 靠
                    // `minimumInteractiveComponentSize` 绕开了这一点，自绘版没有。
                    // 高度取 Sizes.TouchTarget（48dp）：和 M3 `Slider` 的默认一致，换成自绘之后视觉不变。
                    modifier = Modifier.fillMaxWidth().height(Sizes.TouchTarget),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PageProgressBar(
                        // ⚠️ [scrub] 存的是**已经归一化的 0..1**，不能再除一次 total。
                        // 只有没在拖的时候才需要把页下标换算成比例 —— 这里两种语义只差一个
                        // 除数，写错的话跳页依然是对的（`pageOf` 那条路没毛病），
                        // 只有滑块贴在左端不动，看起来像「完全不跟手」。
                        fraction = scrub ?: (pageIndex.toFloat() / (total - 1)),
                        onScrub = { fraction ->
                            // 滑块每帧跟手，不节流。
                            scrub = fraction
                            // 实时跳页：前沿节流。尾沿由上面那个 LaunchedEffect 补。
                            val target = pageOf(fraction)
                            if (target != pageIndex) {
                                val now = SystemClock.elapsedRealtime()
                                if (now - lastSeekAt.longValue >= SEEK_THROTTLE_MS) {
                                    lastSeekAt.longValue = now
                                    onSeek(target)
                                }
                            }
                        },
                        onScrubFinished = {
                            scrub?.let { onSeek(pageOf(it)) }
                            scrub = null
                        },
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = pageLabel(scrub, pageIndex, total, offline),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier.padding(start = Spacing.sm),
                    )
                }
            } else {
                PageLabel(pageIndex, total, offline)
            }

            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                MODE_LABELS.forEachIndexed { index, (value, label) ->
                    SegmentedButton(
                        selected = mode == value,
                        onClick = { onModeChange(value) },
                        shape = SegmentedButtonDefaults.itemShape(index, MODE_LABELS.size),
                        // 等宽：三段字数一样，等宽才不会让「滑动」显得比「双页」重
                        modifier = Modifier.weight(1f),
                    ) { Text(label, maxLines = 1) }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                // 两个开关挨在一起，中间留一点间距；「画面」是**动作**不是开关，
                // 所以留在右边独立一格（用 SpaceBetween 把它们拉开）。
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    FilterChip(
                        selected = highSpeed,
                        onClick = onToggleHighSpeed,
                        label = { Text("高速") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Bolt,
                                contentDescription = null,
                                modifier = Modifier.size(Sizes.IconRow),
                            )
                        },
                    )
                    // 关掉之后这一页只剩滚动 / 翻页 —— 给「总是双指误触放大」的人一个出口。
                    // ⚠️ 状态要落盘（同「高速」），不然每次进阅读器又自己开回来。
                    FilterChip(
                        selected = zoomEnabled,
                        onClick = onToggleZoom,
                        label = { Text("缩放") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.ZoomIn,
                                contentDescription = null,
                                modifier = Modifier.size(Sizes.IconRow),
                            )
                        },
                    )
                }
                TextButton(onClick = onOpenAdjust) {
                    Icon(
                        imageVector = Icons.Outlined.Tune,
                        contentDescription = null,
                        modifier = Modifier.size(Sizes.IconRow),
                    )
                    Text("画面", modifier = Modifier.padding(start = Spacing.xs))
                }
            }
        }
    }
}

// 分段控件 / 「画面」按钮的图标取 `Sizes.IconRow`（20dp）：
// 统一图标尺寸时由 18dp 提到 20dp —— 和设置行的行首图标同一档，不再单开一档。

/**
 * 进度条。**自己接管指针，不用 M3 的 `Slider`** —— 这是被一个具体的坑逼的。
 *
 * ## 为什么不能用 `Slider` ★
 *
 * M3 1.4.0 的 `Slider` 拖动走 `Modifier.draggable`，那个节点是 `DragGestureNode`。
 * 它在**还没跨过 touch slop** 时不会立即判定，而是把决定推迟到 `PointerEventPass.Final`
 * 再确认「没有别人消费掉这次移动」，源码原话：
 *
 * > *A parent consumed in the main pass and this child can only see that consumption
 * > during the final pass.*
 *
 * 而阅读器头上压着 `AppNavHost` 的 `blockTouches()`（二级页防点穿的触摸屏障），
 * 它**每一帧都在 Main 通道 consume 掉所有 change**。于是：
 *
 * 1. Main（leaf→root）：Slider 先看到、未被消费 → 判定未过 slop → 置 `verifyConsumptionInFinalPass`；
 * 2. 同一个 Main 通道里 root 的 `blockTouches` 把 change 消费掉；
 * 3. Final（root→leaf）：Slider 看到「已被消费」→ 转入 `AwaitGesturePickup`；
 * 4. 而那个状态要求 `changes.fastAll { !it.isConsumed }` 才肯重新捡起手势 ——
 *    在每帧都消费的 `blockTouches` 面前**永远不成立**。
 *
 * 结果就是拖动永远起不来，而**点击照常**（`detectTapGestures` 没有这套判定）——
 * 这正是「进度条只能点、不能拖」。同一个 `Slider` 在「画面」弹层里能拖，
 * 是因为那是独立 Dialog 窗口、头上没有 `blockTouches`。
 *
 * 自己接管就没有这个问题：**在 `Initial` 通道就 consume，不读也不依赖任何人的消费状态**，
 * 上游做什么都影响不到这一层。顺带把触达区从「轨道那一条」放大成整个 48dp 高的条，
 * 手指落在哪儿都算。
 *
 * ⚠️ 别把它换回 `Slider`。要么先解决 `blockTouches` 与 `DragGestureNode` 的冲突
 * （那是 `tab-pager-navigation.md` 里的触摸穿透红线，动之前先看那篇）。
 */
@Composable
private fun PageProgressBar(
    /** 0..1。 */
    fraction: Float,
    /** 拖动中持续回调，参数是 0..1。 */
    onScrub: (Float) -> Unit,
    /** 松手。调用方负责落点。 */
    onScrubFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentOnScrub by rememberUpdatedState(onScrub)
    val currentOnScrubFinished by rememberUpdatedState(onScrubFinished)

    val trackColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.24f)
    val activeColor = MaterialTheme.colorScheme.primary

    Box(
        modifier = modifier
            .height(Sizes.TouchTarget)
            // `pointerInput(Unit)`：手势块只建一次，里面靠 `rememberUpdatedState` 拿最新的回调。
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(
                        requireUnconsumed = false,
                        pass = PointerEventPass.Initial,
                    )
                    down.consume()

                    // 两端各留出一个滑块半径，位置换算必须与下面绘制用的同一套。
                    val thumbPx = BAR_THUMB_RADIUS.toPx()
                    val startX = thumbPx
                    val travel = (size.width - thumbPx * 2f).coerceAtLeast(1f)
                    fun report(x: Float) {
                        currentOnScrub(((x - startX) / travel).coerceIn(0f, 1f))
                    }

                    // 按下即响应 —— 进度条本来就该「点到哪跳到哪」，不需要等 slop。
                    report(down.position.x)
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        if (change.position != change.previousPosition) {
                            change.consume()
                            report(change.position.x)
                        }
                    }
                    currentOnScrubFinished()
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val centerY = size.height / 2f
            val trackHeight = BAR_TRACK_HEIGHT.toPx()
            val thumbPx = BAR_THUMB_RADIUS.toPx()
            val startX = thumbPx
            val travel = (size.width - thumbPx * 2f).coerceAtLeast(1f)
            val top = centerY - trackHeight / 2f
            val radius = CornerRadius(trackHeight / 2f)

            drawRoundRect(
                color = trackColor,
                topLeft = Offset(startX, top),
                size = Size(travel, trackHeight),
                cornerRadius = radius,
            )
            drawRoundRect(
                color = activeColor,
                topLeft = Offset(startX, top),
                size = Size(travel * fraction, trackHeight),
                cornerRadius = radius,
            )
            drawCircle(
                color = activeColor,
                radius = thumbPx,
                center = Offset(startX + travel * fraction, centerY),
            )
        }
    }
}

@Composable
private fun PageLabel(pageIndex: Int, total: Int, offline: Boolean) {
    Text(
        text = pageLabel(null, pageIndex, total, offline),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** 拖动中报 scrub 值、其余时候报真实页码。离线时缀一个「离线」。 */
private fun pageLabel(scrub: Float?, pageIndex: Int, total: Int, offline: Boolean): String {
    val shown = (scrub?.roundToInt() ?: pageIndex).coerceIn(0, (total - 1).coerceAtLeast(0))
    val base = "${shown + 1} / $total"
    return if (offline) "$base · 离线" else base
}
