package com.wnacgreader.app.ui.shelf

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.ManageSearch
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.wnacgreader.app.data.prefs.AlbumViewMode
import com.wnacgreader.app.data.repo.FavoriteGroupItem
import com.wnacgreader.app.ui.common.FILTER_HEIGHT
import com.wnacgreader.app.ui.common.TOOLBAR_HEIGHT
import com.wnacgreader.app.ui.common.isolateHorizontalScroll
import com.wnacgreader.app.ui.theme.AppShapes
import com.wnacgreader.app.ui.theme.Sizes
import com.wnacgreader.app.ui.theme.Spacing

/**
 * 书架「收藏」tab 顶部**常驻**的分组条。
 *
 * ```
 * ┌──────────────────────────────────────────────┐
 * │ [默认 12] [本子 5] [待读 3] … ＞  ⌕ 🔍 ☑ ▦  │
 * └──────────────────────────────────────────────┘
 * ```
 *
 * ⚠️ 右边固定四个图标就是 192dp，留给胶囊的只剩 200dp 出头（约两个）。
 * 钉住之后胶囊数量由用户自己控制，加上自动滚动，够用；真机上觉得挤的话，
 * 备选是把 `⌕` 做成条尾跟着内容滚的「⋯ 全部」胶囊。
 *
 * ## 为什么常驻，而不是收进弹层
 *
 * 换分组是这个页面最高频的动作。收进弹层意味着每次都要「点开 → 找 → 点 → 弹层关闭」
 * 四步，还得先接受一次全屏遮罩。摊在顶上是一步，而且**当前在哪个分组一直看得见**。
 *
 * ## 条上只放**钉住**的分组 ★
 *
 * 横向滚动是 O(n) 的，几十个分组靠滚是找不到的。现在的分工是：
 *
 * - **常驻条**：只显示**钉住的**那些（外加合成的「默认」），在常用的三五个之间快切
 * - **弹层**（右边那个 `⌕`）：全部分组 + 打字定位，顺带承担钉住 / 新建 / 重命名 / 删除
 *
 * 所以「分组太多」不再靠滚，而是**用户自己决定哪几个值得占位置**。
 * 新建的分组默认钉住（见 `FavoriteGroupEntity.pinned`）—— 建完就凭空消失更难理解。
 *
 * ⚠️ **当前选中的分组即使没钉住也要显示。** 在弹层里选了一个没钉住的分组之后，
 * 条上如果没有它，就没有任何胶囊是高亮的 —— 用户会以为自己停在「默认」上，
 * 而列表其实是筛过的。所以可见列表 = `默认` + 钉住的 + **当前选中项**。
 *
 * 另外，条会**自动滚到当前选中的分组**上（见下面的 `LaunchedEffect`），
 * 从弹层里选完回来，条上停在的位置本身就是上下文。
 *
 * ## 顺序按创建时间，不按使用频率
 *
 * 「最近用过的排前面」看起来更贴心，但会让胶囊**每次切换都重排** ——
 * 手指刚记住的位置下一次就变了。稳定顺序配自动滚动更可靠。
 *
 * ## 长按 = 重命名 / 删除
 *
 * 照 `SearchHistoryBlock`「点重搜、长按删单条」的惯例。管理是低频动作，
 * 不值得在条上多占一块固定宽度；而点错了的代价很小（只是换个分组）。
 */
@Composable
fun FavoriteGroupBar(
    groups: List<FavoriteGroupItem>,
    selectedId: Long?,
    viewMode: AlbumViewMode,
    onSelect: (Long?) -> Unit,
    onOpenSheet: () -> Unit,
    onRename: (FavoriteGroupItem) -> Unit,
    onDelete: (FavoriteGroupItem) -> Unit,
    onViewModeChange: (AlbumViewMode) -> Unit,
    modifier: Modifier = Modifier,
    /** 搜索作品标题。和 `⌕`（搜分组名）是两件事。 */
    onSearchClick: (() -> Unit)? = null,
    /** 多选。作用范围仅限当前分组。 */
    onSelectClick: (() -> Unit)? = null,
) {
    val listState = rememberLazyListState()

    // 条上只放钉住的 + 当前选中项（理由见文件头）。
    // 「默认」恒在：它是「全部收藏」，去掉就没地方退回全量了。
    val visible = remember(groups, selectedId) {
        groups.filter { it.id == null || it.pinned || it.id == selectedId }
    }

    // 选中项自动滚进视野。key 只挂 selectedId —— 挂上 groups 的话，
    // 建一个新分组就会把条拽走一次。
    LaunchedEffect(selectedId, visible) {
        val index = visible.indexOfFirst { it.id == selectedId }
        if (index >= 0) listState.animateScrollToItem(index)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(TOOLBAR_HEIGHT)
            // ⚠️ 这一条不能省。外层书架 pager 现在**可滑**，而底下那条 LazyRow 是横向
            // 可滚的 —— 默认的嵌套滚动会在胶囊滚到头之后把用剩的位移交给 pager，
            // 表现就是「滚到最后一条，页面自己翻到了下一个 tab」。
            // 挂上它之后，手指落在这一条上**只滚分组**，横向手势不外泄。
            .isolateHorizontalScroll(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LazyRow(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxHeight().padding(start = Spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            items(visible, key = { it.id ?: DEFAULT_KEY }) { item ->
                Box {
                    var menuOpen by remember { mutableStateOf(false) }

                    GroupFilterChip(
                        label = item.name,
                        count = item.count,
                        selected = item.id == selectedId,
                        onClick = { onSelect(item.id) },
                        // 「默认」没有可管理的东西，长按不弹菜单
                        onLongClick = if (item.id == null) null else ({ menuOpen = true }),
                    )

                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                        // 胶囊只有 32dp 高，菜单默认从锚点左上角展开会盖住手指
                        offset = DpOffset(0.dp, -Spacing.sm),
                    ) {
                        DropdownMenuItem(
                            text = { Text("重命名") },
                            onClick = {
                                menuOpen = false
                                onRename(item)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("删除") },
                            onClick = {
                                menuOpen = false
                                onDelete(item)
                            },
                            colors = MenuDefaults.itemColors(
                                textColor = MaterialTheme.colorScheme.error,
                            ),
                        )
                    }
                }
            }
        }

        // ⌕ 在**最右**、紧挨视图切换键。
        //
        // 它在行首时占的是固定宽度，而且把胶囊整体右推；挪到右边之后，
        // 「左边是内容、右边是操作」这条和 `ListToolbar` 一致了。
        IconButton(onClick = onOpenSheet) {
            Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = "搜索 / 管理分组",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (onSearchClick != null) {
            IconButton(onClick = onSearchClick) {
                Icon(Icons.Filled.ManageSearch, contentDescription = "搜索作品")
            }
        }

        if (onSelectClick != null) {
            IconButton(onClick = onSelectClick) {
                Icon(Icons.Filled.Checklist, contentDescription = "多选")
            }
        }

        // 图标显示的是**点下去会变成什么**，不是当前状态 —— 同 `ListToolbar`
        val toList = viewMode == AlbumViewMode.GRID
        IconButton(
            onClick = {
                onViewModeChange(if (toList) AlbumViewMode.LIST else AlbumViewMode.GRID)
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

/** `LazyRow` 的稳定 key。「默认」是合成的，没有 id。 */
private const val DEFAULT_KEY = "__default__"

/**
 * 条上的分组胶囊。几何和 `ListToolbar.ChipButton` 一致（视觉 32dp / 触达 48dp /
 * `AppShapes.Chip` / `labelLarge`）—— 全 App 的「条件生效中」是同一副长相。
 *
 * 条上只有一行，左右相邻之间有 8dp 间隙，所以触达区不会互相叠 —— 这一点和弹层里
 * 铺成一片的胶囊堆不同，那边上下两行的触达带是真会叠的。
 */
@Composable
private fun GroupFilterChip(
    label: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
) {
    Surface(
        modifier = Modifier
            .height(FILTER_HEIGHT)
            .minimumInteractiveComponentSize()
            // 分组名最长 12 个汉字（`GroupNameDialog.MAX_GROUP_NAME`），按这个倒推需要
            // 230dp 出头 —— 所以这里用**分组专用的** `GroupChipMaxWidth`(240)，
            // 不是普通胶囊的 200。两者约束不同，别合并。
            .widthIn(max = Sizes.GroupChipMaxWidth)
            .clip(AppShapes.Chip)
            .combinedClickable(
                onClick = onClick,
                onLongClickLabel = onLongClick?.let { "管理分组" },
                onLongClick = onLongClick,
            ),
        shape = AppShapes.Chip,
        color = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
    ) {
        val tint = LocalContentColor.current
        Row(
            modifier = Modifier.fillMaxHeight().padding(horizontal = Spacing.md),
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelSmall,
                color = tint.copy(alpha = 0.65f),
            )
        }
    }
}
