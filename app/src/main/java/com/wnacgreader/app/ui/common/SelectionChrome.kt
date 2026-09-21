package com.wnacgreader.app.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import com.wnacgreader.app.ui.theme.AppShapes
import com.wnacgreader.app.ui.theme.Sizes
import com.wnacgreader.app.ui.theme.Spacing
import com.wnacgreader.app.ui.theme.cardContainer

/**
 * 多选态的工具条：**已选 N 项 · 全选 / 取消全选 · 退出**。
 * 取代平时的 [ListToolbar]（下载页平时没有工具条，多选态才出现这一条）。
 *
 * ## 为什么抽成共享件
 *
 * 这段以前只写在下载页那条工具条里。书架两列现在也要多选，
 * 再抄一份就是「同一件事在两个页面表现成两样」—— 那正是这套 UI 一直在避免的。
 *
 * ⚠️ 自带左右页面边距（[Spacing.lg]），父容器必须**通栏**。
 * 高度固定 [TOOLBAR_HEIGHT]，和 [ListToolbar] / [SearchBar] 换进换出时位置不跳。
 *
 * @param allSelected 决定那个按钮写「全选」还是「取消全选」——
 *   **同一个按钮点两下就是选全和取消全**，不是两个按钮。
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
            .height(TOOLBAR_HEIGHT)
            .padding(horizontal = Spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "已选 $selectedCount 项",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.weight(1f))
        TextButton(onClick = onToggleSelectAll) {
            Text(if (allSelected) "取消全选" else "全选")
        }
        IconButton(onClick = onExit) {
            Icon(Icons.Filled.Close, contentDescription = "退出多选")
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
            modifier = Modifier.padding(end = Spacing.lg, bottom = Spacing.md),
            shape = RoundedCornerShape(percent = 50),
            color = MaterialTheme.colorScheme.cardContainer,
            border = BorderStroke(Sizes.Stroke, MaterialTheme.colorScheme.outlineVariant),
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
