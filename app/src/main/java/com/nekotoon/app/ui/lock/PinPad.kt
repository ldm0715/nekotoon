package com.nekotoon.app.ui.lock

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import com.nekotoon.app.data.prefs.PIN_LENGTH
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.appGlass
import com.nekotoon.app.ui.theme.cardContainer
import com.nekotoon.app.ui.theme.glassNeutralBody
import com.nekotoon.app.ui.theme.glassSolidBorder

/**
 * 已输入位数的指示：一排圆点，实心 = 已输入。
 *
 * 每一格**恒有一个中性底**（`cardContainer` + `outlineVariant` 描边，同全 App 的浮起面），
 * 亮起只是往这个底上叠一枚主色实心 —— 所以「还剩几位」永远是 6 个可见的槽。
 *
 * 不用把数字显示出来 —— 锁屏上不该让旁人从肩后读出密码。
 */
@Composable
fun PinDots(
    filled: Int,
    modifier: Modifier = Modifier,
    error: Boolean = false,
) {
    val color = if (error) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.primary
    }
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(PIN_LENGTH) { index ->
            PinDotSlot(on = index < filled, color = color)
        }
    }
}

/** 一格：中性底恒在，亮起时往底上叠一枚主色圆。 */
@Composable
private fun PinDotSlot(on: Boolean, color: Color) {
    Box(
        Modifier
            .size(Sizes.PinDot)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.cardContainer)
            .border(Sizes.Stroke, MaterialTheme.colorScheme.outlineVariant, CircleShape),
    ) {
        // 缩放走 spring、透明度走 tween（`Motion` 的三条规则）；清除输入时不回放弹出动画
        AnimatedVisibility(
            visible = on,
            enter = scaleIn(Motion.Snappy) + fadeIn(Motion.fade()),
            exit = ExitTransition.None,
        ) {
            Box(Modifier.fillMaxSize().clip(CircleShape).background(color))
        }
    }
}

/**
 * 自带的数字键盘。
 *
 * ## 为什么不用 `OutlinedTextField`
 *
 * 锁屏上弹系统输入法会和键盘抢屏幕：这一页没有可滚动的内容，输入法一起来就会把
 * 圆点指示挤出去；而且各家 ROM 的「数字密码」键盘长相差别很大（有的带完成键、
 * 有的是九宫格），锁屏这种要求一眼认出的界面不该交给它。
 *
 * 键位是标准的 `1-9 / [空] 0 ⌫`，每个键是一枚 [LockDiscButton] —— 与那枚「重试生物识别」
 * 同一个形态。
 *
 * ## 格**按两个方向里更紧的那个**平分，圆盘在格里居中
 *
 * 一行三格铺满可用宽度，格子取正方形，横竖同一个 `Spacing.sm`；**边长同时受高度约束**：
 * 矮屏下调用方会传一个 `heightIn(max = …)` 进来（见 [Sizes.LockRoomyMin]），这里就跟着
 * 收起四行的总高。⚠️ 只按列宽算的话（原来那样）键盘会撑到 400dp 高 —— 横屏下最后一行
 * 落到系统栏底下，点不到。
 *
 * ⚠️ 别把格子退回定尺（一行 3 个 64dp 的键：手机上只占屏宽的三分之二，整块挤在中间），
 * 也别只给行距不给格高（纵向缝 8dp、横向 30dp，一摞挤一排散）。
 */
@Composable
fun PinPad(
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    // 铺满可用宽度，只留一个上限：平板 / 折叠屏展开后不能一行三个巨大的圆盘，
    // 手指要跨越的距离反而变长。
    BoxWithConstraints(
        modifier = modifier.fillMaxWidth().widthIn(max = Sizes.LockContentWidth),
        contentAlignment = Alignment.Center,
    ) {
        // 列宽平分 / 高度平分成四行，取小的那个；圆盘再按格子的边长封顶。
        // 高度约束无上限时（没传 `heightIn`）这里算出 Infinity，于是只受列宽约束。
        val cell = minOf(
            (maxWidth - Spacing.sm * 2) / 3,
            (maxHeight - Spacing.sm * 3) / 4,
        ).coerceAtLeast(Sizes.TouchTarget)

        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            listOf("123", "456", "789").forEach { row ->
                PinRow(cell) {
                    row.forEach { digit ->
                        PinKey(cell, enabled = enabled, onClick = { onDigit(digit) }) {
                            Text(
                                text = digit.toString(),
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
            PinRow(cell) {
                // 左下角留空 —— 这是数字键盘的通行排布，把 0 放中间
                Box(Modifier.size(cell))
                PinKey(cell, enabled = enabled, onClick = { onDigit('0') }) {
                    Text(
                        text = "0",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                PinKey(cell, enabled = enabled, onClick = onBackspace) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Backspace,
                        contentDescription = "删除",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(Sizes.IconBar),
                    )
                }
            }
        }
    }
}

/** 一行三格。格子定尺之后**整行居中** —— 高度收过时行会窄于可用宽度。 */
@Composable
private fun PinRow(cell: Dp, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm, Alignment.CenterHorizontally),
        content = content,
    )
}

/** 键盘上的一格：**正方形**（边长见 [PinPad]）里居中一枚圆盘（不超过格子的边长）。 */
@Composable
private fun RowScope.PinKey(
    cell: Dp,
    enabled: Boolean,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(modifier = Modifier.size(cell), contentAlignment = Alignment.Center) {
        LockDiscButton(
            onClick = onClick,
            enabled = enabled,
            size = minOf(Sizes.LockDisc, cell),
            content = content,
        )
    }
}

/**
 * 锁屏里的**圆盘**：`cardContainer` 底 + `outlineVariant` 描边的圆形浮起面，零阴影。
 *
 * 开了液态玻璃时它是**玻璃壳**（`appGlass` 的空源层那一档：底下没有滚动内容可模糊，
 * 只有体色 / 高光边 / 内外阴影）—— 关着时 `appGlass` 自己退回不透明那一档，
 * 与改造前逐像素一致，所以这里不需要 `if`。
 *
 * ⚠️ 顺序：`appGlass` → `clip` → 描边 → `clickable`。玻璃必须在**最内侧**，
 * 涟漪与描边都要画在它之上 —— 反过来的话按下去毫无反馈（涟漪被玻璃盖住）。
 * `clip` 则必须在 `clickable` **之前**，否则方形水波纹会盖在圆底外面
 * （同 `TagChip` 踩过的那个坑）。
 *
 * @param border 传已经过 `glassSolidBorder` 的描边（浅色 + 玻璃时它返回 `null`，
 *   分界改由高光边表达）；选中态那种**必须留下**的边直接传 `BorderStroke`。
 * @param onClick `null` = 这一格只是显示（九宫格的点，手势由外层整块接管）。
 */
@Composable
internal fun LockDisc(
    modifier: Modifier = Modifier,
    size: Dp = Sizes.LockDisc,
    bodyColor: Color = glassNeutralBody(),
    border: BorderStroke? = null,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    content: @Composable () -> Unit = {},
) {
    val shape = CircleShape
    Box(
        modifier = modifier
            .size(size)
            .appGlass(shape = shape, bodyColor = bodyColor, minDimension = size)
            .clip(shape)
            .then(if (border != null) Modifier.border(border, shape) else Modifier)
            .then(
                if (onClick != null) {
                    Modifier.clickable(enabled = enabled, onClick = onClick)
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
        content = { content() },
    )
}

/** 圆盘上的按钮：数字键、以及那枚「重试生物识别」。 */
@Composable
internal fun LockDiscButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = Sizes.LockDisc,
    content: @Composable () -> Unit,
) {
    LockDisc(
        modifier = modifier,
        size = size,
        border = glassSolidBorder(
            BorderStroke(Sizes.Stroke, MaterialTheme.colorScheme.outlineVariant),
        ),
        onClick = onClick,
        enabled = enabled,
        content = content,
    )
}
