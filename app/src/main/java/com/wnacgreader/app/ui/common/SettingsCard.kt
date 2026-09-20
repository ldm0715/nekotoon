package com.wnacgreader.app.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.wnacgreader.app.ui.theme.Sizes
import com.wnacgreader.app.ui.theme.Spacing
import com.wnacgreader.app.ui.theme.cardContainer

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

private fun shapeFor(position: SettingsCardPosition): Shape = when (position) {
    SettingsCardPosition.SINGLE -> RoundedCornerShape(28.dp)
    SettingsCardPosition.FIRST -> RoundedCornerShape(
        topStart = 28.dp,
        topEnd = 28.dp,
        bottomEnd = 4.dp,
        bottomStart = 4.dp,
    )

    SettingsCardPosition.MIDDLE -> RoundedCornerShape(4.dp)
    SettingsCardPosition.LAST -> RoundedCornerShape(
        topStart = 4.dp,
        topEnd = 4.dp,
        bottomEnd = 28.dp,
        bottomStart = 28.dp,
    )
}

/**
 * 整卡禁用时的透明度。取自 AVBox。
 *
 * ⚠️ 与行内文字的 `0.38` 档不同：该档仅降低文字透明度，本档降低整张卡片。
 * 不得应用于整行，否则行首的彩色图标底会被一并冲淡（见 [SettingsRowShell]）。
 */
internal const val DisabledCardAlpha = 0.45f

/**
 * 设置页的单张卡片：形状与底色（`surfaceContainerLow`）。取自 AVBox。
 *
 * ⚠️ 本组件不含左右边距，页面边距由调用方提供，因此必须置于通栏父容器内。
 *
 * ⚠️ 行组件不绘制底色，底色的唯一来源是本组件的 `Surface`。该 `Surface` 同时将
 * 子元素裁剪到卡片形状，涟漪效果因此与圆角一致。
 *
 * 底色取 `cardContainer`（= `surfaceBright`）以对齐 AVBox：深色下卡片会较页面底浮起。
 *
 * @param position 该行在分组内的位置。单行分组传 [SettingsCardPosition.SINGLE]。
 */
@Composable
fun SettingsCard(
    position: SettingsCardPosition,
    modifier: Modifier = Modifier,
    color: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shapeFor(position),
        color = color ?: MaterialTheme.colorScheme.cardContainer,
    ) {
        Column(content = content)
    }
}

/**
 * 一组卡片的容器：`Column` 与卡片间 2dp 间隙。取自 AVBox。
 *
 * ⚠️ `title` 应始终传 `null`。AVBox 全部设置页（含二级页）均不绘制组标题，
 * 分区标题由 [SettingsHeaderCard] 置于组内第一张卡片。组间间距由页面级
 * `Arrangement.spacedBy(Spacing.xxl)` 提供。
 */
@Composable
fun SettingsGroup(
    title: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.hairline),
    ) {
        if (title != null) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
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
 * 自带内边距与最小行高：其内容不是行组件，不会自行撑开。几何取自 AVBox
 * `ThemeSettingsPage` 的 `ThemeCard`（最小 64dp、内边距 16/12、垂直居中），
 * 以与相邻的行卡片等高。
 *
 * ⚠️ 不得用于包裹 [SettingsRow] / [SettingsSwitchRow] / [SettingsOptionRow]：
 * 这些行组件自带行高与内边距，重复包裹会产生嵌套卡片。
 *
 * @param enabled 传 `false` 时整卡降至 [DisabledCardAlpha]。该档仅适用于非行内容。
 */
@Composable
fun SettingsContentCard(
    position: SettingsCardPosition,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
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
                .padding(horizontal = Spacing.lg, vertical = Spacing.md),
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
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            action?.invoke()
        }
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
