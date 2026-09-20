package com.wnacgreader.app.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wnacgreader.app.data.prefs.AlbumViewMode
import com.wnacgreader.app.ui.theme.Sizes
import com.wnacgreader.app.ui.theme.Spacing

/**
 * 工具条高度。同时也是筛选按钮触达热区的高度，见下面的说明。
 *
 * 值以 [Sizes.ToolbarHeight] 为准，这里只是别名 —— `ui/common` 之外的下载页仍在用这个名字。
 */
internal val TOOLBAR_HEIGHT = Sizes.ToolbarHeight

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
 * **不需要**自己加 `Modifier.minimumInteractiveComponentSize()` ——
 * M3 的 [FilterChip] 内部已经加了，它自带 `FilterChipDefaults.Height`(32dp)。
 * 真正要保证的是「外层 `Row` 恰好 [TOOLBAR_HEIGHT] 高」：热区扩展到 48dp 时
 * 上下各有 8dp 余量，不会和邻居的触达区叠在一起。
 *
 * ## 选中态
 *
 * [filterActive] 走 [FilterChip] 的默认配色，选中容器色就是 `secondaryContainer` ——
 * 正是 `Colors.kt` 里标注「FilterChip 选中态与 NavigationBar indicator 取的就是这个」
 * 的那个 token。本组件接过的就是旧的排行 `FilterChip` 行的位置，用同一个 token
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
     * 搜索按钮。`null` = 这一列不提供搜索。
     *
     * 位置在视图切换键**左边** —— 右边一组固定的三个：`[🔍] [☑] [▦]`。
     * 视图切换永远在最右，因为它在**所有**列表页都存在，是这一组的锚点。
     */
    onSearchClick: (() -> Unit)? = null,
    /** 多选按钮。`null` = 这一列不提供多选。 */
    onSelectClick: (() -> Unit)? = null,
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
                FilterChipButton(
                    label = filterLabel,
                    selected = filterActive,
                    leadingIcon = leadingIcon,
                    onClick = onFilterClick,
                )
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
 * 工具栏上的筛选按钮：M3 标准 [FilterChip]，**全 App 唯一一条筛选控件的路径**。
 *
 * ⚠️ 这里曾经有个 `ChipButton`（自绘的实心胶囊）和它并列，靠 `FilterStyle` 开关二选一。
 * 2026-09-21 统一掉了 —— 同一个「筛选」在首页是透明底 + 描边、在书架是实心白底，
 * 是两副长相。**不要再加第二条路径。**
 *
 * ## 不显式钉高度
 *
 * `FilterChip` 自带 `FilterChipDefaults.Height`（32dp，与 [Sizes.ChipHeight] 同值）
 * 并且内部会做 `minimumInteractiveComponentSize` —— 在外面再套一层 `height`
 * 只会和那套触达区逻辑打架。工具栏「外层 `Row` 恰好 [TOOLBAR_HEIGHT] 高」
 * 这条约束由 [ListToolbar] 自己保证，与本组件无关。
 *
 * ## 选中色不传
 *
 * `FilterChipDefaults.filterChipColors()` 的选中容器色就是 `secondaryContainer`
 * （全 App「筛选生效中」的统一 token），未选中则是 `outlineVariant` 描边 + 透明底。
 * 都不该改：前者保证跨页一致，后者是 M3 对「未选中的筛选项」的定义 ——
 * **未选中态本来就是中性的**，不上色不是漏了。
 */
@Composable
private fun FilterChipButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    leadingIcon: ImageVector? = null,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            // **不能**给 weight —— 带权重的 Row 在宽度有界时会撑满整行，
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
