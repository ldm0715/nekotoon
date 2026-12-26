package com.nekotoon.app.ui.common

import com.nekotoon.app.ui.theme.tabletLayout
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing

/**
 * 二级页统一顶栏：40dp 圆形玻璃返回键 + `headlineSmall` 标题 + 右侧动作区。
 *
 * 采用普通 `Row` 而非 `TopAppBar`：外层 `pageChrome()` 已处理系统栏，避免重复计算 insets。
 */
@Composable
fun AppTopBar(
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    title: String? = null,
    titleAlpha: Float = 1f,
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = Sizes.TouchTarget)
            .padding(
                start = Spacing.lg,
                end = Spacing.lg,
                top = if (tabletLayout) Spacing.sm else 0.dp,
                bottom = if (tabletLayout) Spacing.xs else Spacing.md,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButtonSurface(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "返回",
                onClick = onBack,
                size = Sizes.IconButtonSlot,
                iconSize = Sizes.IconBar,
            )
        }

        if (title == null) {
            Spacer(Modifier.weight(1f))
        } else {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = if (onBack == null) 0.dp else Spacing.md)
                    .alpha(titleAlpha),
            )
        }

        actions?.invoke(this)
    }
}

/** 使用独立滚动容器的设置页与通用设置页保持相同的顶栏下间距。 */
@Composable
internal fun SettingsTopBar(
    onBack: () -> Unit,
    title: String,
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    AppTopBar(
        modifier = if (tabletLayout) Modifier.padding(bottom = Spacing.lg) else Modifier,
        onBack = onBack,
        title = title,
        actions = actions,
    )
}
