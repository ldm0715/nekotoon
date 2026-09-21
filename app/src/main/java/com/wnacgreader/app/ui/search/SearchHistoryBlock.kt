package com.wnacgreader.app.ui.search

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import com.wnacgreader.app.ui.common.AppTextButton
import com.wnacgreader.app.ui.common.SectionHeader
import com.wnacgreader.app.ui.theme.AppShapes
import com.wnacgreader.app.ui.theme.Sizes
import com.wnacgreader.app.ui.theme.Spacing
import com.wnacgreader.app.ui.theme.appGlass
import com.wnacgreader.app.ui.theme.glassSolidColor

/**
 * 搜索历史区块：左「搜索历史」+ 右「清空」，下面是可换行的胶囊堆。
 *
 * ```
 * 搜索历史                          清空
 * [ 護士 ] [ 制服, 白 ] [ NTR ]
 * [ 短篇 ] [ 巨乳 ]
 * ```
 *
 * ## 显示时机由调用方决定
 *
 * 这个组件**不做**任何「该不该显示」的判断 —— 「输入框为空才显示、一打字就让位」
 * 那条规则写在 `SearchScreen` 的 if/else 链里，和联想词、结果列表排在一起才好读。
 *
 * @param onPick 点胶囊 = 用它重搜。
 * @param onRemove 长按胶囊 = 直接删（调用方负责弹提示）。
 * @param onClearAll 点「清空」= 调用方负责弹二次确认，**这里不直接清**。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchHistoryBlock(
    history: List<String>,
    onPick: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        // `SectionHeader` 自带 Spacing.lg 水平边距，所以外层不能再加一次。
        // 它没有纵向留白，这里补上。
        SectionHeader(
            title = "搜索历史",
            modifier = Modifier.padding(top = Spacing.lg),
            action = {
                AppTextButton(onClick = onClearAll) { Text("清空") }
            },
        )

        // ⚠️ 这层 verticalScroll **不是可选的**。
        //
        // 祖先链上没有任何可滚动节点（外层 Column 自己不滚，见 `SearchScreen`
        // 里那条注释）。20 条长词在横屏 / 窄屏下能堆到 560dp 以上，
        // 超出视口的部分会被直接裁掉 —— 而且因为无处可滚，**永远够不着**。
        //
        // 挂上之后滚动节点拿到「视口高 − 标题行」的有界约束，自己封顶自己滚。
        // 历史分支里没有 LazyColumn（联想词和结果在另外两个分支，永不与它同时组合），
        // 所以不是嵌套滚动冲突。
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.lg, vertical = Spacing.md),
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                // 与 `DetailScreen` 的标签流同参。8dp 是**视觉**行距：
                // 胶囊自己还带 `minimumInteractiveComponentSize` 的上下各 8dp
                // 透明触达区，所以两行实际相隔 24dp —— 和 M3 `FilterChip` 摆在
                // FlowRow 里的观感一致。
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                history.forEach { term ->
                    HistoryChip(
                        term = term,
                        onClick = { onPick(term) },
                        onLongClick = { onRemove(term) },
                    )
                }
            }
        }
    }
}

/**
 * 单条历史胶囊。外壳照抄 `ListToolbar.FilterButton`（未选中态）：
 * `surfaceContainerLow` 底 + `AppShapes.Chip` 圆角 + `labelLarge` 文字。
 *
 * ⚠️ 用**没有 `onClick` 的 `Surface`** 再自己挂 `combinedClickable` ——
 * M3 `Surface` 的 `onClick` 重载没有长按槽位，这是拿到长按的唯一途径。
 * `combinedClickable` 默认取 `LocalIndication`，所以水波纹照旧；
 * `hapticFeedbackEnabled` 默认 true，长按会自动震一下，不用自己调 HapticFeedback。
 */
@Composable
private fun HistoryChip(
    term: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            // 与 `Sizes.ChipHeight` 取同一个值 —— 全 App 的 chip 都是这个高度
            .height(Sizes.ChipHeight)
            // 视觉 32dp / 触达 48dp —— M3 的 `FilterChip` 自己也是这么做的
            .minimumInteractiveComponentSize()
            // 宽度上限放在 `Surface` 上（而不是 `Text` 上），这样胶囊自己的左右 padding
            // 也算在额度里。不给上限的话，一个 60 字的搜索词会独占一整行，
            // 把后面几个短词全挤到下一行 —— 20 条历史能铺满好几屏。
            .widthIn(max = Sizes.ChipMaxWidth)
            // 液态玻璃壳（浮在内容之上，没有独立源层）。
            .appGlass(
                shape = AppShapes.Chip,
                bodyColor = MaterialTheme.colorScheme.surfaceContainerLow,
                minDimension = Sizes.ChipHeight,
            )
            // ⚠️ clip 必须在 combinedClickable **之前**：
            // Surface 的 shape 只画自己的底色，水波纹是 combinedClickable 的
            // indication 节点画在**自己的**节点边界内的 —— 不先裁的话，
            // 一个方角波纹会盖在圆角上。
            .clip(AppShapes.Chip)
            .combinedClickable(
                onClick = onClick,
                onLongClickLabel = "删除这条搜索历史",
                onLongClick = onLongClick,
            ),
        shape = AppShapes.Chip,
        color = glassSolidColor(MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Row(
            modifier = Modifier.fillMaxHeight().padding(horizontal = Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = term,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
