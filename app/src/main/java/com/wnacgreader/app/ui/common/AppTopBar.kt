package com.wnacgreader.app.ui.common

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.unit.dp
import com.wnacgreader.app.ui.theme.Sizes
import com.wnacgreader.app.ui.theme.Spacing

/**
 * 页面顶栏：可选返回键、标题与右侧动作。由设置主页与全部设置二级页共用，
 * 标题统一为 `headlineSmall`（24sp）；设置主页传入 `onBack = null`。
 *
 * ⚠️ 高度固定为 [Sizes.TouchTarget]（48dp），不因是否含返回键而变化。否则设置主页与
 * 二级页的标题纵向位置存在差异，切换页面时标题会发生位移。下方另留 [Spacing.md] 空白：
 * 顶栏紧贴第一张卡片时，标题看起来像卡片的附注而不是这一页的标题。
 *
 * ⚠️ 采用普通 `Row` 而非 `TopAppBar`：外层 `Scaffold` 已将状态栏高度让给内容区，
 * 二级页也通过 `pageChrome()` 处理系统栏，再嵌套 `TopAppBar` 会重复计算内边距。
 *
 * 不实现 AVBox 的滚动折叠效果：设置页滚动距离较短，收益不足以抵偿修改 `AppNav`
 * 两层结构的代价。
 *
 * @param title 传 `null` 时不显示标题，用于详情页等标题已置于内容区的场景。
 */
@Composable
fun AppTopBar(
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    title: String? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = Sizes.TouchTarget)
            // 含返回键时外缘留 4dp：IconButton 自带 12dp 内边距，箭头的视觉左边缘恰好位于 16dp
            .padding(
                start = if (onBack == null) Spacing.lg else Spacing.xs,
                end = Spacing.xs,
                // 在 heightIn 之后，故不压缩 48dp 的触达区，只是把整条顶栏撑高
                bottom = Spacing.md,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
            }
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
                    .padding(start = if (onBack == null) 0.dp else Spacing.xs),
            )
        }

        actions?.invoke(this)
    }
}
