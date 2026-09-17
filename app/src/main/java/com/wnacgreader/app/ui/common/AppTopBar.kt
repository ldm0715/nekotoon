package com.wnacgreader.app.ui.common

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.wnacgreader.app.ui.theme.Spacing

/**
 * 二级页顶栏：返回 + 可选标题 + 可选右侧动作。
 *
 * ## 为什么是普通 `Row` 而不是 `TopAppBar`
 *
 * 外层 `AppNav` 的 `Scaffold` 没有 `topBar`，它会把状态栏高度作为 `inner` 内边距
 * 让给 `NavHost`（`NavHost(Modifier.padding(inner))`）。页面里再套一个 `TopAppBar`
 * 会拿到**第二份**状态栏内边距，顶部凭空多空一条。
 * 普通 `Row` 不碰 window insets，也就没有这个问题。
 *
 * @param title 传 `null` 就不显示标题 —— 详情页就是这样，作品标题在内容区里
 *   已经是 `titleLarge`，顶栏再来一个会打架。
 */
@Composable
fun AppTopBar(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.xs, vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
        }

        if (title == null) {
            Spacer(Modifier.weight(1f))
        } else {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = Spacing.xs),
            )
        }

        actions?.invoke(this)
    }
}
