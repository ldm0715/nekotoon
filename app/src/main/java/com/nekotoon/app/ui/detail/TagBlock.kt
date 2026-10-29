package com.nekotoon.app.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import com.nekotoon.app.ui.common.IconButtonSurface
import com.nekotoon.app.ui.common.LocalMorphFlight
import com.nekotoon.app.ui.common.MorphContent
import com.nekotoon.app.ui.common.PillButton
import com.nekotoon.app.ui.common.SectionTitle
import com.nekotoon.app.ui.common.TagChip
import com.nekotoon.app.ui.common.tagMorphKey
import com.nekotoon.app.ui.common.takeOff
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import kotlin.math.min

/** 折叠时最多显示几行。 */
private const val TAG_LINES = 2

/**
 * 详情页的标签区块：标题 + 最多 [TAG_LINES] 行胶囊 + 「展开」。
 *
 * ```
 * 标签                          [🔖]  展开
 * [榎本ひでひら] [全彩] [FullColor]
 * [空気系☆漢化] [中文] [巨乳] [短篇]
 * ```
 *
 * 点任一胶囊 = 用这个词去搜；右侧图标键进入收藏 / 选择态。
 *
 * ## 尺寸与行距：为什么是 32dp 胶囊 + 4dp 行距
 *
 * 胶囊可点，所以必须背 M3 的 `minimumInteractiveComponentSize()`：
 * 视觉高 32dp、**触达区 48dp，上下各 8dp 是透明的**。摆在 `FlowRow` 里，
 * 两行之间的**视觉**间距就是 8(触达) + [Spacing.xs](4) + 8(触达) = **20dp**，
 * 每行实际占 52dp。
 *
 * 这就是 `SearchHistoryBlock` 里那条注释记的现象 —— 那边 `spacedBy` 用
 * `Spacing.sm`，视觉间距 24dp。这里用 `Spacing.xs` 压到 20dp。再小就得动触达区，
 * 而 48dp 是「点得准不准」的下限，不能动。
 *
 * ⚠️ 别再把 [Sizes.ChipHeight] 改回 24dp（标签还不可点、纯展示的时候它曾经是 24dp）。
 * 那样触达区跟着缩到 24dp 就点不准；
 * 而如果想「24dp 视觉 + 48dp 触达」，行距反而还是 20dp（8+4+8），
 * 白白把胶囊做小一圈、可读性更差。
 *
 * ## 为什么要自己算换行
 *
 * 「前两行放得下几个」是折叠的前提。`FlowRow` 自己不肯说：它的 `overflow` 参数
 * 在 1.7 引入后**已经被官方弃用**（compose-ui 发布说明原话："The use of this
 * parameter has been deprecated"），只用 `maxLines` 则是悄悄裁掉，调用方无从知道
 * 有没有被裁 —— 那「展开」按钮就没法判断该不该出现。
 *
 * 所以这里用 `TextMeasurer` 量出每个标签的宽度，交给 [fitInLines] 自己算。
 * 那个函数是纯的，有单测。
 *
 * ## 右侧参差不齐是换行布局的固有形态
 *
 * 每行末尾的剩余空间填不平 —— 标签宽度不一，这是贪心换行的性质，不是 bug。
 *
 * @param onTagClick 点标签。调用方负责导航 —— 这个组件不碰 `NavController`。
 * @param onManageTags 进入收藏 / 选择态（右侧图标键）。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagBlock(
    tags: List<String>,
    onTagClick: (String) -> Unit,
    onManageTags: () -> Unit,
    modifier: Modifier = Modifier,
    /**
     * 折叠到 [TAG_LINES] 行 + 给「展开」。
     *
     * 宽屏下这块挪到首屏卡右边、高度由左列决定，那时它**自己在容器里滑** ——
     * 再叠一个「展开」就是两套「看更多」的机制，而且滑到底还剩几条根本看不出来。
     */
    collapsible: Boolean = true,
    /** 选择态：全部展开、只响应勾选，标题行换成 [取消] [确认]。 */
    selecting: Boolean = false,
    selectedTags: Set<String> = emptySet(),
    onTagToggle: (String) -> Unit = {},
    onCancelSelecting: () -> Unit = {},
    onConfirmSelecting: () -> Unit = {},
) {
    // 空数组整块不出现，和 detailMeta 的「缺项直接不出现」同一条原则
    if (tags.isEmpty()) return

    // 换一本作品要收起 —— 同一个 composable 实例会被复用，不 key 的话
    // 从标签多的那本划到标签少的这本会带着「已展开」的状态过来。
    // ⚠️ 必须是 `rememberSaveable` —— 点标签会 push 搜索页，本页当场离开组合，
    //    普通 `remember` 的展开状态会丢，返回时又收回去。
    var expanded by rememberSaveable(tags) { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        BoxWithConstraints {
            // 这一块自带 Spacing.lg 的左右页面边距（调用方从 `modifier` 传进来），
            // 这里拿到的就是真实可用宽
            val density = LocalDensity.current
            val availablePx = with(density) { maxWidth.toPx() }
            val gapPx = with(density) { Spacing.sm.toPx() }
            val paddingPx = with(density) { Spacing.md.toPx() }
            val maxChipPx = with(density) { Sizes.ChipMaxWidth.toPx() }
            // ⚠️ 和 `TagChip` 渲染时用的字号**必须同源** —— 这里量出来的宽度决定
            // 每行放得下几个，对不上就会出现「量得下、排不下」的错位。
            val labelStyle = MaterialTheme.typography.labelMedium
            val measurer = rememberTextMeasurer()

            /**
             * 一个胶囊占多宽：文字宽 + 左右内边距，再按 [Sizes.ChipMaxWidth] 截顶。
             *
             * 量出来的字宽和真正渲染的一致 —— 实测过：点「展开」后前两行的排布
             * 和收起时完全相同，说明这套估算没有偏大或偏小。
             */
            fun chipWidthOf(text: String): Float = min(
                measurer.measure(
                    text = AnnotatedString(text),
                    style = labelStyle,
                    maxLines = 1,
                ).size.width + paddingPx * 2,
                maxChipPx,
            )

            val widths = remember(tags, labelStyle, availablePx) {
                tags.map { chipWidthOf(it) }
            }

            // 不对「展开」按钮本身留位，只给行尾的 +N 指示胶囊留。
            //
            // N 会随 shown 变，而 N 的位数又影响胶囊宽度 —— 这是个环。不去迭代收敛，
            // 直接按最坏情况算：N 取 tags.size（实际一定更小），保留量必够。
            // 代价最多是多留一个字符的宽度。
            val reservePx = remember(tags, labelStyle, availablePx) {
                chipWidthOf("+${tags.size}") + gapPx
            }

            val fitCount = remember(widths, availablePx, gapPx) {
                fitInLines(widths, gapPx, availablePx, TAG_LINES)
            }
            val hasOverflow = fitCount < tags.size

            // 溢出时要重算一次，在最后一行给指示胶囊留出位置
            val shown = remember(fitCount, widths, availablePx, gapPx, reservePx, hasOverflow) {
                if (hasOverflow) {
                    fitInLines(widths, gapPx, availablePx, TAG_LINES, reservePx)
                } else {
                    fitCount
                }
            }

            // 一个都放不下也要给 1，否则这里会渲染出一个空的标签块。
            // 选择态下不分页：要勾哪颗都得看得见。
            val visible = if (selecting || !collapsible || expanded) {
                tags
            } else {
                tags.take(maxOf(shown, 1))
            }
            val hidden = tags.size - visible.size

            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                SectionTitle(
                    icon = Icons.Outlined.Sell,
                    text = "标签",
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (selecting) {
                            // 选择态：收起「收藏标签」与「展开」，只留这两个小动作
                            PillButton(
                                text = "取消",
                                onClick = onCancelSelecting,
                                height = Sizes.ChipSmall,
                            )
                            PillButton(
                                text = "确认",
                                onClick = onConfirmSelecting,
                                height = Sizes.ChipSmall,
                            )
                        } else {
                            // 小图标键，不跟标签抢视觉重心；展开仍是文字胶囊（它带方向箭头）
                            IconButtonSurface(
                                icon = Icons.Outlined.BookmarkAdd,
                                contentDescription = "收藏标签",
                                onClick = onManageTags,
                            )
                            // 没被裁就不出现 —— 一个点了没反应的「展开」比没有更糟
                            if (collapsible && hasOverflow) {
                                PillButton(
                                    text = if (expanded) "收起" else "展开",
                                    icon = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                    onClick = { expanded = !expanded },
                                    height = Sizes.ChipSmall,
                                )
                            }
                        }
                    }
                }

                FlowRow(
                    // 8dp 是 M3 规定的 chip 之间最小间距
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    val flight = LocalMorphFlight.current
                    visible.forEach { tag ->
                        if (selecting) {
                            TagChip(
                                text = tag,
                                selected = tag in selectedTags,
                                onClick = { onTagToggle(tag) },
                            )
                        } else {
                            // 形变用：这一颗在屏幕上的位置，点的那一刻交给 `MorphFlight`
                            var chipRect by remember { mutableStateOf<Rect?>(null) }
                            TagChip(
                                text = tag,
                                onClick = {
                                    // 先交出「从哪儿起飞」**再**导航（顺序不能反，见 `takeOff`）
                                    flight.takeOff(tagMorphKey(tag), MorphContent.Tag(tag), chipRect)
                                    onTagClick(tag)
                                },
                                onBoundsChanged = { chipRect = it },
                            )
                        }
                    }

                    // 行尾的「+N」：把最后一行留下的那块空白填上，
                    // 顺带告诉用户还藏着几个。展开后没有藏起来的东西，就不出现。
                    //
                    // ⚠️ `collapsible = false` 时也**不能出现**：那时 `visible` 就是全部，
                    // `hidden` 恒为 0，而 `hasOverflow` 仍按 [TAG_LINES] 算 ——
                    // 漏掉这一条就会画出一个「+0」（踩过）。
                    if (collapsible && !expanded && hasOverflow && !selecting) {
                        TagChip(
                            text = "+$hidden",
                            muted = true,
                            onClick = { expanded = true },
                        )
                    }
                }
            }
        }
    }
}

/**
 * 在一行宽 [available] 内按 [gap] 贪心排列宽度为 [widths] 的元素，
 * 返回**前 [maxLines] 行能放下的元素个数**。
 *
 * 贪心规则就是 `FlowRow` 的规则：每行的第一个元素不看 [gap]，
 * 放不下就换行。单个元素比整行还宽时仍然独占一行（返回 1 而不是 0）——
 * 返回 0 会让调用方渲染出一个空的标签块。
 *
 * 单独抽成纯函数是为了能单测：Compose 侧拿不到「这一行还能不能塞下下一个」，
 * 而 `FlowRow` 的 `overflow` 参数已被官方弃用，自己算反而可控。
 *
 * @param widths 元素宽度，单位与 [available] / [gap] 一致（px）
 * @param reservedOnLastLine 只在**第 [maxLines] 行**扣掉的宽度，给行尾的
 *   「+N」指示胶囊留位。其余各行不受影响。默认 0 = 不留位。
 *   前 [maxLines]−1 行永远不扣，所以它不会把第一行也挤掉。
 * @return 能放下的元素个数，范围 `0..widths.size`
 */
internal fun fitInLines(
    widths: List<Float>,
    gap: Float,
    available: Float,
    maxLines: Int,
    reservedOnLastLine: Float = 0f,
): Int {
    if (maxLines <= 0 || available <= 0f) return 0

    var line = 1
    var used = 0f
    var count = 0

    for (w in widths) {
        // 最后一行的可用宽要扣掉给指示胶囊留的那块
        val limit = if (line == maxLines) available - reservedOnLastLine else available

        when {
            // 每行的第一个元素不看 gap，也不因为「比整行还宽」而换行 ——
            // 换行也解决不了它超宽，只会白白多占一行（`maxLines = 1` 时甚至会把
            // 唯一的元素挤掉，返回 0）。
            used == 0f -> used = w
            used + gap + w <= limit -> used += gap + w
            else -> {
                line++
                if (line > maxLines) return count
                used = w
            }
        }
        count++
    }
    return count
}
