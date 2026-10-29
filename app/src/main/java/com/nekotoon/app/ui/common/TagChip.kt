package com.nekotoon.app.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.style.TextOverflow
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.appGlass
import com.nekotoon.app.ui.theme.cardContainer
import com.nekotoon.app.ui.theme.glassSolidBorder
import com.nekotoon.app.ui.theme.glassSolidColor

/**
 * 标签胶囊。详情页标签区与书架「标签」列的**唯一实现** —— 两处必须长得一样。
 *
 * 骨架与 `SearchHistoryBlock.HistoryChip` 同源（`AppShapes.Button` 胶囊 +
 * `labelMedium` 文字 + 左右 12dp 内边距 + `minimumInteractiveComponentSize` 的 48dp 触达区），
 * 底与描边取**全 App 的「取值胶囊」**那一套：`cardContainer` + `outlineVariant`。
 *
 * ⚠️ 用**没有 `onClick` 的 `Surface`** 再自己挂手势 —— `clip` 必须在手势之前，
 * 否则方形水波纹会盖在圆角上。
 *
 * @param muted 详情页行尾那个「+N」用：底色和几何不变，只把文字调淡一档。
 * @param selected 选择态：只把文字与描边换成强调色，**不填色** —— 体色一填这块就不是玻璃了。
 * @param onBoundsChanged 详情页点标签要「从这一颗飞到搜索页」，需要它在窗口里的位置。
 *   不传就不量。
 */
@Composable
fun TagChip(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    muted: Boolean = false,
    selected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    onBoundsChanged: ((Rect?) -> Unit)? = null,
) {
    val clickModifier = if (onLongClick != null) {
        Modifier.combinedClickable(
            onLongClickLabel = onLongClickLabel,
            onLongClick = onLongClick,
            onClick = onClick,
        )
    } else {
        Modifier.clickable(onClick = onClick)
    }

    Surface(
        modifier = modifier
            // 与 `Sizes.ChipHeight` 取同一个值 —— 全 App 的可点胶囊都是这个高度
            .height(Sizes.ChipHeight)
            .then(
                if (onBoundsChanged != null) {
                    // 量**可见**的那 32dp（`height` 会把 `minimumInteractiveComponentSize`
                    // 想撑到 48dp 的槽位夹回去）
                    Modifier.onGloballyPositioned { onBoundsChanged(it.boundsInWindow()) }
                } else {
                    Modifier
                },
            )
            // 视觉 32dp / 触达 48dp —— 顺序不能反，反了会被上面的 height 夹回去
            .minimumInteractiveComponentSize()
            .widthIn(max = Sizes.ChipMaxWidth)
            // 液态玻璃壳（它浮在页面内容之上，没有独立源层）。
            .appGlass(
                shape = AppShapes.Button,
                bodyColor = MaterialTheme.colorScheme.cardContainer,
                minDimension = Sizes.ChipHeight,
            )
            .clip(AppShapes.Button)
            .then(clickModifier),
        shape = AppShapes.Button,
        // 底与描边取全 App「取值胶囊」那一套（同 `ListToolbar` 的筛选胶囊、
        // `SelectionCountPill`、`IconButtonSurface`）：`cardContainer` + `outlineVariant`。
        //
        // ⚠️ 不能是 `surfaceContainerLow` —— 那是**内容卡**那一档（`AlbumCard` 在用），
        // 深色主题下比这里暗一整档，标签会明显比别处的胶囊发暗。
        color = glassSolidColor(MaterialTheme.colorScheme.cardContainer),
        // ⚠️ 选中态的描边**不能**再过 `glassSolidBorder`：玻璃开着时它会把边框置空
        // （玻璃自带的边饰顶替描边），结果只剩文字变色，选中态几乎看不出来。
        // 未选中仍走它，让玻璃自己画边。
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
                text = text,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
