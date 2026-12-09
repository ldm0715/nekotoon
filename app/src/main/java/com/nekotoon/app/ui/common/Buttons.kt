package com.nekotoon.app.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.CleanRippleScope
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.appGlass
import com.nekotoon.app.ui.theme.glassActive
import com.nekotoon.app.ui.theme.glassNeutralBody
import com.nekotoon.app.ui.theme.glassPressExpand
import com.nekotoon.app.ui.theme.glassSolidBorder
import com.nekotoon.app.ui.theme.glassSolidColor
import com.nekotoon.app.ui.theme.pressScale

/**
 * 按钮包装件。
 *
 * ⚠️ 存在的理由是：**Material3 的按钮形状不受 `MaterialTheme.shapes` 控制**。
 * `Button` / `OutlinedButton` / `TextButton` 取的是 `ButtonDefaults.shape`，
 * 也就是 `ShapeDefaults.Full` —— 一个两端全圆的胶囊。改主题的圆角尺度对它们
 * 完全无效，必须逐个调用点传 `shape`。包一层就不用记得这件事了。
 */

/**
 * 主色实心按钮。
 *
 * @param contentPadding 默认是 M3 的 `ButtonDefaults.ContentPadding`（**左右各 24dp**）。
 *   ⚠️ 窄容器里必须传小它 —— 列表行那一对按钮各只分到约 104dp，
 *   24dp 两侧加 16dp 图标就吃掉 68dp，剩 36dp 放不下两个字，**文字会折成两行**。
 *   那里传 [Spacing.md]。理由与 `TonalButton` 的同名参数一致。
 */
@Composable
fun PrimaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    colors: androidx.compose.material3.ButtonColors = ButtonDefaults.buttonColors(),
    content: @Composable RowScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    CleanRippleScope {
        Button(
            onClick = onClick,
            modifier = modifier.pressScale(interactionSource),
            enabled = enabled,
            shape = AppShapes.Button,
            colors = colors,
            contentPadding = contentPadding,
            interactionSource = interactionSource,
            content = content,
        )
    }
}

/**
 * 描边按钮。
 *
 * @param contentPadding 默认是 M3 的 `ButtonDefaults.ContentPadding`（**左右各 24dp**）。
 *   ⚠️ 窄容器里必须传小它 —— 列表行尾那一对按钮各只分到约 115dp，默认值会让标签
 *   折行或被省略号吞掉。那里传 [Spacing.sm]。
 * @param border 描边。默认是 M3 的 `outline`；列表行尾要传 [lightButtonBorder] —— 见那里的说明。
 */
@Composable
fun SecondaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    border: BorderStroke = ButtonDefaults.outlinedButtonBorder(enabled),
    content: @Composable RowScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    CleanRippleScope {
        OutlinedButton(
            onClick = onClick,
            modifier = modifier.pressScale(interactionSource),
            enabled = enabled,
            shape = AppShapes.Button,
            contentPadding = contentPadding,
            border = border,
            interactionSource = interactionSource,
            content = content,
        )
    }
}

/**
 * 列表行尾按钮的**浅描边**：`outlineVariant` 而不是 M3 默认的 `outline`。
 *
 * 一屏十几行 × 两条深描边，加起来足够把注意力从封面和标题上抢走。换成和封面占位底
 * 同色的 `outlineVariant` 之后按钮退到背景里，但边界仍然看得见 —— 这正是它和
 * 无边框文字按钮的区别。宽度沿用 M3 那一档，只换颜色。
 */
@Composable
internal fun lightButtonBorder(): BorderStroke = ButtonDefaults
    .outlinedButtonBorder(enabled = true)
    .copy(brush = SolidColor(MaterialTheme.colorScheme.outlineVariant))

/**
 * 下载列表行尾的动作按钮：胶囊、[Sizes.ButtonRow](32dp) 高、标签 `labelMedium`。
 * 供下载队列与合集下载详情共用（开始 / 暂停 / 阅读 / 删除）。
 *
 * @param primary 主色实心（每行至多一颗）。
 * @param icon 行内状态图标（开始 / 暂停 / 删除）。
 */
@Composable
fun RowActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = false,
    icon: ImageVector? = null,
) {
    val label: @Composable RowScope.() -> Unit = {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(Sizes.IconInline),
            )
            Spacer(Modifier.width(Spacing.xs))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }

    // 内边距固定 md：胶囊两端是半圆，8dp 会让标签贴到弧线上
    val padding = PaddingValues(horizontal = Spacing.md)

    if (primary) {
        PrimaryButton(
            onClick = onClick,
            modifier = modifier.height(Sizes.ButtonRow),
            enabled = enabled,
            contentPadding = padding,
            content = label,
        )
    } else {
        SecondaryButton(
            onClick = onClick,
            modifier = modifier.height(Sizes.ButtonRow),
            enabled = enabled,
            contentPadding = padding,
            border = lightButtonBorder(),
            content = label,
        )
    }
}

/**
 * **实心但不用主色**的按钮：`secondaryContainer` 底 + `onSecondaryContainer` 字。
 *
 * 用于「破坏性 / 中途取消」这类**不该抢主色、但必须一眼看出是个按钮**的动作。
 * 这类动作原先是描边（空心的），在设置页上被读成「不能点」—— 空心的边缘在一屏实心卡片里
 * 太像置灰。要「更轻」请用 [AppTextButton]（文字按钮），**不要**退回描边。
 *
 * @param contentPadding 默认是 M3 的 `ButtonDefaults.ContentPadding`（**左右各 24dp**）。
 *   ⚠️ 窄容器里必须传小它：列表行尾那种「两个按钮平分一个约 239dp 的文字列」的场景，
 *   列表行尾那种「两个按钮挤在一个约 239dp 的文字列」的场景，每个按钮只有 115dp，
 *   24dp 两侧就吃掉 48dp，再减掉图标，剩下的放不下四个汉字 ——
 *   表现是**标签被省略号吞掉、看上去像按钮上没字**。那里传 [Spacing.md]。
 */
@Composable
fun TonalButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    CleanRippleScope {
        FilledTonalButton(
            onClick = onClick,
            modifier = modifier.pressScale(interactionSource),
            enabled = enabled,
            shape = AppShapes.Button,
            contentPadding = contentPadding,
            interactionSource = interactionSource,
            content = content,
        )
    }
}

/**
 * 文字按钮同理 —— 形状不影响外观，但影响涟漪的裁切范围。
 *
 * @param contentPadding 默认是 M3 的 `TextButtonContentPadding`（左右各 12dp）。
 *   ⚠️ 需要让按钮里的图标/文字**视觉上贴住容器边缘**时才传它 —— 典型是
 *   `SectionHeader` 右侧那种「更多 →」，页面本身已经有 16dp 边距，
 *   再叠一层 12dp 就会比下面的内容多缩进一圈。传的时候把对应那一侧给 `0.dp`。
 */
@Composable
fun AppTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding,
    colors: androidx.compose.material3.ButtonColors = ButtonDefaults.textButtonColors(),
    content: @Composable RowScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    CleanRippleScope {
        TextButton(
            onClick = onClick,
            modifier = modifier.pressScale(interactionSource),
            enabled = enabled,
            shape = AppShapes.Button,
            colors = colors,
            contentPadding = contentPadding,
            interactionSource = interactionSource,
            content = content,
        )
    }
}

/**
 * 页面级动作按钮：**通栏、直接铺在页面背景上**（不包 [SettingsCard] / [SettingsContentCard]）。
 *
 * ⚠️ 设置二级页的「提交型」主动作（立即备份 / 就用这个文件夹 / 选择文件夹 / 清除缓存）一律用它。
 * **不要**再用 `SettingsContentCard { PrimaryButton }` 包裹 —— 药丸按钮悬浮在矩形卡里会形成
 * 视觉断层（这是本次重构要消除的问题）。次级动作（重置等）放分区头卡右侧
 * （[SettingsHeaderCard] 的 `action`）。
 *
 * @param primary `true` 用主色实心按钮；`false` 用 **tonal 实心按钮**（破坏性 / 中途取消）。
 *   ⚠️ **不要改回描边按钮**：设置页上「空心」会被读成「这一项不能点」（用户当场报过，
 *   见 `download-location-saf.md`）。tonal 一样不用主色，但它是实心的。
 */
@Composable
fun PageActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = true,
) {
    if (primary) {
        PrimaryButton(onClick = onClick, modifier = modifier.fillMaxWidth(), enabled = enabled) {
            Text(text)
        }
    } else {
        TonalButton(onClick = onClick, modifier = modifier.fillMaxWidth(), enabled = enabled) {
            Text(text)
        }
    }
}

/**
 * 图标键：**没有文字**，一枚图标坐在一层「浮起面」上。
 *
 * 底 = `cardContainer` + `outlineVariant` 细描边，和底栏胶囊、下载页浮起舱同一套手法；
 * 零阴影，层次只靠明度差。
 *
 * ## 可见尺寸与触达区是两件事，两者都省不掉
 *
 * 可见的底由 [size] 决定（默认 [Sizes.ChipHeight] 32dp），而
 * [minimumInteractiveComponentSize] 会在**布局里让出 48dp 的槽位** ——
 * 项目规则要求「视觉小于 48dp 的可点元素必须把触达区撑到 48dp」，而触达区本身
 * 由系统在输入层自动扩展，前提是**有槽位可占**（M3 `InteractiveComponentSize.kt` 的原话：
 * 这个修饰符不影响触达区，只负责让出布局空间）。
 * 只给 [size] 会没有槽位可扩；只给 48dp 则底会跟着画到 48。
 *
 * @param shape 默认圆形（M3 `IconButtonDefaults.shape` 就是 `CircleShape`，也是本项目浮起舱的形态）。
 *   要方角的传 [AppShapes.Chip]。
 * @param onLongClick 传了才挂长按（收藏键要「长按组织到分组」）。
 *   ⚠️ 有它时走**非点击 `Surface` + 自己的 `combinedClickable`** 那条路 ——
 *   `Surface(onClick)` 没有长按槽位，而在它外面再套一层 `combinedClickable` 会被内层先吃掉事件
 *   （`MediaActions` 与 `TagChip` 都记过）。两个分支**都挂手势**，不是「条件性地生效」。
 * @param enabled 置灰那份由调用方管：这里只把点击吃掉。⚠️ 只改 `iconTint` 而留着点击
 *   就是在骗人 —— 一枚看着变灰的钮点下去什么都不发生，用户会以为界面卡了。
 * @param iconModifier 加在图标上的额外修饰符（下载页那个触发钮用它做 ＋→× 的旋转）。
 */
@Composable
fun IconButtonSurface(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
    size: Dp = Sizes.ChipHeight,
    iconSize: Dp = Sizes.IconRow,
    iconTint: Color = MaterialTheme.colorScheme.onSurface,
    /** 状态提醒标记（如未读系统通知）：保持中性液态玻璃形态，仅在右上角内侧显示中性圆点，不走主题色。 */
    emphasized: Boolean = false,
    enabled: Boolean = true,
    /** 忙碌态：把图标换成小转圈，并吃掉点击。给「点一下要等一会儿」的动作键用。 */
    busy: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    iconModifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val slotWidth = maxOf(size, Sizes.IconButtonSlot)
    val slotHeight = maxOf(size, Sizes.TouchTarget)
    val resolvedTint = if (enabled) iconTint else iconTint.copy(alpha = 0.38f)

    val content: @Composable () -> Unit = {
        Box(
            contentAlignment = Alignment.Center,
            // 转圈没有自己的 contentDescription，语义挪到盒子上，读屏才读得到这是什么键。
            modifier = if (busy) {
                Modifier.semantics { this.contentDescription = contentDescription }
            } else {
                Modifier
            },
        ) {
            if (busy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(iconSize),
                    strokeWidth = 2.dp,
                    color = resolvedTint,
                )
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription,
                    tint = resolvedTint,
                    modifier = Modifier.size(iconSize).then(iconModifier),
                )
            }
            if (emphasized && !busy) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(Spacing.xs)
                        .size(Sizes.AiStatusDot)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurface),
                )
            }
        }
    }

    val glassBody = glassNeutralBody()
    val surfaceColor = glassSolidColor(glassBody)
    val surfaceBorder = glassSolidBorder(
        BorderStroke(Sizes.Stroke, MaterialTheme.colorScheme.outlineVariant),
    )

    // 外层 Box 承接紧凑触达槽（横 40dp × 纵 48dp）与手势命中，内层 Surface 只画可见圆底与按压反馈。
    Box(
        modifier = modifier
            .sizeIn(minWidth = slotWidth, minHeight = slotHeight)
            .then(
                if (onLongClick == null) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        enabled = enabled && !busy,
                        onClick = onClick,
                    )
                } else {
                    Modifier.combinedClickable(
                        interactionSource = interactionSource,
                        indication = null,
                        enabled = enabled && !busy,
                        onClick = onClick,
                        onLongClick = onLongClick,
                    )
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        val glass = glassActive()
        val topBackdrop = LocalTopBarBackdrop.current
        Surface(
            modifier = Modifier
                .size(size)
                .glassPressExpand(interactionSource, enabled = enabled && !busy && glass)
                .appGlass(
                    shape = shape,
                    bodyColor = glassBody,
                    backdrop = topBackdrop,
                    minDimension = size,
                )
                .clip(shape)
                .indication(interactionSource, LocalIndication.current),
            shape = shape,
            color = surfaceColor,
            border = surfaceBorder,
            content = content,
        )
    }
}
