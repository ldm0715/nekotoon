package com.nekotoon.app.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.outlined.UnfoldMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.LocalUiStyle
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.isClean
import com.nekotoon.app.ui.theme.isLightScheme
import com.nekotoon.app.ui.theme.settingsIconColor

/**
 * 设置行共用的外壳：最小行高、点击、内边距与垂直居中。
 * 由 [SettingsRow]、[SettingsSwitchRow] 与 `SettingsOptionRow` 共用。
 *
 * ⚠️ 不绘制底色，也不设置圆角。底色与形状由外层 [SettingsCard] 的 `Surface` 提供；
 * 在此重复绘制会覆盖卡片底色，添加圆角则会在 2dp 间隙两侧形成双层圆弧。
 *
 * ⚠️ 不处理禁用态。禁用态由 [RowTitle]、[RowSubtitle]、[RowValue] 降低文字透明度表达。
 *
 * ⚠️ 不含左右边距，页面边距由调用方提供。单独使用本组件时必须自行包裹容器。
 */
@Composable
internal fun SettingsRowShell(
    onClick: (() -> Unit)?,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    minHeight: Dp = Sizes.SettingsRowMin,
    /** 是否带副标题。有副标题时恢复正常上下留白，避免两行文字贴边发挤。 */
    hasSubtitle: Boolean = false,
    /** 长按动作。目前只有书架「标签」列的「移入分组」用。 */
    onLongClick: (() -> Unit)? = null,
    /** 长按的无障碍说明；不传时 TalkBack 只说「长按」。 */
    onLongClickLabel: String? = null,
    /**
     * 传了就把这一行的矩形交给形变 —— 点它进二级页时，**页面从这一行长出来**
     * （见 `MorphContent.Page`）。只有**会进二级页**的行才传；不传的行行为完全不变。
     *
     * 形状按 `SettingsSection.id` 拼（`sectionMorphKey`）。
     */
    morphKey: String? = null,
    /**
     * 窗口里要画的那份「这一行」。**与 [morphKey] 成对传** —— 那一行自己不画底
     * （底在 `SettingsCard` 上），形状变形时没法直接缩放它，只能照它再画一份。
     * 见 `EntryMorph.SectionGhost`。
     */
    morphGhost: MorphContent.Page? = null,
    content: @Composable RowScope.() -> Unit,
) {
    // 形变用：这一行在屏幕上的位置，点的那一刻交给 `MorphFlight`。
    // 落点（整屏）这边当场就能定 —— 不必等目的地上报，所以那套「等落点」的逻辑
    // 在这条路上根本不触发。
    var rowRect by remember { mutableStateOf<Rect?>(null) }
    val flight = LocalMorphFlight.current
    val windowSize = LocalWindowInfo.current.containerSize
    // ⚠️ 落点必须是**整屏**，不能改成「内容区矩形」。
    // `sectionMorph` 是把页面**整体平移**到窗口左上角（`translationX = r.left`）——
    // 而宽屏下页面已经由 `pageChrome()` 把内容限宽居中了，再给一个非零的 `left`
    // 就等于把整页又往右推一次（实测偏出去约 260dp、右侧还被切掉）。踩过一次。
    val windowRect = remember(windowSize) {
        Rect(0f, 0f, windowSize.width.toFloat(), windowSize.height.toFloat())
    }

    val clean = LocalUiStyle.current.isClean

    // 点击与长按共用这一个：形变的「从哪儿展开」必须先交出去，再执行动作。
    // 简洁模式设置二级页统一走左进右出，不触发容器形变。
    val handleClick: () -> Unit = {
        if (!clean && morphKey != null && morphGhost != null) {
            flight.takeOff(morphKey, morphGhost, rowRect, to = windowRect)
        }
        onClick?.invoke()
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (!clean && morphKey != null) {
                    Modifier.onGloballyPositioned { rowRect = it.boundsInWindow() }
                } else {
                    Modifier
                },
            )
            .then(
                if (onClick == null) {
                    Modifier
                } else if (onLongClick != null) {
                    Modifier.combinedClickable(
                        enabled = enabled,
                        onLongClickLabel = onLongClickLabel,
                        onLongClick = onLongClick,
                        onClick = handleClick,
                    )
                } else {
                    Modifier.clickable(enabled = enabled, onClick = handleClick)
                },
            )
            .heightIn(
                min = if (clean && !hasSubtitle && minHeight == Sizes.SettingsRowMin) {
                    Sizes.TouchTarget
                } else {
                    minHeight
                },
            )
            .padding(
                horizontal = Spacing.lg,
                vertical = if (clean && !hasSubtitle) Spacing.xs else Spacing.md,
            ),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/**
 * 行首的圆形图标底：40dp 圆形与 22dp 图标。取自 AVBox。
 *
 * Material 档用 `primaryContainer` / `onPrimaryContainer` 这对语义色；
 * 简洁档换成固定的彩色底 + 白色字形（`settingsIconColor`），不跟种子色走。
 *
 * ⚠️ 仅用于设置主页的入口行。二级页的行组件一律不配置图标：同类选项逐行添加
 * 彩色圆形图标底会产生视觉噪声。参见 [SettingsRow] 的 `icon` 参数。
 */
@Composable
internal fun SettingsIconBadge(icon: ImageVector) {
    val clean = LocalUiStyle.current.isClean
    if (clean) {
        // 简洁 / Editorial 档去底：22dp 裸线性图标配低饱和画册色，整屏更轻盈。
        val dark = !isLightScheme()
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = settingsIconColor(icon.name, dark = dark),
            modifier = Modifier.size(Sizes.SettingsLeadingIcon),
        )
        return
    }
    Box(
        modifier = Modifier
            .size(Sizes.SettingsBadge)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(Sizes.SettingsBadgeGlyph),
        )
    }
}

// ---------------- 行内文字三件套 ----------------
// 取自 AVBox。三者的禁用态一致：仅将文字透明度降至 0.38，图标底、开关与单选圈不变。

/** 行的标题。 */
@Composable
internal fun RowTitle(title: String, enabled: Boolean, modifier: Modifier = Modifier) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        // AVBox 的 titleMedium 为 Medium 字重，本项目为 SemiBold，此处覆盖回 Medium
        fontWeight = FontWeight.Medium,
        color = disabledAware(MaterialTheme.colorScheme.onSurface, enabled),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/**
 * 行的副标题：说明该项的用途。
 *
 * ⚠️ **不设 `maxLines`**：说明写长一点就换行、把行撑高，不要省略号。
 * 被截掉的恰恰是「这条要说明什么」，而说明本身就是这一行的信息量所在。
 * 标题仍然单行省略 —— 标题是可以从上下文认出来的，说明不行。
 */
@Composable
internal fun RowSubtitle(text: String, enabled: Boolean, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = disabledAware(MaterialTheme.colorScheme.onSurfaceVariant, enabled),
        modifier = modifier.padding(top = Spacing.xs),
    )
}

/**
 * 行的右侧当前值。
 *
 * ⚠️ 调用方必须限制宽度（[Sizes.SettingsValueMaxWidth]）。本组件是行内唯一会自由
 * 变长且不带权重的元素，不限制宽度会把标题栏压缩至零宽。
 */
@Composable
internal fun RowValue(
    text: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    emphasis: Boolean = false,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = when {
            !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
            emphasis -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/** 禁用时将透明度降至 0.38。取自 AVBox。 */
internal fun disabledAware(color: Color, enabled: Boolean): Color =
    if (enabled) color else color.copy(alpha = 0.38f)

/**
 * 行内的小**取值标记**：一颗圆角药丸，跟标题同一行、靠右。
 *
 * ⚠️ 底色必须是 `secondaryContainer` —— **全 App 的药丸都是它**
 * （卡片角标、列表工具条、分组胶囊、Caution 横幅）。换一个槽位，这颗就会
 * 和其他药丸不同色。
 *
 * ⚠️ 也**不能**用 `surfaceVariant`：本项目把那个槽位映射成了卡片底色，
 * 浅色下药丸会和卡片糊成一片。
 *
 * ⚠️ 更不能用 `surfaceContainerHigh` 这类**中性族**槽位（这里用过一版）：
 * `remapNeutrals` 把整个中性族钉在固定彩度上，换「配色风格」它纹丝不动 ——
 * 而配色风格是用户在这一页刚刚挑过的东西，药丸不跟着变就是没生效的样子。
 *
 * ⚠️ 与滑杆行的取值药丸是**同一个件**（[SettingsSliderRow] 也调它）——
 * 「跟缓存大小一样的标记」这句话就是靠这一点成立的，别在页面里另写一颗。
 */
@Composable
internal fun SettingsValueBadge(text: String, modifier: Modifier = Modifier) {
    // 简洁档去掉胶囊底，改用与右侧当前值一致的弱色纯文字（对齐滑杆行与存储页）。
    if (LocalUiStyle.current.isClean) {
        RowValue(text = text, enabled = true, modifier = modifier)
        return
    }
    Surface(
        modifier = modifier,
        shape = AppShapes.Chip,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = Spacing.sm, vertical = 2.dp),
        )
    }
}

/**
 * 行尾的尖括号。**只在「点了会去别处」的行上画** —— 就地触发的动作行画它，
 * 等于告诉用户「这里能进去」，而进去的其实是别的地方（见 [SettingsRow] 的 KDoc）。
 *
 * ⚠️ 行禁用时它**必须一起变灰**。灰掉的行还挂着一个亮色箭头，读出来就是「这一行能点」，
 * 和禁用态自相矛盾 —— 反过来说，能点的行**没有**箭头，用户就会以为点不了（踩过）。
 *
 * ⚠️ 必须用 `ChevronRight`（粗 V 形），不得改用 `KeyboardArrowRight`（细箭头带竖线）。
 * ⚠️ 不设 `size` 与 `padding`，与 AVBox 一致，用 Material 图标的默认边长。
 */
@Composable
internal fun RowChevron(
    enabled: Boolean = true,
    isPicker: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Icon(
        imageVector = if (isPicker) Icons.Outlined.UnfoldMore else Icons.Filled.ChevronRight,
        contentDescription = null,
        tint = disabledAware(MaterialTheme.colorScheme.onSurfaceVariant, enabled),
        modifier = if (isPicker) modifier.padding(start = Spacing.xs).size(Sizes.IconInline) else modifier,
    )
}
