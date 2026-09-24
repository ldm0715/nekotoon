package com.nekotoon.app.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import kotlin.math.roundToInt

/**
 * 整块加载态，走 M3 Expressive 的 loading indicator（形体在七种形状之间变形）。
 * 全 App 的整屏 / 整块加载都从这里出。
 *
 * ⚠️ `LoadMoreRow` / `ReaderPageImage` / 测速那几个小转圈**不在其列** ——
 * 它们是图内 / 行内的局部状态，尺寸小、位置紧。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LoadingBox(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        LoadingIndicator()
    }
}

/**
 * 错误态。**主句用常规色，不用红色正文。**
 *
 * 原来是一整段 `colorScheme.error` 的红字 —— 文案一长（`接口返回错误（code=429）：…`）
 * 满屏红字就很难看。现在红色只留在图标上，够醒目又不刺眼。
 *
 * [UiError] 的 `detail`（`code=` / `HTTP` / 异常名那些原始判据）默认收起 ——
 * 平时不该拿这些字去打扰用户，但排障时又非看不可，所以留一枚「详情」。
 * 两者都不能省，见 [UiError] 的说明。
 *
 * 重试键是**常驻**的：失败大多是网络一侧的临时状况，用户重试一次往往就好了，
 * 所以不把「重试」藏进详情里。
 */
@Composable
fun ErrorBox(
    error: UiError,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val detail = error.detail
    var showDetail by rememberSaveable(detail) { mutableStateOf(false) }

    StateLayout(
        modifier = modifier,
        icon = Icons.Outlined.ErrorOutline,
        iconTint = MaterialTheme.colorScheme.error,
        title = error.message,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                SecondaryButton(onClick = onRetry) { Text("重试") }

                // 没有详情可看时整枚按钮不出现 —— 摆一个点了没反应的「详情」是骗人
                if (detail != null) {
                    AppTextButton(onClick = { showDetail = !showDetail }) {
                        Text(if (showDetail) "收起" else "详情")
                    }
                }
            }

            // 详情在按钮**下面**：展开不该让按钮挪位置
            if (showDetail && detail != null) {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/**
 * 空态。四层：**图形 → 主句 → 说明 → 动作**。
 *
 * ⚠️ 统一之前这里只有一个 `text` 参数，调用方把「这是什么状态」和「怎么让它不空」
 * 压进同一个字符串、靠 `\n\n` 分段、同字号同颜色 —— 读者得自己分辨哪句是哪句。
 * 那才是空态读起来「生硬」的真正原因，换更活泼的词治不了。**别把两个参数合回去。**
 *
 * ⚠️ [icon] 与 [title] **必填**：图形是这个组件的主视觉，也是区分「没有收藏」和
 * 「没有浏览记录」的唯一标记（参照实现 AVBox 六个空态共用一个图标，等于没给）。
 *
 * [action] 是个槽位而不是 `label + onClick`：动作该用实心还是描边由调用方定
 * （引导去别处是主色实心，就地刷新是描边），按钮本身仍只能从 `Buttons.kt` 取。
 */
@Composable
fun EmptyBox(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    /** 次句：怎么让它不空。写「出路」，不要重复主句已经说过的状态。 */
    description: String? = null,
    action: (@Composable () -> Unit)? = null,
) {
    StateLayout(
        modifier = modifier,
        icon = icon,
        iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
        title = title,
        description = description,
        content = action,
    )
}

/**
 * 空态与错误态共用的骨架。**两者只差图标颜色、有没有详情、按钮是什么**，
 * 排版必须完全一致 —— 否则同一个 App 里会出现两套「居中一块内容」的间距。
 *
 * ## 居中于**窗口**，不是居中于「剩下的那块」
 *
 * 这几个组件总是被摆在 chrome 下面（工具条 / tab 行 / 首页表头）。只在这一块里居中，
 * 视觉重心就会整体下移 —— chrome 有多高就低一半：首页表头 + tab 行那里最狠，
 * 下载页没有 chrome 反而正好。而 chrome 的高度本组件**算不出来**：各页不同，有的还是
 * **父组件**加的（首页表头在 `HomeScreen`，不在 pane 里）。
 *
 * 所以量一次自己离窗口顶有多远，把「窗口中心 − 自己的中心」补成位移。
 * ⚠️ 必须是 `offset {}`（lambda 版）：它只改绘制位置、不改尺寸，`onGloballyPositioned`
 * 不会被自己再触发，不存在「量 → 挪 → 再量」的死循环。
 */
@Composable
private fun StateLayout(
    modifier: Modifier,
    icon: ImageVector,
    iconTint: Color,
    title: String,
    description: String? = null,
    content: (@Composable () -> Unit)? = null,
) {
    var shift by remember { mutableFloatStateOf(0f) }
    val windowHeight = LocalWindowInfo.current.containerSize.height

    Box(
        modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                shift = windowHeight / 2f -
                    (coords.positionInWindow().y + coords.size.height / 2f)
            }
            // 左右 28dp：说明句不设宽度上限，靠这个内边距收窄（屏宽 363 减掉后约 307dp）
            .padding(Spacing.xxl),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.offset { IntOffset(0, shift.roundToInt()) },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.lg),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(Sizes.EmptyArtwork),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                )
                if (description != null) {
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            content?.invoke()
        }
    }
}

/** 列表底部的「加载下一页」指示。 */
@Composable
fun LoadMoreRow(loading: Boolean, hasMore: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier.fillMaxSize().padding(Spacing.lg),
        contentAlignment = Alignment.Center,
    ) {
        when {
            loading -> CircularProgressIndicator(strokeWidth = 2.dp)
            !hasMore -> Text(
                "没有更多了",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
