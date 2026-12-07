package com.nekotoon.app.ui.common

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
import com.nekotoon.app.ui.theme.LocalUiStyle
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.isClean

/**
 * 页面顶栏：可选返回键、标题与右侧动作。由设置主页与全部设置二级页共用，
 * 标题统一为 `headlineSmall`（24sp）；设置主页传入 `onBack = null`。
 *
 * ⚠️ 高度固定为 [Sizes.TouchTarget]（48dp），不因是否含返回键而变化。否则设置主页与
 * 二级页的标题纵向位置存在差异，切换页面时标题会发生位移。下方另留 [Spacing.md] 空白：
 * 顶栏紧贴第一张卡片时，标题看起来像卡片的附注而不是这一页的标题。
 *
 * ## 按钮走 [IconButtonSurface]
 *
 * 返回键与图标型动作都是 **32dp 圆形图标键**（底 `cardContainer` + `outlineVariant` 细描边），
 * 与 `ListToolbar` 那排键、下载页浮起舱**同一个件**。原先这里是裸 `IconButton` ——
 * 一排按钮只有顶栏这一处没有底，和全 App 的图标键不是一个长相。
 *
 * ⚠️ 左缘留白因此取 [Spacing.sm]（8dp）而不是 [Spacing.xs]：`IconButtonSurface` 的 48dp 槽位里
 * 32dp 的圆底居中、两侧各内缩 8dp，**8 + 8 = 16dp 才让圆底的左缘落在页面 16dp 竖线上**
 * —— 与工具栏的筛选胶囊同一条线。（以前那句注释按的是「箭头图标」的边，不是「底」的边。）
 *
 * ⚠️ 采用普通 `Row` 而非 `TopAppBar`：外层 `Scaffold` 已将状态栏高度让给内容区，
 * 二级页也通过 `pageChrome()` 处理系统栏，再嵌套 `TopAppBar` 会重复计算内边距。
 *
 * 不实现 AVBox 的滚动折叠效果：设置页滚动距离较短，收益不足以抵偿修改 `AppNav`
 * 两层结构的代价。
 *
 * @param title 传 `null` 时不显示标题，用于详情页等标题已置于内容区的场景。
 * @param actions 右侧动作区。图标型动作请一律用 [IconButtonSurface]；文字型动作不受此限。
 */
@Composable
fun AppTopBar(
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    title: String? = null,
    /**
     * 标题透明度。目前只有投稿者页用：滚动收起后名字才淡入顶栏，
     * 展开态的名字在页面头部，顶栏不必重复。其余页面保持默认 1。
     */
    titleAlpha: Float = 1f,
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    val clean = LocalUiStyle.current.isClean
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = Sizes.TouchTarget)
            .padding(
                // 简洁档返回键是 40dp 圆钮，左侧直接贴 16dp 页面竖线；Material 档 30dp 圆底在 40dp 槽位里内缩 5dp，取 12dp。
                start = if (onBack == null || clean) Spacing.lg else Spacing.md,
                end = if (clean) Spacing.lg else Spacing.md,
                bottom = Spacing.md,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButtonSurface(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "返回",
                onClick = onBack,
                size = if (clean) Sizes.IconButtonSlot else Sizes.ChipHeight,
                iconSize = if (clean) Sizes.IconBar else Sizes.IconRow,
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
                    .padding(start = when {
                        onBack == null -> 0.dp
                        clean -> Spacing.md
                        else -> Spacing.xs
                    })
                    .alpha(titleAlpha),
            )
        }

        actions?.invoke(this)
    }
}
