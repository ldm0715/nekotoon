package com.nekotoon.app.ui.search

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import com.nekotoon.app.ui.common.IconButtonSurface
import com.nekotoon.app.ui.common.PillButton
import com.nekotoon.app.ui.common.SectionHeader
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.appGlass
import com.nekotoon.app.ui.theme.cardContainer
import com.nekotoon.app.ui.theme.glassSolidBorder
import com.nekotoon.app.ui.theme.glassSolidColor

/** 折叠前最多摆几枚胶囊：超过它就把最后一个位子让给「+N」。与保留档位无关。 */
private const val HISTORY_VISIBLE = 30

/** 没勾选任何一条时，「确认」置灰。 */
private const val DISABLED_ALPHA = 0.38f

/**
 * 搜索历史区块：左「搜索历史」+ 右「收藏 / 清空」，下面是可换行的胶囊堆。
 *
 * ```
 * 搜索历史                    ♡  清空
 * [ 護士 ] [ 制服, 白 ] [ NTR ]
 * [ 短篇 ] [ 巨乳 ] [ +18 ]
 * ```
 *
 * 超过 [HISTORY_VISIBLE] 条时**最后一个位置让给「+N」胶囊**（形态取自详情页的
 * `TagBlock.TagChip`），点它展开全部。保留档位可以选到 50 条，全平铺会占掉大半屏。
 *
 * ## 收藏为标签（选择态）
 *
 * 爱心键进入选择态，交互与详情页 `TagBlock` 同一套：点胶囊变成勾选、全部展开，
 * 标题行换成「取消 / 确认」。确认后由调用方选分组，再批量写进「标签」列。
 * 选择态下长按删除暂停，免得误删。
 *
 * ## 显示时机由调用方决定
 *
 * 这个组件**不做**任何「该不该显示」的判断 —— 「输入框为空才显示、一打字就让位」
 * 那条规则写在 `SearchScreen` 的 if/else 链里，和联想词、结果列表排在一起才好读。
 *
 * @param selecting 选择态。
 * @param selected 选择态下已勾选的词。
 * @param onToggle 选择态下点胶囊。
 * @param onEnterSelect 点爱心键。
 * @param onCancelSelect 选择态的「取消」。
 * @param onConfirmSelect 选择态的「确认」。
 * @param onPick 普通态点胶囊 = 用它重搜。
 * @param onRemove 普通态长按胶囊 = 直接删（调用方负责弹提示）。
 * @param onClearAll 点「清空」= 调用方负责弹二次确认，**这里不直接清**。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchHistoryBlock(
    history: List<String>,
    selecting: Boolean,
    selected: Set<String>,
    onPick: (String) -> Unit,
    onToggle: (String) -> Unit,
    onEnterSelect: () -> Unit,
    onCancelSelect: () -> Unit,
    onConfirmSelect: () -> Unit,
    onRemove: (String) -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 展开是**一次性**的：+N 点掉之后不再有「收起」的入口 —— 列表自己可滚，
    // 收不收只是个观感问题，为一枚看得见的折叠按钮不值。
    var expanded by remember { mutableStateOf(false) }

    val collapsed = !selecting && !expanded && history.size > HISTORY_VISIBLE
    // ⚠️ 折叠时**最后一个位子让给 +N**，所以取 HISTORY_VISIBLE - 1 条：
    // 折叠态下摆出来的永远是 30 枚，不随历史多少跳。
    // 选择态下一律全展开 —— 要勾哪条都得看得见。
    val visible = when {
        selecting -> history
        collapsed -> history.take(HISTORY_VISIBLE - 1)
        else -> history
    }

    Column(modifier.fillMaxWidth()) {
        // `SectionHeader` 自带 Spacing.lg 水平边距，所以外层不能再加一次。
        // 它没有纵向留白，这里补上。
        SectionHeader(
            title = "搜索历史",
            modifier = Modifier.padding(top = Spacing.lg),
            action = {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (selecting) {
                        PillButton(
                            text = "取消",
                            onClick = onCancelSelect,
                            height = Sizes.ChipSmall,
                        )
                        PillButton(
                            text = "确认",
                            onClick = onConfirmSelect,
                            enabled = selected.isNotEmpty(),
                            // `PillButton` 的 enabled 只摘手势，置灰由调用方给（同 TagShelfTab）
                            modifier = Modifier.alpha(
                                if (selected.isEmpty()) DISABLED_ALPHA else 1f,
                            ),
                            height = Sizes.ChipSmall,
                        )
                    } else {
                        IconButtonSurface(
                            icon = Icons.Outlined.FavoriteBorder,
                            contentDescription = "收藏为标签",
                            onClick = onEnterSelect,
                        )
                        PillButton(
                            text = "清空",
                            icon = Icons.Outlined.DeleteOutline,
                            onClick = onClearAll,
                            height = Sizes.ChipSmall,
                        )
                    }
                }
            },
        )

        // ⚠️ 这层 verticalScroll **不是可选的**。
        //
        // 祖先链上没有任何可滚动节点（外层 Column 自己不滚，见 `SearchScreen`
        // 里那条注释）。长词在横屏 / 窄屏下能堆到 560dp 以上 —— 折叠态 30 枚就够越界，
        // 展开后（保留档位最高 50 条）只会更长，超出视口的部分会被直接裁掉，
        // 而且因为无处可滚，**永远够不着**。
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
                visible.forEach { term ->
                    HistoryChip(
                        term = term,
                        selected = selecting && term in selected,
                        onClick = if (selecting) ({ onToggle(term) }) else ({ onPick(term) }),
                        onLongClick = if (selecting) null else ({ onRemove(term) }),
                    )
                }
                if (collapsed) {
                    HistoryChip(
                        term = "+${history.size - visible.size}",
                        muted = true,
                        onClick = { expanded = true },
                    )
                }
            }
        }
    }
}

/**
 * 单条历史胶囊。骨架与详情页 `TagChip`、工具条那颗 `FilterChip` 同源：
 * `cardContainer` 底 + [AppShapes.Button] 胶囊 + `labelMedium` 文字。
 *
 * ⚠️ **底不能是 `surfaceContainerLow`** —— 那是内容卡那一档，深色主题下比这里暗一整档，
 * 同一屏里会明显比别的取值胶囊发暗（`TagChip` 那边踩过）。
 *
 * ⚠️ 用**没有 `onClick` 的 `Surface`** 再自己挂 `combinedClickable` ——
 * M3 `Surface` 的 `onClick` 重载没有长按槽位，这是拿到长按的唯一途径。
 * `combinedClickable` 默认取 `LocalIndication`，所以水波纹照旧；
 * `hapticFeedbackEnabled` 默认 true，长按会自动震一下，不用自己调 HapticFeedback。
 *
 * @param selected 选择态的勾选：只把文字与描边换成强调色，**不填色**（同 `TagChip`）。
 * @param onLongClick `null` = 这个胶囊没有长按（折叠态的「+N」、选择态）。
 * @param muted 行尾那个「+N」用。几何与其他胶囊完全一样（同详情页 `TagChip` 的处理），
 *   只把文字调淡一档 —— 它是「还有更多」的提示，不是一条历史。
 */
@Composable
private fun HistoryChip(
    term: String,
    onClick: () -> Unit,
    selected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    muted: Boolean = false,
) {
    Surface(
        modifier = Modifier
            // 与 `Sizes.ChipHeight` 取同一个值 —— 全 App 的 chip 都是这个高度
            .height(Sizes.ChipHeight)
            // 视觉 32dp / 触达 48dp —— M3 的 `FilterChip` 自己也是这么做的
            .minimumInteractiveComponentSize()
            // 宽度上限放在 `Surface` 上（而不是 `Text` 上），这样胶囊自己的左右 padding
            // 也算在额度里。不给上限的话，一个 60 字的搜索词会独占一整行，
            // 把后面几个短词全挤到下一行。
            .widthIn(max = Sizes.ChipMaxWidth)
            // 液态玻璃壳（浮在内容之上，没有独立源层）。
            .appGlass(
                shape = AppShapes.Button,
                bodyColor = MaterialTheme.colorScheme.cardContainer,
                minDimension = Sizes.ChipHeight,
            )
            // ⚠️ clip 必须在 combinedClickable **之前**：
            // Surface 的 shape 只画自己的底色，水波纹是 combinedClickable 的
            // indication 节点画在**自己的**节点边界内的 —— 不先裁的话，
            // 一个方角波纹会盖在圆角上。
            .clip(AppShapes.Button)
            .combinedClickable(
                onClick = onClick,
                onLongClickLabel = if (onLongClick != null) "删除这条搜索历史" else null,
                onLongClick = onLongClick,
            ),
        shape = AppShapes.Button,
        color = glassSolidColor(MaterialTheme.colorScheme.cardContainer),
        // ⚠️ 选中态**不能**过 `glassSolidBorder`：玻璃开着时它会把边框置空，
        // 结果只剩文字变色，选中态几乎看不出来（`TagChip` 那条注释同源）。
        border = if (selected) {
            BorderStroke(Sizes.Stroke, MaterialTheme.colorScheme.primary)
        } else {
            glassSolidBorder(
                BorderStroke(Sizes.Stroke, MaterialTheme.colorScheme.outlineVariant),
            )
        },
        contentColor = when {
            selected -> MaterialTheme.colorScheme.primary
            muted -> MaterialTheme.colorScheme.onSurfaceVariant
            else -> MaterialTheme.colorScheme.onSurface
        },
    ) {
        Row(
            modifier = Modifier.fillMaxHeight().padding(horizontal = Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = term,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
