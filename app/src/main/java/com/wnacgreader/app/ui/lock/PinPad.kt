package com.wnacgreader.app.ui.lock

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.unit.dp
import com.wnacgreader.app.data.prefs.PIN_LENGTH
import com.wnacgreader.app.ui.theme.Spacing

/**
 * 已输入位数的指示：一排圆点，实心 = 已输入。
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
            val on = index < filled
            Box(
                Modifier
                    .size(14.dp)
                    .clip(CircleShape)
                    .then(
                        if (on) {
                            Modifier.background(color)
                        } else {
                            Modifier.border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape)
                        },
                    ),
            )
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
 * 键位是标准的 `1-9 / [空] 0 ⌫`。
 */
@Composable
fun PinPad(
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Column(
        // 平板 / 折叠屏展开后不能让它铺满整屏宽 —— 一行三个巨大的圆盘很难看，
        // 而且手指要跨越的距离反而变长。
        modifier = modifier.fillMaxWidth().widthIn(max = 300.dp),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        listOf("123", "456", "789").forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { digit ->
                    PinKey(
                        modifier = Modifier.weight(1f),
                        enabled = enabled,
                        onClick = { onDigit(digit) },
                    ) {
                        Text(
                            text = digit.toString(),
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth()) {
            // 左下角留空 —— 这是数字键盘的通行排布，把 0 放中间
            Box(Modifier.weight(1f).aspectRatio(1f))
            PinKey(
                modifier = Modifier.weight(1f),
                enabled = enabled,
                onClick = { onDigit('0') },
            ) {
                Text(
                    text = "0",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            PinKey(
                modifier = Modifier.weight(1f),
                enabled = enabled,
                onClick = onBackspace,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Backspace,
                    contentDescription = "删除",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * 单个键。
 *
 * ⚠️ `clip` 必须在 `clickable` **之前** —— 反过来的话水波纹是方的，盖在圆角上
 * 露出四个角（同 `TagChip` 踩过的那个坑）。
 *
 * 不给背景色：系统自带的数字键盘就是「一排大字 + 圆形涟漪」，加底色反而脏。
 */
@Composable
private fun PinKey(
    onClick: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(Spacing.sm),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}
