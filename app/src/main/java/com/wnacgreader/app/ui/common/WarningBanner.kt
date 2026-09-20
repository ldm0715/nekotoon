package com.wnacgreader.app.ui.common

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.wnacgreader.app.ui.theme.AppShapes
import com.wnacgreader.app.ui.theme.Sizes
import com.wnacgreader.app.ui.theme.Spacing

/**
 * 一条告警的强度。
 *
 * 两档都是告警，区别只在**要不要一直喊**：
 * - [Warning]：出事了（限速、全不可达）。红底，只在真触发时出现。
 * - [Caution]：**常驻**的提醒（比如"反复测速容易封禁"）。用应用自己的强调色容器，
 *   同样是一整块色底（醒目），但不会让人以为出了问题 ——
 *   常驻的红底会变成墙纸，用户就再也不看了。
 */
enum class NoticeTone { Warning, Caution }

/**
 * 页面顶部的**醒目**提示条：一整块色底 + 图标 + 正文级文字。
 *
 * ## 为什么不是 `SectionStatusText` 那种一行小字
 *
 * 之前限速的提示用的就是 `bodySmall` + `onSurfaceVariant` 那一行 ——
 * 那在视觉上和正文的说明文字完全同级，**用户根本不会注意到**。
 * 而「你再点下去就会更糟」这种信息，看不见就等于没写。
 *
 * 所以这里用**色底**而不是**彩色文字**：色底是一整块**面积**，扫一眼就看见；
 * 换个文字颜色只是让它混在文字里换个色，照样不显眼。
 *
 * 两条都配 `bodyMedium`（正文级）而不是 `bodySmall`（说明级），
 * 让它读起来是内容而不是脚注。
 *
 * ## 用它的时候想清楚是哪一档
 *
 * **[Warning] 不要常驻** —— 常驻红底会变成墙纸。它只在真的出错时出现。
 * 常驻的提醒一律用 [Caution]。
 *
 * @param icon 默认警告三角。传 `Icons.Outlined.Info` 之类会让它读起来像"说明"，
 *   那就失去"这是告警"的信号了。
 */
@Composable
fun WarningBanner(
    text: String,
    modifier: Modifier = Modifier,
    tone: NoticeTone = NoticeTone.Warning,
    icon: ImageVector = Icons.Outlined.WarningAmber,
) {
    val container = when (tone) {
        NoticeTone.Warning -> MaterialTheme.colorScheme.errorContainer
        NoticeTone.Caution -> MaterialTheme.colorScheme.secondaryContainer
    }
    val content = when (tone) {
        NoticeTone.Warning -> MaterialTheme.colorScheme.onErrorContainer
        NoticeTone.Caution -> MaterialTheme.colorScheme.onSecondaryContainer
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        shape = AppShapes.Card,
        color = container,
        contentColor = content,
    ) {
        Row(
            modifier = Modifier.padding(Spacing.md),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(Sizes.IconRow),
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(start = Spacing.sm),
            )
        }
    }
}
