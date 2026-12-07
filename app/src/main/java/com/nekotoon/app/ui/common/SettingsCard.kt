package com.nekotoon.app.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.LocalUiStyle
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.cardContainer
import com.nekotoon.app.ui.theme.isClean
import com.nekotoon.app.ui.theme.styleRoundedShape

/**
 * 一行在分组内的位置。取自 AVBox。
 *
 * 一组卡片呈「外圈大圆角、内部近直角」，圆角需依据位置计算，故由调用方指定。
 *
 * ⚠️ 在分组内插入或删除行时，必须同步调整相邻行的位置。遗漏会导致该组圆角异常，
 * 例如中间行误用 `LAST` 会在分组中央产生大圆角。动态列表使用 [settingsCardPosition]。
 */
enum class SettingsCardPosition {
    SINGLE,
    FIRST,
    MIDDLE,
    LAST,
}

/**
 * 依据序号计算位置，用于**数量在运行期才能确定**的分组。
 *
 * 静态分组应直接书写字面量：行数可数，比 `(index, count)` 更直观。
 */
fun settingsCardPosition(index: Int, count: Int): SettingsCardPosition = when {
    count <= 1 -> SettingsCardPosition.SINGLE
    index == 0 -> SettingsCardPosition.FIRST
    index == count - 1 -> SettingsCardPosition.LAST
    else -> SettingsCardPosition.MIDDLE
}

@Composable
private fun shapeFor(position: SettingsCardPosition): Shape {
    val outer = AppShapes.GroupCardCorner
    val inner = if (LocalUiStyle.current.isClean) 0.dp else AppShapes.GroupCardInnerCorner
    return when (position) {
        SettingsCardPosition.SINGLE -> styleRoundedShape(
            topStart = outer,
            topEnd = outer,
            bottomEnd = outer,
            bottomStart = outer,
        )

        SettingsCardPosition.FIRST -> styleRoundedShape(
            topStart = outer,
            topEnd = outer,
            bottomEnd = inner,
            bottomStart = inner,
        )

        SettingsCardPosition.MIDDLE -> styleRoundedShape(
            topStart = inner,
            topEnd = inner,
            bottomEnd = inner,
            bottomStart = inner,
        )

        SettingsCardPosition.LAST -> styleRoundedShape(
            topStart = inner,
            topEnd = inner,
            bottomEnd = outer,
            bottomStart = outer,
        )
    }
}

internal const val DisabledCardAlpha = 0.45f

@Composable
fun SettingsCard(
    position: SettingsCardPosition,
    modifier: Modifier = Modifier,
    color: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val clean = LocalUiStyle.current.isClean
    val showTopDivider = clean &&
        (position == SettingsCardPosition.MIDDLE || position == SettingsCardPosition.LAST)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shapeFor(position),
        color = color ?: MaterialTheme.colorScheme.cardContainer,
    ) {
        Column {
            if (showTopDivider) {
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = Spacing.lg),
                    thickness = Spacing.divider,
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
            }
            content()
        }
    }
}

@Composable
fun SettingsGroup(
    title: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val gap = if (LocalUiStyle.current.isClean) 0.dp else Spacing.hairline
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        if (title != null) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(
                    start = Spacing.lg,
                    end = Spacing.lg,
                    bottom = Spacing.sm,
                ),
            )
        }
        content()
    }
}

/**
 * 用于承载**非行内容**的卡片：色板、占用条、按钮组、进度块等。
 *
 * 自带内边距与最小行高：其内容不是行组件，不会自行撑开。最小 [Sizes.SettingsRowMin]、
 * 左右 16dp、**上下 8dp**、垂直居中。
 *
 * ⚠️ 上下取 8dp 而不是 12dp，是为了让**每一种**内容卡都正好落在 64dp：
 * 行卡片本身就 64dp，而内容卡的实测高度是 `max(64, 内容 + 2×上下)`——
 * 上下 12dp 时，「一个 48dp 的图标按钮」那种头卡（线路页的 ↻ / ↺）会撑到 **72dp**，
 * 比它下面那组行高出 8dp，看着就是「这张莫名其妙大了一截」。
 * 8dp 让 48dp 的内容正好得 64dp，标题型内容则由 64dp 下限兜住。
 *
 * ⚠️ 不得用于包裹 [SettingsRow] / [SettingsSwitchRow] / [SettingsOptionRow]：
 * 这些行组件自带行高与内边距，重复包裹会产生嵌套卡片。
 *
 * @param verticalPadding 上下内边距。默认 [Spacing.sm]（见上一条：让 48dp 的内容
 *   正好落在 64dp）。**主题页传 [Spacing.lg]**，那几页装的是一整块控件（分段控件、
 *   色卡网格、风格胶囊），元素本身不改，靠卡片自身变高来留出余量。
 * @param enabled 传 `false` 时整卡降至 [DisabledCardAlpha]。该档仅适用于非行内容。
 */
@Composable
fun SettingsContentCard(
    position: SettingsCardPosition,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    verticalPadding: Dp = Spacing.sm,
    color: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    SettingsCard(
        position = position,
        modifier = modifier.then(if (enabled) Modifier else Modifier.alpha(DisabledCardAlpha)),
        color = color,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Sizes.SettingsRowMin)
                .padding(horizontal = Spacing.lg, vertical = verticalPadding),
            verticalArrangement = Arrangement.Center,
            content = content,
        )
    }
}

/**
 * 组内第一张卡片：分区标题，可附副标题与右侧动作。
 *
 * 取代了将标题绘制在卡片外部的旧做法。较长的说明文字应放入 `subtitle`，
 * 不得常驻于行内。
 *
 * ⚠️ 标题与副标题用的是与行组件**同一对** [RowTitle] / [RowSubtitle]，
 * 不要在这里另写一套 `Text`：早先那版副标题紧贴标题（间距 0dp），
 * 而页面上其它行的说明都是 4dp，两者挨着看就露馅。
 *
 * @param action 标题右侧的动作，如测速按钮、重置按钮、说明图标。
 */
@Composable
fun SettingsHeaderCard(
    position: SettingsCardPosition,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    action: (@Composable () -> Unit)? = null,
) {
    SettingsContentCard(position = position, modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                RowTitle(title = title, enabled = true)
                if (!subtitle.isNullOrBlank()) {
                    RowSubtitle(text = subtitle, enabled = true)
                }
            }
            action?.invoke()
        }
    }
}
