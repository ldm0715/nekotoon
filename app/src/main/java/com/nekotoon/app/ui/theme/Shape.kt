package com.nekotoon.app.ui.theme

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 全 App 统一的圆角尺度（Editorial Glass 连续曲率）。
 *
 * 按元素体量拉开：小矩形 10dp、封面 12dp、内容卡 16dp、设置分组卡 24dp、弹层 28dp；
 * 所有可点按钮与胶囊统一用半圆胶囊。
 */
object AppShapes {

    /** [Chip] 的圆角数值，供标签形变动画逐帧插值。 */
    internal val ChipCorner: Dp = 10.dp

    /** 小矩形底（提示条、代码块、存储占用条、输入框）。 */
    val Chip: CornerBasedShape = ContinuousRoundedCornerShape(ChipCorner)

    /** 封面图。 */
    val Cover: CornerBasedShape = ContinuousRoundedCornerShape(12.dp)

    /** 按钮与所有可点小胶囊（两端半圆）。 */
    val Button: CornerBasedShape = RoundedCornerShape(percent = 50)

    /** 内容卡片。 */
    val Card: CornerBasedShape = ContinuousRoundedCornerShape(16.dp)

    /** 设置分组卡的外圆角半径，供 `SettingsCard` 拼接四角圆角。 */
    val GroupCardCorner: Dp = 24.dp

    /** 设置分组卡与居中弹窗外壳。 */
    val GroupCard: CornerBasedShape = ContinuousRoundedCornerShape(GroupCardCorner)

    /** 底部弹层与阅读器浮起栏。 */
    val Sheet: CornerBasedShape = ContinuousRoundedCornerShape(28.dp)
}

/** 构造自定义四角半径的连续曲率圆角（供分组卡片按位置拼接）。 */
internal fun styleRoundedShape(
    topStart: Dp = 0.dp,
    topEnd: Dp = 0.dp,
    bottomEnd: Dp = 0.dp,
    bottomStart: Dp = 0.dp,
): CornerBasedShape = ContinuousRoundedCornerShape(topStart, topEnd, bottomEnd, bottomStart)

/**
 * 映射到 Material3 的 `Shapes` 槽位，让默认 M3 组件自动对齐本项目圆角：
 * `OutlinedTextField` 取 `extraSmall`，`Chip` 取 `small`，`Card` 取 `medium`，
 * `AlertDialog` / `ModalBottomSheet` 取 `extraLarge`。
 */
internal val AppM3Shapes = Shapes(
    extraSmall = AppShapes.Chip,
    small = AppShapes.Chip,
    medium = AppShapes.Card,
    large = AppShapes.Button,
    extraLarge = AppShapes.Sheet,
)
