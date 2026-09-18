package com.wnacgreader.app.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wnacgreader.app.ui.theme.AppShapes
import com.wnacgreader.app.ui.theme.Spacing

/**
 * 分组相关的共用零件。
 *
 * ## 三个界面，三种形态，各有各的理由
 *
 * | 界面 | 形态 | 为什么 |
 * |---|---|---|
 * | 书架顶部的筛选 | **常驻胶囊条** | 切换频繁，值不得开弹层；只有一行，不会「铺成一片找不到」 |
 * | 「找分组」弹层 | **卡片里的行**（单选 + 搜索） | 一行一条纵向扫描路径，几十个也能靠搜索定位 |
 * | 长按作品后的多选 | **卡片里的行**（勾选框） | 一次要在 N 个里挑几个，整行点击区最稳 |
 *
 * 后两者长得像但**不是同一个东西**：一个是单选（点完就关）、一个是多选（有保存键），
 * 所以行首的指示物不同（尾部 `Check` vs 头部 `Checkbox`）。
 * 共同点只有「装着分组的圆角卡片」这一层。
 *
 * （第一版把筛选和多选都做成弹层里的胶囊堆，两边都不好用 —— 胶囊适合「少数、快切」，
 * 不适合「几十个里找一个」或「在 N 个里挑几个」。）
 */

/** 弹层左右内边距。和 `RankingBoardSheet` / `CategoryPickerSheet` 的 20dp 对齐。 */
internal val SHEET_PADDING = 20.dp

/** 多选弹层里可滚动区的高度上限（占屏幕比例）。 */
private const val GROUP_MAX_RATIO = 0.5f

/**
 * 分组数到多少才在弹层顶部摆搜索框。
 *
 * 从高度倒推的：可滚动区上限 [GROUP_MAX_RATIO] 屏（本机 0.5 × 800dp ≈ 400dp），
 * 一行约 52dp → **一屏放得下约 8 行**。也就是说从第 8 个分组开始列表才需要滚，
 * 在那之前扫一眼比打字快。
 */
internal const val GROUP_SEARCH_THRESHOLD = 8

/** 行的最小高度。比设置页的行高一点 —— 这里是勾选，手指要落在整行上。 */
private val ROW_MIN_HEIGHT = 52.dp

/** 分割线的左缩进：和文字对齐（16dp 行内边距 + 40dp 勾选框）。 */
private val DIVIDER_INSET = 56.dp

/** 可滚动区的高度上限。**弹层里的滚动区都必须带上它**，理由见 [GroupScroll]。 */
@Composable
internal fun groupScrollMaxHeight() =
    (LocalConfiguration.current.screenHeightDp * GROUP_MAX_RATIO).dp

/** 弹层标题。和 `RankingBoardSheet` 同参，同一个 App 里的弹层必须是同一副长相。 */
@Composable
internal fun GroupSheetTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(
            start = SHEET_PADDING,
            end = SHEET_PADDING,
            top = 4.dp,
            bottom = 12.dp,
        ),
    )
}

/** 弹层里的分割线（标题下方那条通栏的）。 */
@Composable
internal fun GroupSheetDivider() {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

/** 弹层正文：统一的左右边距 + 子项之间统一留白。 */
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

/**
 * 装一组行的卡片。**照抄 `SettingsCard` 的做法**（它自带的页面边距由 [GroupSheetBody]
 * 提供，这里只负责圆角底与裁剪）。
 *
 * ⚠️ 行**必须**装进容器。第一版把行裸铺在弹层底色上，文字飘着像没写完的 HTML 列表 ——
 * `SettingsCard` 的 KDoc 早就记过这个坑，只是当时没意识到它也适用于弹层。
 */
@Composable
internal fun GroupCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = AppShapes.Card,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(content = content)
    }
}

/**
 * 限高的可滚动区。
 *
 * ⚠️ `heightIn` **必须在 `verticalScroll` 之前**。本 App 的 `ModalBottomSheet` 给内容的
 * 是**无限高约束**，而 `verticalScroll` 和 `LazyColumn` 走的是同一个
 * `checkScrollableContainerConstraints`（`require(maxHeight != Infinity)`），两者都会崩。
 * 调用方的 modifier 在链最外层，先于内部的可滚动节点测量，所以写在这儿正好。
 */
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
 * 多选弹层里的一行：勾选框 + 分组名，**整行都是点击区**。
 *
 * 整行可点（`Checkbox(onCheckedChange = null)`，同下载页的多选行）是这一版相对
 * 胶囊堆的主要改动：胶囊视觉高只有 32dp、相邻又近，点歪一个就加错分组，
 * 而且看不出来。整行 52dp 高、通栏宽，没有这个余地。
 */
@Composable
internal fun GroupPickRow(
    label: String,
    checked: Boolean,
    onClick: () -> Unit,
    /** 最后一行的 [showDivider] 传 false，否则会跟卡片自己的下边缘叠成两条。 */
    showDivider: Boolean,
    trailing: (@Composable () -> Unit)? = null,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .heightIn(min = ROW_MIN_HEIGHT)
                .padding(end = Spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = checked, onCheckedChange = null)
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal,
                color = if (checked) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (trailing != null) {
                trailing()
            }
        }

        if (showDivider) {
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.padding(start = DIVIDER_INSET),
            )
        }
    }
}

/**
 * 「找分组」弹层里的一行：**单选**，尾部一个 `Check` 表示当前生效的那个。
 *
 * 和 [GroupPickRow] 的差别只在指示物：那个是行首勾选框（多选、要保存），
 * 这个是行尾对勾（点了就走）—— 同 `RankingBoardSheet` / `CategoryPickerSheet` 的读法。
 *
 * @param trailing 行尾的管理入口（`⋯`）。「默认」不传 —— 它没有一个能被改的实体，
 *   这个不对称正好说明它动不了。
 */
@Composable
internal fun GroupSelectRow(
    label: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
    showDivider: Boolean,
    trailing: (@Composable () -> Unit)? = null,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .heightIn(min = ROW_MIN_HEIGHT)
                .padding(start = Spacing.lg, end = if (trailing == null) Spacing.lg else Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = Spacing.sm),
            )
            if (selected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = "已选中",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(start = Spacing.md, end = if (trailing == null) 0.dp else Spacing.xs)
                        .size(18.dp),
                )
            }
            if (trailing != null) {
                trailing()
            }
        }

        if (showDivider) {
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.padding(start = Spacing.lg),
            )
        }
    }
}

/**
 * 「＋ 新建分组」——卡片里的最后一行。
 *
 * 用行而不是按钮：它和上面的分组是同一层的动作（都在往这张卡片里加东西），
 * 摆成按钮就会和底部的「保存」抢主次。
 */
@Composable
internal fun NewGroupRow(draftName: String?, showDivider: Boolean, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .heightIn(min = ROW_MIN_HEIGHT)
                .padding(horizontal = Spacing.lg),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Filled.Add,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = if (draftName.isNullOrBlank()) "新建分组" else "新建「$draftName」",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (showDivider) {
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.padding(start = DIVIDER_INSET),
            )
        }
    }
}

/**
 * 弹层顶部的搜索框。**只在分组数达到 [GROUP_SEARCH_THRESHOLD] 时才渲染** ——
 * 调用方负责判数量，这里只判 [show]。
 */
@Composable
internal fun GroupSearchField(query: String, onQueryChange: (String) -> Unit, show: Boolean) {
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
 * 弹层底部那对按钮。两个都 `weight(1f)` —— 只给一个加权重会做出「通栏大按钮旁边
 * 挤着一个小字按钮」，读不出层级，只像没做完。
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
