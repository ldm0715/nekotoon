package com.nekotoon.app.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nekotoon.app.data.prefs.AlbumViewMode
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.appGlass
import com.nekotoon.app.ui.theme.cleanRippleConfiguration
import com.nekotoon.app.ui.theme.glassNeutralBody
import com.nekotoon.app.ui.theme.glassSolidBorder
import com.nekotoon.app.ui.theme.pressScale

/**
 * 工具条高度。同时也是筛选按钮触达热区的高度，见下面的说明。
 *
 * 值以 [Sizes.ToolbarHeight] 为准，这里只是 `ui/common` 内部几个工具条形态共用的别名
 * （[ListToolbar] / `SelectionToolbar` / `SearchBar`）。**`ui/common` 之外的件一律直接写
 * [Sizes.ToolbarHeight]** —— 下载页那条 `DownloadsSummaryBar` 就是这么写的，
 * 它和 `SelectionToolbar` 是靠「同高 56dp」这条约定对齐的，不经这个别名。
 */
internal val TOOLBAR_HEIGHT = Sizes.ToolbarHeight

/**
 * 工具条左侧的一枚取值 chip。
 *
 * **左边那一排整条都是取值控件**：chip 上永远显示一个当前取值
 * （「全部分類」「周榜」「漢化」…），点开弹层才换。所以它不存在「没选」那一态 ——
 * 「全部」本身就是被选中的取值，见类注释的「选中态与底色是两件事」。
 */
data class ToolbarFilter(
    val label: String,
    /** 是否**偏离默认值**。默认值上不高亮。 */
    val active: Boolean = false,
    val summary: List<String> = emptyList(),
    val onClick: () -> Unit,
)

/**
 * 工具条右侧**页面自己的动作键**（目前只有书架「收藏」列的 WebDAV 同步）。
 *
 * 摆在搜索键左边：右侧的顺序是「页面动作 → 搜索 → 多选 → 视图切换」，
 * 从具体到通用，视图切换仍是右端锚点。空列表时与其余动作一起撤掉（`showActions = false`）。
 */
data class ToolbarAction(
    val icon: ImageVector,
    val contentDescription: String,
    val busy: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * 列表页顶部的工具条：**左边筛选，右边视图切换**。分类 / 排行 / 搜索 / 书架共用。
 *
 * ```
 * ┌──────────────────────────────────────────────────┐
 * │ ╭──────────────╮                                 │
 * │ │ 全部類型   ▾ │            ⌕      ☑      ▦      │
 * │ ╰──────────────╯                                 │
 * └──────────────────────────────────────────────────┘
 *     32dp 取值胶囊       页面动作（可无）+ 三个 32dp 圆形实底图标键
 * ```
 *
 * **左边和右边同一档尺寸、同一种底**（`cardContainer` + `outlineVariant` 描边）——
 * 这一排整条都是「页面内的取值 / 动作控件」，没有谁该更抢眼。
 * 尺寸取我们自己的 [Sizes.ChipHeight]（32dp），不是照抄某个参照实现。
 *
 * ## 上下留白是**两边分着给的**
 *
 * 上面 8dp 在这里，下面 8dp 在列表自己的顶部内边距里（`AlbumList` / `AlbumGrid` /
 * `CachedTab` 的 `contentPadding`）。合起来是 32dp 的 chip **上下各 16dp**。
 *
 * ⚠️ 别把下面那 8dp 挪到这里来 —— 那样内容会被永久推下去 8dp 而不是可滚动的留白。
 *
 * ## 为什么权重挂在包筛选按钮的 Box 上，而不是按钮自己
 *
 * `Row` 是按顺序用**剩余宽度**测量非权重子项的。把筛选按钮直接当第一个非权重子项，
 * 一个长分类名（`categoryLabel` 能拼出「寫真& Cosplay · 雜誌&短篇」）就会先按整行宽测完，
 * 留给后面那几个图标键的空间被挤没 —— 而 `Modifier.size` 走的是
 * `constraints.constrain`，是**缩**不是溢出，切换按钮会瘪掉而不是撑出去。
 *
 * 把权重给 `Box` 之后，`IconButton` 作为非权重子项**先**按整行宽测完，永远挤不掉；
 * 筛选按钮则在剩下的宽度里自己省略号。
 *
 * 筛选按钮平分可用宽度，短标签按内容收缩。搜索页将多个条件收进同一个面板。
 *
 * ## 筛选按钮的触达热区
 *
 * **不需要**调用方再补 `Modifier.minimumInteractiveComponentSize()` ——
 * [FilterChipButton] 自己给外层 `Box` 挂了 48dp 的槽位、并把 chip 内部那个 MIS 关掉
 * （那两步的先后顺序不能反，理由见 [FilterChipButton] 的实现注释）。
 * 真正要保证的是「外层 `Row` 恰好 [TOOLBAR_HEIGHT] 高」：热区扩展到 48dp 时
 * 上下各有 8dp 余量，不会和邻居的触达区叠在一起。
 *
 * ## 选中态与底色是两件事
 *
 * **底色**恒有：这是个「取值控件」，永远在显示一个当前取值 ——「全部分类」「默认」
 * 本身就是被选中的那一个，不是「没选」。所以未选中态也是实底
 * （`cardContainer` + `outlineVariant` 描边），和同排那三个 [IconButtonSurface] 同一种。
 *
 * **高亮**只标「偏离了默认值」：[ToolbarFilter.active] 走 [FilterChip] 的默认选中容器色，
 * 也就是 `secondaryContainer` —— 正是 `Colors.kt` 里标注「FilterChip 选中态与
 * NavigationBar indicator 取的就是这个」的那个 token。用同一个 token 才能让
 * 「筛选条件生效中」在全 App 是同一副长相。
 *
 * ⚠️ **自带左右页面边距**（[Spacing.lg]），所以父容器必须是**通栏**的 ——
 * 别再给外层加一次水平内边距，否则会叠成双倍。
 *
 * ## 空列表上不摆动作
 *
 * 列表为空时调用方传 `showActions = false`，右边那三个图标键**整组撤掉** ——
 * 没有东西可搜、可选、可切视图，摆着是空承诺。做法与「下载」页一致：那边队列为空时
 * 整个浮起舱不出现（`DownloadsScreen.showMenu`）。
 *
 * ⚠️ **撤掉，不置灰。** 「动作本来能做、只是现在条件不满足」才该置灰（如多选里一个都
 * 没选时的「删除」）；这三个动作是**定义上不可能**。何况这一排整条都是玻璃面，
 * 置灰要往玻璃里再塞一个 alpha —— 体色 / 高光边 / 内外阴影三层都得跟着走，
 * 玻璃也就不是玻璃了。
 *
 * ⚠️ **只在「列表空」时传 `false`**。分类页 / 排行页那种空列表恰恰最需要
 * 左边那枚取值 chip（不换分类就永远是空的），别把这条规则套过去。
 */
@Composable
fun ListToolbar(
    viewMode: AlbumViewMode,
    onViewModeChange: (AlbumViewMode) -> Unit,
    modifier: Modifier = Modifier,
    /**
     * 左边的取值 chip。**空 = 这一页没有可筛的维度**，只显示右边的视图切换。
     *
     * 搜索页传筛选面板入口，分类页和排行页各传一枚。
     */
    filters: List<ToolbarFilter> = emptyList(),
    /**
     * 搜索按钮。`null` = 这一列不提供搜索。
     *
     * 位置在视图切换键**左边** —— 右边一组是「页面动作（[action]）+ 搜索 + 多选 + 视图切换」，
     * 视图切换永远在最右，因为它在**所有**列表页都存在，是这一组的锚点。
     */
    onSearchClick: (() -> Unit)? = null,
    /** 多选按钮。`null` = 这一列不提供多选。 */
    onSelectClick: (() -> Unit)? = null,
    /**
     * 页面自己的一个动作键，摆在搜索键左边。`null` = 没有。
     * 只在 `showActions = true` 时显示。
     */
    action: ToolbarAction? = null,
    /** 右边那三个图标键是否显示。空列表传 `false`，理由见类注释。 */
    showActions: Boolean = true,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            // 上 8：把这一排从上面那条 tab 行下面拉开一点 —— 原来它紧贴着 tab 行、
            // 却离下面内容 24dp，读起来像是挂在 tab 行上的。下面那 8dp 由列表自己的
            // `contentPadding` 出，两边拼成「chip 上下各 16dp」。
            .padding(top = Spacing.sm)
            .height(Sizes.ToolbarHeight)
            .padding(horizontal = Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (filters.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    filters.forEach { filter ->
                        // `fill = false`：短的按内容收着，长的在分到的宽度里省略号。
                        // 写成 `fill = true` 就成了两根通栏柱子（见类注释）。
                        Row(
                            modifier = Modifier.weight(1f, fill = false),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FilterChipButton(
                                label = filter.label,
                                selected = filter.active,
                                onClick = filter.onClick,
                            )
                            if (filter.summary.isNotEmpty()) {
                                FilterSummary(filter.summary, filter.onClick)
                            }
                        }
                    }
                }
            }
        }

        if (showActions && action != null) {
            IconButtonSurface(
                icon = action.icon,
                contentDescription = action.contentDescription,
                onClick = action.onClick,
                busy = action.busy,
            )
        }

        if (showActions && onSearchClick != null) {
            IconButtonSurface(
                icon = Icons.Filled.Search,
                contentDescription = "搜索",
                onClick = onSearchClick,
            )
        }

        if (showActions && onSelectClick != null) {
            IconButtonSurface(
                icon = Icons.Filled.Checklist,
                contentDescription = "多选",
                onClick = onSelectClick,
            )
        }

        // 图标显示的是**点下去会变成什么**，不是当前状态 —— 这是切换键的通行读法，
        // 所以 contentDescription 写的是动作。
        if (showActions) {
            val toList = viewMode == AlbumViewMode.GRID
            IconButtonSurface(
                icon = if (toList) Icons.AutoMirrored.Filled.ViewList else Icons.Filled.GridView,
                contentDescription = if (toList) "切换到列表视图" else "切换到网格视图",
                onClick = {
                    onViewModeChange(if (toList) AlbumViewMode.LIST else AlbumViewMode.GRID)
                },
            )
        }
    }
}

/** 保留完整条件，剩余项用数量表示。首项过长时由文本控件截断。 */
internal fun fitFilterSummary(labels: List<String>, fits: (String) -> Boolean): String {
    for (shown in labels.size downTo 1) {
        val remaining = labels.size - shown
        val suffix = if (remaining == 0) "" else "  +$remaining"
        val text = labels.take(shown).joinToString(" · ") + suffix
        if (fits(text)) return text
    }
    return if (labels.size > 1) "+${labels.size}" else labels.firstOrNull().orEmpty()
}

@Composable
private fun FilterSummary(labels: List<String>, open: () -> Unit) {
    val style = MaterialTheme.typography.labelMedium
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(
        modifier = Modifier
            .height(Sizes.ToolbarHeight)
            .clip(AppShapes.Chip)
            .clickable(onClick = open)
            .clearAndSetSemantics {
                contentDescription = labels.joinToString("，")
            }
            .padding(horizontal = Spacing.sm),
        contentAlignment = Alignment.CenterStart,
    ) {
        val width = constraints.maxWidth
        val summary = remember(labels, width, style, measurer) {
            fitFilterSummary(labels) {
                measurer.measure(AnnotatedString(it), style = style, maxLines = 1).size.width <= width
            }
        }
        Text(
            text = summary,
            style = style,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 取值胶囊：M3 [FilterChip] + 玻璃壳，**全 App 唯一一条「取值 / 筛选」控件的路径**。
 * 两处用它 —— [ListToolbar] 里那串（点开下拉弹层）与主题页的「配色风格」
 * （值直接生效，所以传 `arrow = null`）。
 *
 * ⚠️ 这里曾经有个 `ChipButton`（自绘的实心胶囊）和它并列，靠 `FilterStyle` 开关二选一。
 * 2026-09-21 统一掉了 —— 同一个「筛选」在首页是透明底 + 描边、在书架是实心白底，
 * 是两副长相。**不要再加第二条路径**：要新增用法就给这里加参数，别在页面里另画一颗。
 *
 * ## 不显式钉高度
 *
 * `FilterChip` 自带 `FilterChipDefaults.Height`（32dp，与 [Sizes.ChipHeight] 同值）
 * 并且内部会做 `minimumInteractiveComponentSize` —— 在外面再套一层 `height`
 * 只会和那套触达区逻辑打架。工具栏「外层 `Row` 恰好 [TOOLBAR_HEIGHT] 高」
 * 这条约束由 [ListToolbar] 自己保证，与本组件无关。
 *
 * ## 为什么**没有**前导图标
 *
 * 这里曾经有一个 `leadingIcon` 参数，唯一的使用者是首页「分类」页的
 * `Icons.Filled.Category`。去掉了，两个理由：
 *
 * 1. 它的尺寸是 M3 的 `FilterChipDefaults.IconSize`（**18dp**）—— 不在本项目的
 *    四档图标梯子（16 / 20 / 24 / 32）里，是这一排里唯一一个「不是我们自己的尺寸」。
 *    旁边的三个图标键收到 32dp 之后它就更显眼。
 * 2. 胶囊上的文字（「全部分類」「默认」「日榜」）本来就说明了它是什么，
 *    图标是纯装饰，而它占的正是窄屏下最紧张的那段宽度。
 *
 * ⚠️ 要加回来的话，**必须**显式传 `Modifier.size(Sizes.IconInline)`，
 * 别让 M3 的 18dp 漏进来。
 *
 * ## 两个态的底色都由玻璃那层画，但**体色只有一种**
 *
 * 这个 chip 永远在显示一个「当前取值」——「全部分類」「默认」本身就是被选中的那一个，
 * 不是「没选」。所以它两个态都有底，而玻璃模式下**两个态的体都是中性玻璃**
 * （`cardContainer`）；**选中改由一圈强调色的细边 + 标签字重表达**。
 *
 * ⚠️ 为什么选中不填强调色：体色填了色就成了「一块有色的玻璃」，玻璃质感在那一档就没了；
 * 而「把色填淡」在**浅色主题下做不到** —— 页面底是 tone 95 / 彩度 6（`remapNeutrals`
 * 钉死的），半浓度的 `secondaryContainer` 压到 45% 透明后大约是 tone 95 / 彩度 7，
 * **和页面同色，等于看不见**。所以颜色只能从「面」挪到「边」上去，那里占的面积最小。
 *
 * chip 自己**两个态都不画容器**（都传 `Color.Transparent`），否则不透明的那一层会把玻璃盖住。
 * 玻璃关着时回落到改造前的样子：未选中 `cardContainer`、选中实心 `secondaryContainer`。
 */
@Composable
internal fun FilterChipButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
    /**
     * 点开弹层的下拉箭头。**值直接生效、不弹层的**那颗（主题页的「配色风格」）传 `null`。
     */
    arrow: ImageVector? = Icons.Filled.KeyboardArrowDown,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    // 液态玻璃画在**外层这个 `Box`** 上，**不画在 `FilterChip` 的 `modifier` 上**。
    //
    // ⚠️ `FilterChip` 内部走的是 `Surface(selected =, onClick =, …)`（M3 `Chip.kt`），
    // 那个重载会自己插一个 `minimumInteractiveComponentSize()`，而它量的是
    // `max(内容, 48dp)` **并把这个撑大后的尺寸报给上层**。玻璃若挂在 chip 的 `modifier` 上
    // （即在它之外）就会量到 48dp，而 chip 自己的底色（在它之内）量到真实的 32dp ——
    // 短边小于 48dp 的面上会画出**两个同心药丸**。所以分两步：
    //   ① 把 chip 内部那个 MIS 关掉（`provides 0.dp`），它的尺寸就只剩真实值；
    //   ② 48dp 的槽位改由外层 `Box` 的 MIS 提供，而它**必须写在 provider 之外** ——
    //      写进里面会读到 0.dp 一起失效（踩过：按钮会挤成一排）。
    //
    // 形状显式取 `AppShapes.Button`（**不是** `FilterChipDefaults.shape`）：全 App 的取值胶囊
    // —— 筛选 chip、读数胶囊、搜索历史、详情页标签 —— 是同一副骨架，形状也得是同一个。
    // ⚠️ 玻璃面与 chip 容器的圆角**必须完全重合**，差一点就会在四角露出一圈边，
    // 所以下面两处只能引用同一个变量。
    val shape = AppShapes.Button
    val body = glassNeutralBody()
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .appGlass(
                shape = shape,
                bodyColor = body,
                minDimension = Sizes.ChipHeight,
            )
            // 缩放挂在玻璃**之外**，整颗药丸（含玻璃壳）一起下沉。
            .pressScale(interactionSource),
    ) {
        CompositionLocalProvider(
            LocalMinimumInteractiveComponentSize provides 0.dp,
            LocalRippleConfiguration provides cleanRippleConfiguration(),
        ) {
            val normalColor = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            val selectedColor = MaterialTheme.colorScheme.primary
            FilterChip(
                selected = selected,
                onClick = onClick,
                enabled = enabled,
                shape = shape,
                interactionSource = interactionSource,
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = Color.Transparent,
                    selectedContainerColor = Color.Transparent,
                    labelColor = normalColor,
                    selectedLabelColor = selectedColor,
                    iconColor = normalColor.copy(alpha = 0.78f),
                    selectedTrailingIconColor = selectedColor,
                ),
                border = if (selected) BorderStroke(Sizes.Stroke, selectedColor)
                else glassSolidBorder(FilterChipDefaults.filterChipBorder(enabled = enabled, selected = false)),
                label = {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) selectedColor else normalColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                // 点开是个下拉弹层（分类选择 / 榜单选择），箭头是必要的提示。
                // 值直接生效的那种（主题页的「配色风格」）不画箭头，见参数说明。
                trailingIcon = trailingIcon ?: {
                    if (arrow != null) {
                        Icon(imageVector = arrow, contentDescription = null)
                    }
                },
            )
        }
    }
}
