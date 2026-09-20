package com.wnacgreader.app.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wnacgreader.app.data.prefs.AlbumViewMode
import com.wnacgreader.app.ui.theme.AppShapes
import com.wnacgreader.app.ui.theme.Sizes
import com.wnacgreader.app.ui.theme.Spacing

/**
 * 工具条高度。同时也是筛选按钮触达热区的高度，见下面的说明。
 *
 * 值以 [Sizes.ToolbarHeight] 为准，这里只是别名 —— 保留这个名字是因为
 * `ui/common` 之外还有调用点（下载页 / 书架的收藏分组条）。
 */
internal val TOOLBAR_HEIGHT = Sizes.ToolbarHeight

/** 筛选按钮的**视觉**高度。比触达热区小，靠外层 48dp 撑开。值以 [Sizes.ChipHeight] 为准。 */
internal val FILTER_HEIGHT = Sizes.ChipHeight

/**
 * 筛选控件的形态。
 *
 * **存在这个开关是因为 [ListToolbar] 被四处共用**（分类 / 排行 / 搜索 / 书架），
 * 而首页 M3 改造时只允许动分类 / 排行两页 —— 搜索页与书架页要保持原样。
 * 默认值是 [Compact]，所以那两页一个字符都不用改。
 *
 * ⚠️ 两种形态的**选中色是同一个 token**（`secondaryContainer`），所以
 * 「筛选条件生效中」在全 App 仍然是同一副长相，不因这个开关而分叉。
 */
enum class FilterStyle {
    /** 自绘的紧凑胶囊 [ChipButton]。搜索页 / 书架页沿用。 */
    Compact,

    /** M3 标准 [FilterChip]。首页的分类 / 排行用。 */
    Material,
}

/**
 * 列表页顶部的工具条：**左边筛选，右边视图切换**。分类 / 排行 / 搜索 / 书架共用。
 *
 * ```
 * ┌────────────────────────────────────────────┐
 * │ [▤ 全部類型 ▾]                    [▦]      │
 * └────────────────────────────────────────────┘
 * ```
 *
 * ## 为什么权重挂在包筛选按钮的 Box 上，而不是按钮自己
 *
 * `Row` 是按顺序用**剩余宽度**测量非权重子项的。把筛选按钮直接当第一个非权重子项，
 * 一个长分类名（`categoryLabel` 能拼出「寫真& Cosplay · 雜誌&短篇」）就会先按整行宽测完，
 * 留给后面 `IconButton` 的空间被挤没 —— 而 `Modifier.size(48.dp)` 走的是
 * `constraints.constrain`，是**缩**不是溢出，切换按钮会瘪掉而不是撑出去。
 *
 * 把权重给 `Box` 之后，`IconButton` 作为非权重子项**先**按整行宽测完，永远挤不掉；
 * 筛选按钮则在剩下的宽度里自己省略号。
 *
 * ## 筛选按钮的触达热区
 *
 * 按钮视觉高度只有 [FILTER_HEIGHT]，但**不需要**自己加
 * `Modifier.minimumInteractiveComponentSize()` —— M3 的可点击 `Surface` 内部已经加了。
 * 真正要保证的是「外层 `Row` 恰好 [TOOLBAR_HEIGHT] 高」：热区扩展到 48dp 时
 * 上下各有 8dp 余量，不会和邻居的触达区叠在一起。
 *
 * ## 选中态
 *
 * [filterActive] 用 `secondaryContainer` —— 正是 `Colors.kt` 里标注
 * 「FilterChip 选中态与 NavigationBar indicator 取的就是这个」的那个 token。
 * 本组件接过的就是旧的排行 `FilterChip` 行的位置，用同一个 token
 * 才能让「筛选条件生效中」在全 App 是同一副长相。
 *
 * ⚠️ **自带左右页面边距**（[Spacing.lg]），所以父容器必须是**通栏**的 ——
 * 别再给外层加一次水平内边距，否则会叠成双倍。
 */
@Composable
fun ListToolbar(
    viewMode: AlbumViewMode,
    onViewModeChange: (AlbumViewMode) -> Unit,
    modifier: Modifier = Modifier,
    /** `null` = 这一页没有可筛的维度，只显示右边的视图切换。 */
    filterLabel: String? = null,
    /** 当前条件是否**偏离默认值**。默认值上不高亮。 */
    filterActive: Boolean = false,
    leadingIcon: ImageVector? = null,
    onFilterClick: () -> Unit = {},
    /**
     * 搜索按钮。`null` = 这一列不提供搜索（收藏列就是这样，它有分组条）。
     *
     * 位置在视图切换键**左边** —— 右边一组固定的三个：`[🔍] [☑] [▦]`。
     * 视图切换永远在最右，因为它在**所有**列表页都存在，是这一组的锚点。
     */
    onSearchClick: (() -> Unit)? = null,
    /** 多选按钮。`null` = 这一列不提供多选。 */
    onSelectClick: (() -> Unit)? = null,
    /**
     * 筛选控件的形态。默认 [FilterStyle.Compact] —— **改默认值会波及搜索页与书架页**，
     * 那两页不在本次首页改造的范围内，见 [FilterStyle] 的说明。
     */
    filterStyle: FilterStyle = FilterStyle.Compact,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(Sizes.ToolbarHeight)
            .padding(horizontal = Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (filterLabel != null) {
                when (filterStyle) {
                    FilterStyle.Compact -> ChipButton(
                        label = filterLabel,
                        selected = filterActive,
                        leadingIcon = leadingIcon,
                        showArrow = true,
                        onClick = onFilterClick,
                    )

                    FilterStyle.Material -> MaterialFilterChip(
                        label = filterLabel,
                        selected = filterActive,
                        leadingIcon = leadingIcon,
                        onClick = onFilterClick,
                    )
                }
            }
        }

        if (onSearchClick != null) {
            IconButton(onClick = onSearchClick) {
                Icon(Icons.Filled.Search, contentDescription = "搜索")
            }
        }

        if (onSelectClick != null) {
            IconButton(onClick = onSelectClick) {
                Icon(Icons.Filled.Checklist, contentDescription = "多选")
            }
        }

        // 图标显示的是**点下去会变成什么**，不是当前状态 —— 这是切换键的通行读法，
        // 所以 contentDescription 写的是动作。
        val toList = viewMode == AlbumViewMode.GRID
        IconButton(
            onClick = {
                onViewModeChange(
                    if (toList) AlbumViewMode.LIST else AlbumViewMode.GRID,
                )
            },
        ) {
            Icon(
                imageVector = if (toList) {
                    Icons.AutoMirrored.Filled.ViewList
                } else {
                    Icons.Filled.GridView
                },
                contentDescription = if (toList) "切换到列表视图" else "切换到网格视图",
            )
        }
    }
}

/**
 * M3 标准 [FilterChip] 版的筛选按钮，[FilterStyle.Material] 用。
 *
 * ## 为什么不像 [ChipButton] 那样显式钉高度
 *
 * [ChipButton] 写 `Modifier.height(Sizes.ChipHeight)` 是因为它那层自绘 `Surface`
 * 不替我们决定高度。`FilterChip` 自带 `FilterChipDefaults.Height`（32dp，与
 * [Sizes.ChipHeight] 同值）并且内部会做 `minimumInteractiveComponentSize` ——
 * 在外面再套一层 `height` 只会和那套触达区逻辑打架。工具栏「外层 `Row` 恰好
 * [TOOLBAR_HEIGHT] 高」这条约束由 [ListToolbar] 自己保证，与本组件无关。
 *
 * ## 选中色不传
 *
 * `FilterChipDefaults.filterChipColors()` 的选中容器色就是 `secondaryContainer`，
 * 与 [ChipButton] 的选中色是**同一个 token** —— 所以这两条路画出来的「筛选生效中」
 * 是同一副长相（未选中时 FilterChip 是 `outlineVariant` 描边 + 透明底，
 * 与 `ChipButton` 的 `surfaceContainerLow` 实心底不同，这是两种形态唯一可见的差别）。
 */
@Composable
private fun MaterialFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    leadingIcon: ImageVector? = null,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            // 同 `ChipButton`：**不能**给 weight —— 带权重的 Row 在宽度有界时会撑满整行，
            // 按钮就变成通栏了。非权重子项拿到的是「剩余宽度」约束，
            // maxLines = 1 + Ellipsis 已经足够让它在该缩的时候缩。
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        leadingIcon = leadingIcon?.let { icon ->
            { Icon(imageVector = icon, contentDescription = null) }
        },
        // 点开是个下拉弹层（分类选择 / 榜单选择），箭头是必要的提示。
        // 开关型的 chip（下载页那种）不要照抄这个。
        trailingIcon = {
            Icon(imageVector = Icons.Filled.KeyboardArrowDown, contentDescription = null)
        },
    )
}

/**
 * 工具条上那种胶囊小按钮：**左边筛选、下载页的「已下载 / 未下载」开关**共用。
 *
 * ## 选中色
 *
 * [selected] 用 `secondaryContainer` —— 正是 `Colors.kt` 里标注
 * 「FilterChip 选中态与 NavigationBar indicator 取的就是这个」的那个 token。
 * 本组件接过的就是旧的排行 `FilterChip` 行的位置，用同一个 token
 * 才能让「筛选条件生效中」在全 App 是同一副长相。
 *
 * ## 尾部箭头
 *
 * [showArrow] 只在**筛选**语义下为 true（点开是个下拉）。开关型的按钮——
 * 比如下载页的「已下载 / 未下载」——点了是直接切视图，没有下拉可展开，
 * 带箭头是骗人的。默认 false 就是让调用方显式选择。
 *
 * ## 触达热区
 *
 * 按钮视觉高度只有 [FILTER_HEIGHT]，但**不需要**自己加
 * `Modifier.minimumInteractiveComponentSize()` —— M3 的可点击 `Surface` 内部已经加了。
 * 真正要保证的是「外层 `Row` 恰好 [TOOLBAR_HEIGHT] 高」：热区扩展到 48dp 时
 * 上下各有 8dp 余量，不会和邻居的触达区叠在一起。
 */
@Composable
internal fun ChipButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    showArrow: Boolean = false,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(Sizes.ChipHeight),
        shape = AppShapes.Chip,
        color = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
    ) {
        // 文字颜色不写死：Surface 会把 contentColor 解析成对应的 on* 色
        // （secondaryContainer → onSecondaryContainer），从这里透下去即可。
        val tint = LocalContentColor.current

        Row(
            modifier = Modifier.fillMaxHeight().padding(horizontal = Spacing.md),
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(16.dp),
                )
            }
            // ⚠️ 这里**不能**给 weight —— 带权重的 Row 在宽度有界时会撑满整行，
            // 按钮就变成通栏了。非权重子项拿到的是「剩余宽度」约束，
            // maxLines = 1 + Ellipsis 已经足够让它在该缩的时候缩。
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (showArrow) {
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}
