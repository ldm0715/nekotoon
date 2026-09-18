package com.wnacgreader.app.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wnacgreader.app.ui.theme.AppShapes
import com.wnacgreader.app.ui.theme.Spacing

/**
 * 两个分组弹层（筛选 / 长按多选）的共用零件。
 *
 * ## 为什么是胶囊而不是列表行
 *
 * 分组名是一两个词的东西（「本子」「待读」「还没看」），**一行摆一个太浪费**：
 * 20 个分组要滚三屏，而且名字短、行又宽，视觉上全是空。换成可换行的胶囊堆之后，
 * 一屏能扫完，也和 App 里另外两处胶囊堆（搜索历史、详情页标签）是同一副长相。
 *
 * 胶囊的几何直接沿用 [ListToolbar] 的 `ChipButton`：视觉 32dp（[FILTER_HEIGHT]）、
 * 触达 48dp（`minimumInteractiveComponentSize`）、`AppShapes.Chip` 圆角、`labelLarge` 字。
 */

/**
 * 胶囊宽度上限。**240dp 是从 `GroupNameDialog.MAX_GROUP_NAME`（12 个字）倒推的**：
 * 12 个汉字在 `labelLarge` 下约 168dp，加上选中勾 16dp、计数、左右各 12dp 内边距
 * 刚好 230dp 出头。再小的话合法的分组名会被省略号吃掉。
 *
 * 上限之外就是换行 —— 长名字占满一整行是对的，不该为了塞下第二个而把它截断。
 */
private val CHIP_MAX_WIDTH = 240.dp

/** 弹层左右内边距。和 `RankingBoardSheet` / `CategoryPickerSheet` 的 20dp 对齐。 */
private val SHEET_PADDING = 20.dp

/** 胶囊堆的高度上限（占屏幕比例）。 */
private const val GROUP_MAX_RATIO = 0.4f

/**
 * 分组数到多少才在弹层顶部摆搜索框。
 *
 * 胶囊堆一屏约放得下 20 个（0.4 屏 ≈ 320dp ÷ 每行 48dp ≈ 6 行 × 每行 3～4 个），
 * 但胶囊是乱序铺开的，**「扫」的成本随数量涨得比「滚」快** ——
 * 12 个大约是 3 行，还是一眼能扫完；再多就该给输入框了。
 */
internal const val GROUP_SEARCH_THRESHOLD = 12

/** 胶囊堆的高度上限。**两个分组弹层都必须带上它**，理由见 [GroupSheetBody] 的 KDoc。 */
@Composable
internal fun groupScrollMaxHeight() =
    (LocalConfiguration.current.screenHeightDp * GROUP_MAX_RATIO).dp

/** 弹层标题。和 `RankingBoardSheet` 同参，两个弹层在全 App 里必须是同一副长相。 */
@Composable
internal fun GroupSheetTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(start = SHEET_PADDING, end = SHEET_PADDING, top = 4.dp, bottom = 12.dp),
    )
}

/** 弹层里的分割线。 */
@Composable
internal fun GroupSheetDivider() {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

/**
 * 弹层正文：统一的左右边距 + 子项之间统一留白。
 *
 * ⚠️ **胶囊堆自己必须再套一层 `heightIn` + `verticalScroll`**（见 [GroupScroll]）。
 * 本 App 的 `ModalBottomSheet` 给内容的是**无限高约束**，而 `verticalScroll` 和
 * `LazyColumn` 走的是同一个 `checkScrollableContainerConstraints`
 * （`require(maxHeight != Infinity)`），两者都会崩 —— `RankingBoardSheet` 的注释
 * 把锅算在 `LazyColumn` 头上，其实是约束的锅。
 */
@Composable
internal fun GroupSheetBody(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SHEET_PADDING, vertical = Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
        content = content,
    )
}

/** 限高的可滚动区。**`heightIn` 必须在 `verticalScroll` 之前**，反过来约束仍是无限的。 */
@Composable
internal fun GroupScroll(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = groupScrollMaxHeight())
            .verticalScroll(rememberScrollState()),
        content = content,
    )
}

/**
 * 分组胶囊。选中态用 `secondaryContainer` —— 正是 `Colors.kt` 里标注
 * 「FilterChip 选中态与 NavigationBar indicator 取的就是这个」的那个 token，
 * 和 `ListToolbar.ChipButton` 保持同一套「条件生效中」的视觉语言。
 *
 * ⚠️ 用**没有 `onClick` 的 `Surface`** 再自己挂 `combinedClickable` ——
 * M3 `Surface` 的 `onClick` 重载没有长按槽位。`clip` 必须在 `combinedClickable`
 * **之前**，否则方角水波纹会盖在圆角外面（同 `SearchHistoryBlock.HistoryChip`）。
 *
 * @param count 尾部那个灰色的数量。**只有筛选弹层传** —— 在多选弹层里，
 *   勾一下这个数字就过期了，而它又不是选择时需要的信息。
 * @param onLongClick `null` = 这个胶囊没有可管理的东西（「默认」和「新建」都是）。
 */
@Composable
internal fun GroupChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    count: Int? = null,
    onLongClick: (() -> Unit)? = null,
) {
    Surface(
        modifier = modifier
            .height(FILTER_HEIGHT)
            .minimumInteractiveComponentSize()
            .widthIn(max = CHIP_MAX_WIDTH)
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
        // 文字色不写死：Surface 会把 contentColor 解析成对应的 on* 色
        // （secondaryContainer → onSecondaryContainer），从这里透下去即可。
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
            if (count != null) {
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    // 比分组名淡一档：它是附注，不是内容
                    color = tint.copy(alpha = 0.65f),
                )
            }
        }
    }
}

/**
 * 「＋ 新建分组」胶囊，摆在胶囊堆的最后。
 *
 * [draftName] 非空时（搜索框里有词）标签变成「新建「xxx」」—— 搜不到就一步建出来，
 * 省掉「先清搜索、再点新建、再把刚打的字重打一遍」。
 */
@Composable
internal fun NewGroupChip(draftName: String?, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .height(FILTER_HEIGHT)
            .minimumInteractiveComponentSize()
            .clip(AppShapes.Chip)
            .clickable(onClick = onClick),
        shape = AppShapes.Chip,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.fillMaxHeight().padding(horizontal = Spacing.md),
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Filled.Add,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = if (draftName.isNullOrBlank()) "新建分组" else "新建「$draftName」",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * 弹层顶部的搜索框。**只在分组数达到 [GROUP_SEARCH_THRESHOLD] 时才渲染** ——
 * 调用方负责判数量，这里只判 [show]。自带高度与内边距，外边不用再补。
 */
@Composable
internal fun GroupSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    show: Boolean,
) {
    if (!show) return
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        leadingIcon = {
            Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp))
        },
        placeholder = { Text("搜索分组") },
        modifier = Modifier.fillMaxWidth(),
    )
}

/** 一行浅色说明。用来交代「默认」是什么，或解释当前状态。 */
@Composable
internal fun GroupSheetHint(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** 筛完一个都不剩时的占位。 */
@Composable
internal fun GroupSheetEmpty(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = Spacing.sm),
    )
}

/**
 * 弹层底部那对按钮。
 *
 * ⚠️ 两个都 `weight(1f)`。之前只给「保存」加权重，结果是一个通栏大按钮旁边
 * 挤着一个文字小按钮 —— 一个是「主操作」、一个是「取消」，尺寸差这么远读不出层级，
 * 只像没做完。`DownloadsScreen.SelectionActions` 也是这么摆的。
 */
@Composable
internal fun GroupSheetActions(
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
    confirmText: String = "保存",
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SHEET_PADDING, vertical = Spacing.md),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        SecondaryButton(onClick = onCancel, modifier = Modifier.weight(1f)) { Text("取消") }
        PrimaryButton(onClick = onConfirm, modifier = Modifier.weight(1f)) { Text(confirmText) }
    }
}
