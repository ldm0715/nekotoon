package com.nekotoon.app.ui.reader

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import com.kyant.backdrop.Backdrop
import com.nekotoon.app.data.db.DownloadEntity
import com.nekotoon.app.ui.common.AiColorIcon
import com.nekotoon.app.ui.common.AiTranslateIcon
import com.nekotoon.app.ui.common.AppSlider
import com.nekotoon.app.ui.common.DownloadToggle
import com.nekotoon.app.ui.common.FavoriteToggle
import com.nekotoon.app.ui.common.SeriesIcon
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.LocalSpeedColors
import com.nekotoon.app.ui.theme.LocalUiStyle
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.appGlass
import com.nekotoon.app.ui.theme.isClean
import com.nekotoon.app.ui.theme.isLightScheme
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * 阅读器的控制层。**上下各一条浮起胶囊**，中间留给画面。
 *
 * ## 形态
 *
 * 两条栏逐值相同：左右 [Spacing.lg]、离屏幕边 [Spacing.md]、高 [Sizes.ToolbarHeight]、
 * 圆角 [AppShapes.Sheet]、底取 M3 的 `surfaceContainerHigh`。
 *
 * ⚠️ **底色必须是 M3 主题色，不能写死暗色。** 试过一版「固定暗面 + 描边」——
 * 在纯黑阅读区上 `#1B1D22` 与黑只差一档，实际全靠那圈描边勾边，读起来是「透明的」，
 * 和 `ModalBottomSheet` 那块实体面板不像同一种语言。**不要再走那条路**，
 * 理由见 `docs/changes/reader-chrome-redesign.md` 第三节。
 *
 * ⚠️ **零 elevation**：本项目的浮起一律不加阴影，层次靠明度差（这里就是
 * 「浅色胶囊压纯黑画面」）。也**不加描边** —— M3 不给容器描边，而加了就又回到
 * 「只剩一圈线」那个观感。
 *
 * ## 哪一样放在哪儿
 *
 * 顶栏放低频动作：返回 / 自动滚动 / 收藏 / 下载。
 * 底栏只放**每次翻页都要碰**的那一样：进度条 + 页码。
 * 底栏上方另有一条次要信息行（标题 · 时间 · 电量），见 `ReaderInfoBar.kt` ——
 * 它**不画底**（只有描边的白字），所以不算第三条浮起面。
 * 阅读方式 / 高速 / 缩放 / 画面调节这些是**落盘的设置**（改一次管很久），
 * 全部收进 [ReaderSettingsSheet]，由底栏右端那枚键打开 ——
 * 把四行控件码在底栏上正是「阅读界面不透气」的来源，别搬回来。
 *
 * ## insets
 *
 * 阅读器**不挂 `pageChrome()`**（`AppNavHost` 对这条路由不加 Scaffold 内边距），
 * 系统栏由这里自己吃、而且整段是**藏起来**的（见 `ReaderImmersive`）。
 * inset 因此取 `*IgnoringVisibility` / `mandatorySystemGestures` 而不是
 * `statusBarsPadding()` / `navigationBarsPadding()` —— 后者在系统栏隐藏后归零，
 * 胶囊会钻进刘海 / 落进屏幕底缘的手势区。insets **写在胶囊外面**，
 * 这样黑底才能一直铺到屏幕边缘、胶囊浮在黑底上。
 *
 * ⚠️ 两条栏都是普通 `Row` + `Modifier.background`，**不能换成 `Surface`** ——
 * M3 的非点击 `Surface` 会挂一个空 `pointerInput`，把栏盖住的范围变成拖动死区。
 * 详见 `docs/changes/reader-chrome-and-zoom.md`。
 */
/** 两条浮起面（顶栏 / 底栏 / 亮度滑轨）共用的体色透明度。 */
internal const val CHROME_ALPHA = 0.95f

/**
 * 阅读器控制层（顶栏 / 底栏 / 亮度滑轨）的图标与文字颜色。
 *
 * 简洁档**浅色**下统一取纯黑：那几条面接近纯白，`onSurfaceVariant` 的灰压在上面发虚，
 * 真机反馈「看不清」。其余档位保持原语义 —— [muted] 取 `onSurfaceVariant`，否则取 `onSurface`。
 */
@Composable
internal fun readerChromeTint(muted: Boolean = false): Color =
    when {
        LocalUiStyle.current.isClean && isLightScheme() -> Color.Black
        muted -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onSurface
    }

/**
 * 拖动进度条时「实时跳页」的节流参数（毫秒）。
 *
 * 前沿 [SEEK_THROTTLE_MS] 压住请求速率（上限 10 次/秒），尾沿 [SEEK_SETTLE_MS] 在手指停住时
 * 补跳一次。两个都只是预览 —— 落点永远是松手那一次。详见 [ReaderBottomPanel] 的说明。
 */
private const val SEEK_THROTTLE_MS = 100L
private const val SEEK_SETTLE_MS = 120L

/**
 * 顶栏：返回 · 自动滚动 · 收藏 · 下载。
 *
 * 作品标题**不在这里**了 —— 它搬去了底栏上方那条 [ReaderInfoBar]（和时钟、电量并排）。
 * 标题原来吃 `weight(1f)`，那个位置现在让给一个 `Spacer`，四个动作键仍然靠右。
 *
 * [onLongClickFavorite] = 组织到分组。三个页面（详情 / 阅读器 / 书架）共用同一个弹层，
 * 也就是同一个 `FavoriteGroupPickerSheet`。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReaderTopBar(
    /** 合集才有：打开章节目录 */
    onOpenToc: (() -> Unit)?,
    aiState: ReaderAiState,
    onOpenAi: () -> Unit,
    favorite: Boolean,
    download: DownloadEntity?,
    pageCount: Int,
    autoScroll: Boolean,
    onBack: () -> Unit,
    onToggleAutoScroll: () -> Unit,
    onToggleFavorite: () -> Unit,
    onLongClickFavorite: () -> Unit,
    onAddDownload: () -> Unit,
    onRemoveDownload: () -> Unit,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
) {
    // ⚠️ 用普通 `Row` + `background`，**不要换成 `Surface`**。
    //
    // M3 的非点击 `Surface` 内部会挂一个空的 `pointerInput` 节点（防点击穿透），
    // 而 Compose 的命中测试**遇到顶层兄弟节点命中就停下**，不再往下面的兄弟走 ——
    // 于是这一条盖住的范围里，拖动**永远到不了**底下的 `LazyColumn`：
    // 从这一条上起手想滚页，什么都不会发生。
    //
    // 这正是项目在 `ui/common/AppTopBar.kt` 里已经踩过的坑、也已经定好的规矩：
    // 「普通 `Row` 不碰 window insets，也就没有这个问题」。
    Row(
        // ⚠️ 修饰符顺序：insets 和留白在外（黑底露出来、胶囊浮在黑上），
        // `appGlass` 在内 —— 它自带 `clip(shape).background(...)`，
        // 也就是原来那两行；玻璃开着时换成半透明底 + 高光边 + 模糊。
        //
        // ⚠️ 用 `IgnoringVisibility`，不是 `statusBarsPadding()`：阅读器整段把系统栏藏着
        // （见 `ReaderScreen` 的沉浸段），而 `IgnoringVisibility` 无视显隐、恒定报出
        // 「状态栏本该占的高度」—— 胶囊既不会钻进刘海，也不会在系统栏临时唤出时被压住或跳位。
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(
                WindowInsets.statusBarsIgnoringVisibility.union(WindowInsets.displayCutout),
            )
            .padding(start = Spacing.lg, end = Spacing.lg, top = Spacing.md)
            .height(Sizes.ToolbarHeight)
            .appGlass(
                shape = AppShapes.Sheet,
                bodyColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    .copy(alpha = CHROME_ALPHA),
                backdrop = backdrop,
            )
            .padding(horizontal = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "返回",
                tint = readerChromeTint(),
            )
        }
        // 标题腾出来的那一段。四个动作键靠右，返回键钉在左边。
        Spacer(Modifier.weight(1f))
        if (onOpenToc != null) {
            IconButton(onClick = onOpenToc) {
                Icon(SeriesIcon, contentDescription = "章节目录", tint = readerChromeTint())
            }
        }
        if (aiState.visible) {
            AiTopBarButton(aiState = aiState, onClick = onOpenAi)
        }
        AutoScrollToggle(active = autoScroll, onToggle = onToggleAutoScroll)
        FavoriteToggle(
            favorite = favorite,
            onToggle = onToggleFavorite,
            onLongClick = onLongClickFavorite,
            idleTint = readerChromeTint(muted = true),
        )
        DownloadToggle(
            download = download,
            pageCount = pageCount,
            onAdd = onAddDownload,
            onRemove = onRemoveDownload,
            idleTint = readerChromeTint(muted = true),
        )
    }
}

/**
 * 自动模式开关。
 *
 * 图标画的是**点下去会变成什么**，不是当前状态（同 `ListToolbar` 的视图切换键那一条）：
 * 关着时是 ▶（点下去开始滚），开着时是 ⏸（点下去停）。
 *
 * ⚠️ 不用 `IconButtonSurface` —— 那种是「一枚图标坐在自己的底上」（工具栏 / 浮起舱）。
 * 顶栏这一条**本身就是**浮起面，再放一枚带底的键就是一层底套一层底。
 */
@Composable
private fun AiTopBarButton(aiState: ReaderAiState, onClick: () -> Unit) {
    val active = aiState.mtrActive || aiState.colorActive
    val icon = if (aiState.hasMtr && !(aiState.colorActive && !aiState.mtrActive)) {
        AiTranslateIcon
    } else {
        AiColorIcon
    }
    val label = when {
        aiState.hasMtr && aiState.hasMcolor -> "AI 翻译与上色"
        aiState.hasMcolor -> "AI 上色"
        else -> "AI 翻译"
    }
    val dotColor = when {
        aiState.anyWorking -> LocalSpeedColors.current.medium
        aiState.anyReadyInactive -> MaterialTheme.colorScheme.primary
        else -> null
    }
    IconButton(onClick = onClick) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) MaterialTheme.colorScheme.primary else readerChromeTint(muted = true),
            )
            if (dotColor != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = Spacing.xs, y = -Spacing.xs)
                        .size(Sizes.AiStatusDot)
                        .clip(CircleShape)
                        .background(dotColor),
                )
            }
        }
    }
}

@Composable
private fun AutoScrollToggle(active: Boolean, onToggle: () -> Unit) {
    IconButton(onClick = onToggle) {
        Icon(
            imageVector = if (active) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
            contentDescription = if (active) "停止自动滚动" else "自动滚动",
            tint = if (active) MaterialTheme.colorScheme.primary
            else readerChromeTint(muted = true),
        )
    }
}

/**
 * 底栏：**一行**。进度条 · 页码 · 阅读设置。形态与 [ReaderTopBar] 逐值相同。
 *
 * 原来这里是四行（进度 / 阅读方式 / 高速 + 缩放 + 画面），约 160dp 的整块色块 ——
 * 而其中三行是**落盘的设置**，不是每次翻页要看的东西。它们搬去了 [ReaderSettingsSheet]。
 *
 * ## 滑块的「跟手」与「真跳」是两件事
 *
 * 拖动时 [scrub]（0..1 的归一化位置）**每帧更新**，滑块永远跟着手指走；
 * 列表的跳转另外走一条路，而且**节流**（见下）。
 *
 * ## 拖动中为什么可以实时跳页
 *
 * 一开始只在松手时跳，理由是「每拖过一个像素就去滚动列表，`LazyColumn` 会疯狂重排、
 * `Pager` 会不断打断动画」。那个担心有一半是对的，但解法不是不跳，而是**把跳页变成瞬移**
 * （`ReaderScreen` 里三种模式的 seek 都改成了 `scrollToItem` / `scrollToPage`）——
 * 瞬移不经过中间项，不会组合、不会发请求，重排的代价就只剩目标页那一次。
 *
 * 于是拖动时列表跟着走，手感是「滑到哪就加载哪」。节流是两层：
 * - **前沿**：[SEEK_THROTTLE_MS] 一次，保证起步立刻有反馈，同时把请求速率压到 10/s 以内；
 * - **尾沿**：手指停住不动时补跳一次（[SEEK_SETTLE_MS]），否则快速拖到最后那几十页会被
 *   前沿节流吃掉，松手前画面停在半路。
 *
 * ⚠️ 这两层都只是**预览**。真正的落点永远是松手（`onValueChangeFinished`）那一次。
 *
 * ## 进度条用的是 M3 `Slider`
 *
 * 它曾经是自绘的，理由是「`blockTouches()` 每一帧 consume 掉所有 change，
 * 破坏了 `DragGestureNode` 在 `PointerEventPass.Final` 的消费确认，拖动永远起不来」。
 * **那条理由已经作废**：`blockTouches` 在 2026-09-20（`c5e5931`）改成了**只消费 DOWN**，
 * 而那正是自绘版上线的第二天（`bb514c6`）。现在 M3 `Slider` 与旁边的 `LazyColumn`
 * 一样能拿到手势，触达区同样是 `minimumInteractiveComponentSize` 给的 48dp。
 *
 * ⚠️ 万一真机上拖不动，回退的是**这一处**（其余改动保留）：自绘版见 `git show bb514c6`。
 *
 * @param offline 本地已下载完整，完全离线在读
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReaderBottomPanel(
    pageIndex: Int,
    total: Int,
    offline: Boolean,
    onSeek: (Int) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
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

    // ⚠️ 同样用普通 `Row` + `background`，理由见 `ReaderTopBar` 上那段 ——
    // 这一条正是拇指歇着的位置，`Surface` 会把它整块变成拖动死区。
    //
    // ⚠️ 底距同顶栏那条：系统栏藏着，`navigationBarsPadding()` 会归零，胶囊就落进
    // 屏幕底缘的手势区（从胶囊上起手向上划会被系统当成回桌面）。`IgnoringVisibility`
    // 报出「导航栏本该占的高度」，再并上强制手势区兜底。
    // ⚠️ 必须 `.only(Bottom)`：`mandatorySystemGestures` 是**四条边**的并集，顶部那条
    // 是「下拉通知栏」的手势区（本机 40dp）。整圈当 padding 用会把胶囊从底部顶起一大截，
    // 上方的信息行跟着飞走、和进度条断开。
    Row(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(
                WindowInsets.navigationBarsIgnoringVisibility
                    .union(WindowInsets.mandatorySystemGestures)
                    .only(WindowInsetsSides.Bottom),
            )
            .padding(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.md)
            .height(Sizes.ToolbarHeight)
            .appGlass(
                shape = AppShapes.Sheet,
                bodyColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    .copy(alpha = CHROME_ALPHA),
                backdrop = backdrop,
            )
            .padding(horizontal = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (total > 1) {
            val sliderValue = scrub ?: (pageIndex.toFloat() / (total - 1))
            val onSliderChange: (Float) -> Unit = { fraction ->
                scrub = fraction
                val target = pageOf(fraction)
                if (target != pageIndex) {
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastSeekAt.longValue >= SEEK_THROTTLE_MS) {
                        lastSeekAt.longValue = now
                        onSeek(target)
                    }
                }
            }
            val onSliderFinish: () -> Unit = {
                scrub?.let { onSeek(pageOf(it)) }
                scrub = null
            }
            if (LocalUiStyle.current.isClean) {
                AppSlider(
                    value = sliderValue,
                    onValueChange = onSliderChange,
                    onValueChangeFinished = onSliderFinish,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = Spacing.sm),
                )
            } else {
                Slider(
                    value = sliderValue,
                    onValueChange = onSliderChange,
                    onValueChangeFinished = onSliderFinish,
                    colors = SliderDefaults.colors(
                        inactiveTrackColor = MaterialTheme.colorScheme.outlineVariant,
                    ),
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            // 只有一页，没有可拖的东西 —— 把页码顶到右边去，位置和有多页时一致。
            Spacer(Modifier.weight(1f))
        }

        Text(
            text = pageLabel(scrub, pageIndex, total, offline),
            style = MaterialTheme.typography.labelMedium,
            color = readerChromeTint(muted = true),
            maxLines = 1,
            modifier = Modifier.padding(start = Spacing.sm),
        )

        IconButton(onClick = onOpenSettings) {
            Icon(
                imageVector = Icons.Outlined.Tune,
                contentDescription = "阅读设置",
                tint = readerChromeTint(),
                modifier = Modifier.size(Sizes.IconBar),
            )
        }
    }
}

/** 拖动中报 scrub 值、其余时候报真实页码。离线时缀一个「离线」。 */
private fun pageLabel(scrub: Float?, pageIndex: Int, total: Int, offline: Boolean): String {
    val shown = (scrub?.roundToInt() ?: pageIndex).coerceIn(0, (total - 1).coerceAtLeast(0))
    val base = "${shown + 1} / $total"
    return if (offline) "$base · 离线" else base
}
