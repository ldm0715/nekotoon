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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import com.nekotoon.app.ui.common.LocalMorphFlight
import com.nekotoon.app.ui.common.MorphContent
import com.nekotoon.app.ui.common.SectionActionLink
import com.nekotoon.app.ui.common.TagChip
import com.nekotoon.app.ui.common.rememberTagFlowLayout
import com.nekotoon.app.ui.common.tagMorphKey
import com.nekotoon.app.ui.common.takeOff
import com.nekotoon.app.ui.theme.Spacing

/** 折叠时最多显示几行。 */
private const val TAG_LINES = 2

/**
 * 详情页的标签区块。标题行按权限展示添加、纠错与收藏入口。
 * 收藏选择期间只显示取消与确认。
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
 * 所以这里用 `TextMeasurer` 量出每个标签的宽度，交给 [rememberTagFlowLayout] 自己算。
 * 底层的 `fitInLines` 是纯函数，有单测。
 *
 * ## 右侧参差不齐是换行布局的固有形态
 *
 * 每行末尾的剩余空间填不平 —— 标签宽度不一，这是贪心换行的性质，不是 bug。
 *
 * @param onTagClick 点标签。调用方负责导航 —— 这个组件不碰 `NavController`。
 * @param onManageTags 进入收藏选择态。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagBlock(
    tags: List<String>,
    onTagClick: (String) -> Unit,
    onManageTags: () -> Unit,
    modifier: Modifier = Modifier,
    onAddTags: (() -> Unit)? = null,
    onCorrect: (() -> Unit)? = null,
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
    if (tags.isEmpty() && onAddTags == null && onCorrect == null) return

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
            val layout = rememberTagFlowLayout(
                tags = tags,
                availableWidth = maxWidth,
                maxLines = TAG_LINES,
            )
            val hasOverflow = layout.hasOverflow

            // 一个都放不下也要给 1，否则会渲染出空的标签块；选择态一律全展开
            val visible = if (selecting || !collapsible || expanded) {
                tags
            } else {
                tags.take(maxOf(layout.shownCount, 1))
            }
            val hidden = tags.size - visible.size

            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("标签", style = MaterialTheme.typography.titleMedium)
                    FlowRow(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.xs, Alignment.End),
                    ) {
                        if (selecting) {
                            SectionActionLink(
                                text = "取消",
                                onClick = onCancelSelecting,
                            )
                            SectionActionLink(
                                text = "确认",
                                onClick = onConfirmSelecting,
                                emphasized = true,
                            )
                        } else {
                            if (onAddTags != null) {
                                SectionActionLink("添加标签", onClick = onAddTags, emphasized = true)
                            }
                            if (onCorrect != null) {
                                SectionActionLink(if (tags.isEmpty()) "申请重命名" else "纠错", onClick = onCorrect)
                            }
                            if (tags.isNotEmpty()) {
                                SectionActionLink("收藏标签", onClick = onManageTags)
                            }
                            if (collapsible && hasOverflow) {
                                SectionActionLink(
                                    text = if (expanded) "收起" else "展开",
                                    icon = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                    onClick = { expanded = !expanded },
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
