package com.wnacgreader.app.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.RemoveDone
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import com.wnacgreader.app.ui.theme.AppShapes
import com.wnacgreader.app.ui.theme.Sizes
import com.wnacgreader.app.ui.theme.Spacing
import com.wnacgreader.app.ui.theme.appGlass
import com.wnacgreader.app.ui.theme.cardContainer
import com.wnacgreader.app.ui.theme.glassSolidBorder
import com.wnacgreader.app.ui.theme.glassSolidColor

/**
 * 多选态的工具条：**已选 N 项 · 全选 / 取消全选 · 退出**。
 * 取代平时的 [ListToolbar]（下载页平时没有工具条，多选态才出现这一条）。
 *
 * ## 为什么抽成共享件
 *
 * 这段以前只写在下载页那条工具条里。书架两列现在也要多选，
 * 再抄一份就是「同一件事在两个页面表现成两样」—— 那正是这套 UI 一直在避免的。
 *
 * ## 它必须是 [ListToolbar] 的同构替换
 *
 * 两个形态接在同一个位置，换进换出时**两端锚点都不许动**：
 *
 * - 左侧「已选 N 项」胶囊与 [ListToolbar] 的筛选胶囊**同位置、同尺寸、同底**
 *   （16dp 起、32dp 高、[AppShapes.Chip] 圆角、`cardContainer` + `outlineVariant`）。
 *   这三个数抄自 `FilterChipDefaults`（`Height` = 32dp；文字左边距 = `FilterChipPadding`
 *   的 8dp + label 自己的 8dp），**M3 那边一改就得跟着重算**。
 * - 右侧两枚走 [IconButtonSurface] —— 和平时那三个键**同一个件，一个参数都不用传**。
 * - 上 8dp、左右 16dp 由本组件自带，父容器必须**通栏**。
 *
 * ⚠️ **不要**给它加 `horizontalArrangement = spacedBy(...)`：[ListToolbar] 是默认的 0 间距，
 * 靠每个 48dp 槽自己的内缩形成 16dp 视觉间距；多这 8dp 两排就不是一家人了。
 *
 * ## 计数为什么是胶囊，而不是某个 M3 组件
 *
 * M3 里没有「计数标签」这一类：`Badge` 是「未读 / 待处理，要你注意」的语义（容器色默认
 * `error`，且用法是挂在某个图标上），而 `AssistChip` / `SuggestionChip` / `InputChip`
 * **全部强制 `onClick`**。计数是**读数不是控件**，所以走项目自己的「取值胶囊」定义，
 * 且**不可点**（同 `SettingsValueBadge`）—— 顺带也就绕开了那批 chip 的强制点击。
 *
 * @param allSelected 决定右起第一枚键显示哪枚图标。图标写的是**点下去会变成什么**
 *   （同 [ListToolbar] 的切换键）—— **同一个键点两下就是选全和取消全**，不是两个按钮。
 */
@Composable
fun SelectionToolbar(
    selectedCount: Int,
    allSelected: Boolean,
    onToggleSelectAll: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            // 和 [ListToolbar] 一样自带这 8dp。少了它，一进多选整条连同下面的列表
            // 会一起上跳 8dp —— 那正是「位置不跳」这句话被打脸的地方。
            .padding(top = Spacing.sm)
            .height(TOOLBAR_HEIGHT)
            .padding(horizontal = Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 权重挂在包胶囊的 Box 上，理由同 [ListToolbar]：两枚图标键作为非权重子项
        // **先**按整行宽测完，永远挤不掉；胶囊则在剩下的宽度里自己省略号。
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            SelectionCountPill(selectedCount)
        }

        IconButtonSurface(
            icon = if (allSelected) Icons.Filled.RemoveDone else Icons.Filled.DoneAll,
            contentDescription = if (allSelected) "取消全选" else "全选",
            onClick = onToggleSelectAll,
        )

        IconButtonSurface(
            icon = Icons.Filled.Close,
            contentDescription = "退出多选",
            onClick = onExit,
        )
    }
}

/**
 * 「已选 N 项」：一枚**中性的、不可点的**取值胶囊。
 *
 * 尺寸与底逐值对齐 [ListToolbar] 里那个未选中的 `FilterChip`，好让它和平时左边那格
 * 看起来是同一个东西。**不 `clickable`** —— 它是读数，不是控件，所以也不需要对
 * 32dp 这个小于 48dp 的视觉尺寸做触达区补偿。
 */
@Composable
private fun SelectionCountPill(count: Int, modifier: Modifier = Modifier) {
    Surface(
        // 底色与描边交给 `appGlass`（玻璃壳 —— 它浮在列表之上，没有独立源层）。
        modifier = modifier.appGlass(
            shape = AppShapes.Chip,
            bodyColor = MaterialTheme.colorScheme.cardContainer,
            minDimension = Sizes.ChipHeight,
        ),
        shape = AppShapes.Chip,
        color = glassSolidColor(MaterialTheme.colorScheme.cardContainer),
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        border = glassSolidBorder(
            BorderStroke(Sizes.Stroke, MaterialTheme.colorScheme.outlineVariant),
        ),
    ) {
        Box(
            modifier = Modifier
                .height(Sizes.ChipHeight)
                .padding(horizontal = Spacing.lg),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "已选 $count 项",
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * 底部批量操作条：多选态下从屏幕底部**浮出来**的一条小胶囊，靠右下。
 *
 * 只提供容器（浮起面 + 项间距），**项由调用方给** —— 下载页是「开始下载 + 删除」，
 * 书架是「删除 / 取消收藏 / 移出分组」，内容不一样。
 *
 * ## 为什么里面放的是**无底色项**
 *
 * 这层胶囊自己已经是一层浮起面（`cardContainer` + 描边）。里面再放**实心按钮**
 * 就是一层底套一层底 —— 读起来像两块矩形贴在胶囊里。底栏胶囊里的 tab 也是同一个
 * 道理：那一层里只有图标和文字，底只有一层。
 * 项一律走 [SelectionAction]。
 *
 * ## 尺寸
 *
 * 高 [Sizes.ToolbarHeight]（48dp，和工具条同档），左右 [Spacing.lg]、离底
 * [Spacing.md] —— 与底栏胶囊自己那圈留白同值。
 *
 * ⚠️ **宽度贴内容，不铺满。** 它是一个**临时**出现的操作簇，不是一条常驻底栏；
 * 铺满整行会让它和真正的底栏胶囊抢分量。原来那版是通栏 64dp，比底栏还占地方。
 *
 * ⚠️ 但它**仍然占位**（是 `Column` 里 `Box(weight(1f))` 的兄弟，不是 `Box` 里的浮层）：
 * 多选时用户正在看列表勾选，遮住最下面一行是纯损失。**只浮视觉，不浮布局。**
 */
@Composable
fun SelectionActionBar(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        Surface(
            // 底距 = 胶囊自己离屏幕底的距离 + 一层底栏的高度，让它停在**胶囊上方**。
            // 本条只在 tab 层出现（书架两列 / 下载页），所以 `LocalBottomBarOverlap` 非零；
            // 但走 token 而不是写死，将来挪去二级页也不会突然被底栏压住。
            // 形状、底色、描边交给 `appGlass`（浮在列表之上，没有独立源层 → 玻璃壳）。
            modifier = Modifier
                .padding(end = Spacing.lg, bottom = Spacing.md + LocalBottomBarOverlap.current)
                .appGlass(
                    shape = RoundedCornerShape(percent = 50),
                    bodyColor = MaterialTheme.colorScheme.cardContainer,
                ),
            shape = RoundedCornerShape(percent = 50),
            color = glassSolidColor(MaterialTheme.colorScheme.cardContainer),
            border = glassSolidBorder(
                BorderStroke(Sizes.Stroke, MaterialTheme.colorScheme.outlineVariant),
            ),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = Spacing.xs),
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
        }
    }
}

/**
 * [SelectionActionBar] 里的一项：**没有底色**的图标 + 文字。
 *
 * 高度取 [Sizes.ToolbarHeight]（48dp），正好是那层胶囊的高度 —— 项的触达区
 * 就是自己，不用再撑。
 *
 * @param emphasized 每行**唯一**那个主动作用 `primary` 上色（如「开始下载」）；
 *   其余一律中性。一套配色里只有一个强调色，这条在这里同样成立。
 */
@Composable
fun SelectionAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    emphasized: Boolean = false,
) {
    val tint = when {
        // 0.38 与设置行禁用态的文字同值（见 `ui-design.md` §三）
        !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        emphasized -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }

    Row(
        modifier = modifier
            .height(Sizes.ToolbarHeight)
            // clip 必须在 clickable 之前，否则水波纹是方的、会露出圆角外
            .clip(AppShapes.Button)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = Spacing.md),
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(Sizes.IconInline),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = tint,
            maxLines = 1,
        )
    }
}
