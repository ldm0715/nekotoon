package com.nekotoon.app.ui.nav

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.IconButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.foundation.layout.Row
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import com.kyant.backdrop.Backdrop
import com.nekotoon.app.ui.common.TabIndicator
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.appGlass
import com.nekotoon.app.ui.theme.glassNeutralBody
import com.nekotoon.app.ui.theme.glassSolidBorder
import com.nekotoon.app.ui.theme.glassSolidColor
import kotlin.math.roundToInt

/**
 * 宽屏下的左侧导航栏。
 *
 * 与底部胶囊（`AppNav.kt` 的 `TabBar`）**同一个形态**，只是转了 90°：一条浮起的玻璃
 * 胶囊、选中项一枚 `secondaryContainer` 小胶囊、同一档 `Motion.tabIndicator`。
 * 换形态不换语言 —— 用户在手机与平板之间看到的是同一条导航。
 *
 * ## ⚠️ 不用 M3 的 `NavigationRail`
 *
 * **不是**因为它带阴影 —— Compose 版的 `ContainerElevation` 是 `Level0`、底色就是
 * `surface`，并没有 elevation（3dp 那个是 View 版 `NavigationRailView` 的 Expressive 档）。
 * 真理由有三条：
 * 1. **选中态要与底部胶囊同源**：`secondaryContainer` 指示器 + `Motion.tabIndicator` 的
 *    **滑动**。M3 的指示器是逐条目「长出来」的，两种形态的选中反馈会长得不一样。
 * 2. M3 版自带 `systemBars(Vertical + Start)` 的 insets，而本栏坐在 `Scaffold` 的
 *    `inner` 里，insets 已经吃过一遍了。
 * 3. 与「刻意不用 M3 `NavigationBar` 而自绘胶囊」是同一条既有决定。
 *
 * ## 尺寸全部照抄 M3 token
 *
 * 栏宽 80dp、条目高 64dp、图标 24dp、标签 `labelMedium` —— 不自己编数字。其中后三样与
 * 底部胶囊**逐值相同**，所以两种形态天然是一家人。
 *
 * ⚠️ **条目是竖的、指示器铺满整格** —— 这两条是一件事的两面，不能拆开改：
 * 选中胶囊要同时做到「铺满格子」和「竖长条」，只有格子本身竖向（宽 < 高）才可能。
 * M3 的 rail 是 80×64 的横格子、指示器是 56×32 的扁条，那套在这里不适用。
 *
 * ⚠️ 栏在 `Scaffold` **之外**（`AppNav` 里它浮在左侧），所以系统栏内边距要自己吃。
 */
@Composable
internal fun NavRail(
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
) {
    val shape = RoundedCornerShape(percent = 50)
    val density = LocalDensity.current
    val itemPx = with(density) { Sizes.NavRailItemHeight.toPx() }

    Box(
        modifier = modifier
            .fillMaxHeight()
            // 左侧的系统栏（横屏刘海 / 手势区）。用 `Left` 而不是 `Start` ——
            // 导航栏是**物理靠左**的，不跟着 RTL 翻。
            .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Left))
            .padding(start = Spacing.md, top = Spacing.lg, bottom = Spacing.lg),
        contentAlignment = Alignment.Center,
    ) {
        val glassBody = glassNeutralBody()
        Surface(
            modifier = Modifier
                .width(Sizes.NavRailWidth)
                // 有源层时是真模糊；没有时是玻璃壳。与底栏同一条路径。
                .appGlass(
                    shape = shape,
                    bodyColor = glassBody,
                    backdrop = backdrop,
                ),
            shape = shape,
            // 玻璃那一路没有描边（分界来自高光边与外阴影），只有关着时才有 —— 同底栏。
            color = glassSolidColor(glassBody),
            border = glassSolidBorder(
                BorderStroke(Sizes.Stroke, MaterialTheme.colorScheme.outlineVariant),
            ),
        ) {
            // ⚠️ `contentAlignment` 不能省：`Surface` 的内容是**左上对齐**的，而这个 `Box`
            //    只有 `NavRailItemWidth`（64dp）宽、栏宽是 `NavRailWidth`（80dp）——
            //    不居中的话整摞条目会贴在左壁上，偏 8dp。
            Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.sm),
                contentAlignment = Alignment.TopCenter,
            ) {
                // 高亮胶囊。位移 = `条目高 × 选中下标`；动的是 0..n 的比例再乘像素，
                // 因为 `Motion.tabIndicator` 是 `SpringSpec<Float>`，而 `offset` 的 lambda
                // 要的是整数像素。
                //
                // ⚠️ 它是**整格大小**（条目高 − 四周 `Spacing.xs`），与底部胶囊那颗**完全同款**。
                // M3 的 rail 用 56×32 的扁条、只包住图标 —— 那是另一套语言，本项目两种导航
                // 形态共用一个选中反馈，rail 不能自己长成一个扁椭圆。
                val progress by animateFloatAsState(
                    targetValue = selected.toFloat(),
                    animationSpec = Motion.tabIndicator,
                    label = "railIndicator",
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .offset { IntOffset(0, (itemPx * progress).roundToInt()) }
                        // ⚠️ 与条目**同尺寸**（铺满整格）。条目是竖的（64×80），所以这颗
                        //    胶囊是竖长条、两端各自完整的半圆 —— 上下左右都不留缝。
                        //    留 4dp 边距的话就是「圆角填不满」，去掉边距但格子仍是横的话
                        //    又会变回横胶囊，两个都试过，都不对。
                        .width(Sizes.NavRailItemWidth)
                        .height(Sizes.NavRailItemHeight)
                        // ⚠️ `clip` 必须在 `background` 之前，否则方角色块会露在圆角外面
                        .clip(RoundedCornerShape(percent = 50))
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
                )

                Column {
                    TABS.forEachIndexed { index, tab ->
                        RailItem(
                            tab = tab,
                            selected = index == selected,
                            onClick = { onSelect(index) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RailItem(tab: Tab, selected: Boolean, onClick: () -> Unit) {
    val tint = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Column(
        modifier = Modifier
            // 条目是**竖的**（宽 < 高）—— 选中胶囊要同时做到「铺满整格」和「竖长条」，
            // 横格子里两件事做不到一起。
            .width(Sizes.NavRailItemWidth)
            .height(Sizes.NavRailItemHeight)
            .clip(RoundedCornerShape(percent = 50))
            .clickable(role = Role.Tab, onClick = onClick),
        // 图标与标签之间 2dp：同底部胶囊，用 `Spacing` 里最细的一档。
        verticalArrangement = Arrangement.spacedBy(Spacing.hairline, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = if (selected) tab.iconSelected else tab.icon,
            contentDescription = null,      // 标签紧跟着，读屏不必念两遍
            tint = tint,
            modifier = Modifier.size(Sizes.IconBar),
        )
        Text(
            text = tab.label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = tint,
            maxLines = 1,
        )
    }
}

/** 平板导航始终占据独立的一列，搜索按钮与主导航分开。 */
@Composable
internal fun TabletNavRail(
    selected: Int,
    onSelect: (Int) -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxHeight().background(colors.surface)
            .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical))
            .width(Sizes.NavRailWidth),
    ) {
        Column(
            modifier = Modifier.weight(1f).fillMaxHeight().padding(vertical = Spacing.md),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            IconButton(
                onClick = onSearch,
                modifier = Modifier.size(Sizes.TouchTarget).background(colors.primaryContainer, CircleShape),
            ) {
                Icon(Icons.Outlined.Search, "全局搜索", tint = colors.onPrimaryContainer)
            }
            Spacer(Modifier.height(Spacing.lg))
            BoxWithConstraints(Modifier.weight(1f)) {
                val indicator = remember { TabIndicator() }
                Column(
                    Modifier.verticalScroll(rememberScrollState())
                        .heightIn(min = maxHeight)
                        .then(indicator.draw(selected, colors.primaryContainer)),
                ) {
                    TABS.forEachIndexed { index, tab ->
                        if (index == TABS.lastIndex) Spacer(Modifier.weight(1f))
                        TabletDestination(tab, index == selected, indicator.anchor(index)) { onSelect(index) }
                    }
                }
            }
        }
        VerticalDivider(color = colors.outlineVariant)
    }
}

@Composable
private fun TabletDestination(tab: Tab, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val tint by animateColorAsState(
        if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
        animationSpec = Motion.fade(),
        label = "tabletDestinationTint",
    )
    val labelTint by animateColorAsState(
        if (selected) colors.primary else colors.onSurfaceVariant,
        animationSpec = Motion.fade(),
        label = "tabletDestinationLabel",
    )
    Column(
        modifier.width(Sizes.NavRailItemWidth)
            .selectable(
                selected = selected,
                interactionSource = interaction,
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            )
            .padding(bottom = Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(Sizes.TouchTarget).clip(CircleShape).indication(interaction, LocalIndication.current),
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (selected) tab.iconSelected else tab.icon, null, tint = tint)
        }
        Text(tab.label, style = MaterialTheme.typography.labelMedium, color = labelTint)
    }
}
