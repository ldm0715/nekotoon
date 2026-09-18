package com.wnacgreader.app.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material3.Slider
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wnacgreader.app.data.db.DownloadEntity
import com.wnacgreader.app.data.prefs.ReaderMode
import com.wnacgreader.app.ui.common.DownloadToggle
import com.wnacgreader.app.ui.common.FavoriteToggle
import com.wnacgreader.app.ui.common.LocalWorkMode
import com.wnacgreader.app.ui.common.maskedTitle
import com.wnacgreader.app.ui.theme.Spacing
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
 * 拖动时只更新本地的 [scrub]，页码跟着手指走；**松手才 [onSeek]**。
 * 每拖过一个像素就去滚动列表的话，`LazyColumn` 会疯狂重排、`Pager` 会不断打断动画，
 * 手感是糊的。松手一次性跳过去，干净且可预期。
 *
 * 松手后 [scrub] 立刻清空、显示回权威的 [pageIndex] —— 因为 `seekTo` 已经同步写好了
 * `pageIndex`，两者不会打架，不会出现「松手瞬间页码弹回去再跳过来」。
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
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Slider(
                        value = scrub ?: pageIndex.toFloat(),
                        onValueChange = { scrub = it },
                        onValueChangeFinished = {
                            scrub?.let { onSeek(it.roundToInt().coerceIn(0, total - 1)) }
                            scrub = null
                        },
                        valueRange = 0f..(total - 1).toFloat(),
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
                                modifier = Modifier.size(SEGMENT_ICON_SIZE),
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
                                modifier = Modifier.size(SEGMENT_ICON_SIZE),
                            )
                        },
                    )
                }
                TextButton(onClick = onOpenAdjust) {
                    Icon(
                        imageVector = Icons.Outlined.Tune,
                        contentDescription = null,
                        modifier = Modifier.size(SEGMENT_ICON_SIZE),
                    )
                    Text("画面", modifier = Modifier.padding(start = Spacing.xs))
                }
            }
        }
    }
}

private val SEGMENT_ICON_SIZE = 18.dp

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
