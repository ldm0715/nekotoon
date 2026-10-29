package com.nekotoon.app.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.RemoveDone
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing

/**
 * 多选态的批量操作**浮起簇**：右下角一竖排的图标圆钮。
 *
 * ## 为什么是竖排、为什么只有图标
 *
 * 书架「收藏」列在某个分组里最多同时有三件事（加入分组 / 移出分组 / 取消收藏）。
 * 横着一排文字胶囊会拉出大半屏宽的一条，读法从「认图标」退化成「读句子」——
 * 而这三个动作的差别本来就靠图标分。改用竖排圆钮之后，位置和长相与下载页那个
 * 浮起舱（`QueueActionsMenu` 的三枚 `RoundAction`）**完全一致**，全 App 只有这一种
 * 浮起簇，用户不用学第二遍。
 *
 * ## 位置与留白
 *
 * 贴列表右下角：右 [Spacing.lg]（与底栏胶囊右缘齐）、下
 * [Spacing.md] + [LocalBottomBarOverlap]（停在胶囊**上方**那 12dp），同 `QueueActionsMenu`。
 * 列表底部自己留着 `Spacing.lg + LocalBottomBarOverlap` 的 `contentPadding`，
 * 所以最下面那枚整个落在留白里；**第二、第三枚会压住最后一行的右下角** ——
 * 浮层的正常行为（同下载页浮起舱的展开态），而且这一簇只在多选态出现，
 * 那时用户在勾选、不在读最后一行，滚动一下那一段也能看全。
 *
 * 下载页那边这一簇和浮起舱（`QueueActionsMenu`）**占同一个位置**：两者互斥
 * （队列浮起舱在 `selecting` 时本来就不显示），换进换出时锚点不动。
 * ⚠️ 它**不占布局**，会压住最后一行 —— 那是有意的，别为了让开而给它腾位。
 *
 * ## 顺序由调用方给
 *
 * 从上到下即参数顺序。约定：**破坏性的放最上**（离拇指最远），
 * **主动作放最下**（贴着拇指，最省力）。本组件不重排。
 */
@Composable
fun SelectionActionCluster(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier.padding(
            end = Spacing.lg,
            bottom = Spacing.md + LocalBottomBarOverlap.current,
        ),
        // 右对齐：几枚圆钮共用一条竖轴
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        content = content,
    )
}

/**
 * [SelectionActionCluster] 里的一枚：**48dp 圆形图标键**，没有文字。
 *
 * 底、描边、触达槽全在 [IconButtonSurface]（工具条那几枚、下载页浮起舱用的是同一个），
 * 这里只补「禁用 / 强调」两档着色 —— 和原先那条文字版操作条同一个读法。
 *
 * ⚠️ **没有文字，`contentDescription` 就是它的名字**，不是可省的装饰（同 `QueueActionsMenu`）。
 *
 * @param emphasized 每屏**唯一**那个主动作用 `primary` 上色。**破坏性的动作不要传**：
 *   上主色会把「删除」画成推荐操作。
 */
@Composable
fun SelectionIconAction(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    emphasized: Boolean = false,
) {
    IconButtonSurface(
        icon = icon,
        contentDescription = contentDescription,
        onClick = onClick,
        modifier = modifier,
        size = Sizes.TouchTarget,
        iconSize = Sizes.IconBar,
        // 0.38 与设置行禁用态的文字同值（见 `ui-design.md` §三）
        //
        // 常规档用 `onSurfaceVariant` —— `IconButtonSurface` 的默认色，也是
        // `QueueActionsMenu` 那一簇用的（两处 KDoc 都写着「位置和长相完全一致」，
        // 那就得连图标色也一样）。
        iconTint = when {
            !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            emphasized -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        enabled = enabled,
    )
}

/**
 * 多选态的工具条：**已选 N 项 · 全选 / 取消全选 · 退出**。
 * 取代**同一个槽位**上的另一条 —— 书架是 [ListToolbar]，下载页是 `DownloadsSummaryBar`。
 * 三个形态接在同一个位置，换进换出时两端锚点都不许动。
 *
 * ## 为什么抽成共享件
 *
 * 这段以前只写在下载页那条工具条里。书架两列现在也要多选，
 * 再抄一份就是「同一件事在两个页面表现成两样」—— 那正是这套 UI 一直在避免的。
 *
 * ## 它必须是同槽位那些形态的同构替换
 *
 * 两个形态接在同一个位置，换进换出时**两端锚点都不许动**：
 *
 * - 左侧「已选 N 项」胶囊与 [ListToolbar] 的筛选胶囊**同位置、同尺寸、同底**
 *   （16dp 起、32dp 高、[AppShapes.Button] 胶囊、`cardContainer` + `outlineVariant`）。
 *   高度与底逐值对齐 M3 的 `FilterChipDefaults`（`Height` = 32dp），**M3 那边一改就得跟着重算**。
 *   ⚠️ 唯独**文字左边距**对不齐：M3 chip 是 8dp + 8dp 的内边距（共 16dp），
 *   本项目的小胶囊统一 12dp（见 `CountPill` 的 `PillContent`）。切换的那一瞬文字起点会挪
 *   4dp，但两颗胶囊宽度本来就不同，看不出来。**别为了对齐把它单独改成 16dp** ——
 *   那样它又会和下载页那条同槽位的读数胶囊差开。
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
 * 那颗胶囊的实现在 [CountPill]，与下载页那条的读数是**同一个件**。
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
    /**
     * 紧跟二级页顶栏时传 `true`：去掉自带的 8dp 上留白。
     * 必须与同槽位的读数条（`DownloadsSummaryBar.flushTop`）一起用 —— 两者高度要一致，
     * 换进换出才不跳。
     */
    flushTop: Boolean = false,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            // 和 [ListToolbar] 一样自带这 8dp。少了它，一进多选整条连同下面的列表
            // 会一起上跳 8dp —— 那正是「位置不跳」这句话被打脸的地方。
            // 紧跟顶栏的页面由 `flushTop` 去掉它，同时同槽位的读数条也去掉。
            .then(if (flushTop) Modifier else Modifier.padding(top = Spacing.sm))
            .height(TOOLBAR_HEIGHT)
            .padding(horizontal = Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 权重挂在包胶囊的 Box 上，理由同 [ListToolbar]：两枚图标键作为非权重子项
        // **先**按整行宽测完，永远挤不掉；胶囊则在剩下的宽度里自己省略号。
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            CountPill("已选 $selectedCount 项")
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
