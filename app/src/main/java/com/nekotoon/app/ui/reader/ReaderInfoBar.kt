package com.nekotoon.app.ui.reader

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.BatteryFull
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.ContextCompat
import com.nekotoon.app.ui.common.LocalWorkMode
import com.nekotoon.app.ui.common.formatClock
import com.nekotoon.app.ui.common.maskedTitle
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import kotlinx.coroutines.delay

/** 低于这个电量换警示图标。 */
private const val LOW_BATTERY = 15

/** 一分钟。睡到下一个整点刻度用。 */
private const val ONE_MINUTE_MS = 60_000L

/**
 * 底栏上方那一行：**作品标题 · 时间 · 电量**。
 *
 * 标题原来在顶栏（屏幕另一端），读者想知道「在读什么」得先点出控制栏、再把视线移到上面；
 * 时间和电量干脆没有。三者都是「一眼扫过」的信息，并成一条贴着底栏放。
 *
 * ## 无底，靠描边站住
 *
 * 这里**不画胶囊**：它是次要信息，再起一条浮起面就把「进度条」那一层的分量摊薄了，
 * 屏上会同时出现三块同质的浅色面。去掉底之后可读性交给
 * [OutlinedText] / [OutlinedIcon] 的白字 + 深描边（页图底色不可控，见那边的说明）。
 *
 * 字号刻意比底栏小一档（`bodySmall` / `labelSmall`）—— 它是补充信息，不该跟页码抢注意力。
 *
 * ⚠️ 标题**必须过 [maskedTitle]**，同 `ReaderTopBar` 那条：工作场合模式下只糊图不糊标题等于没做。
 */
@Composable
fun ReaderInfoBar(
    title: String,
    albumId: Long,
    modifier: Modifier = Modifier,
) {
    val battery = rememberBattery()

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        OutlinedText(
            text = maskedTitle(title, albumId, LocalWorkMode.current),
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
            // 标题是这一行里唯一可长可短的，吃掉剩余宽度；右边两样必须始终看得见。
            modifier = Modifier.weight(1f),
        )
        OutlinedText(
            text = rememberClock(),
            style = MaterialTheme.typography.labelSmall,
        )
        if (battery.percent >= 0) {
            OutlinedIcon(
                icon = battery.icon,
                rotation = BATTERY_ROTATION,
                modifier = Modifier.size(Sizes.IconRow),
            )
            OutlinedText(
                text = "${battery.percent}%",
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

/**
 * 当前时间 `HH:mm`（24 小时制）。
 *
 * 睡到**下一个整分钟刻度**再更新，而不是固定 `delay(60_000)` —— 后者会让显示
 * 与真实分钟永久错开几十秒（每隔一分钟多漂一次）。
 *
 * 它只在信息行被组合时跑：控制栏收起时整行一起销毁，这个循环随之结束，不必自己判可见性。
 */
@Composable
private fun rememberClock(): String {
    var text by remember { mutableStateOf(formatClock(System.currentTimeMillis())) }
    LaunchedEffect(Unit) {
        while (true) {
            val now = System.currentTimeMillis()
            text = formatClock(now)
            delay(ONE_MINUTE_MS - now % ONE_MINUTE_MS)
        }
    }
    return text
}

private data class BatteryState(val percent: Int, val charging: Boolean) {
    val icon: ImageVector
        get() = when {
            charging -> Icons.Outlined.BatteryChargingFull
            percent <= LOW_BATTERY -> Icons.Outlined.BatteryAlert
            else -> Icons.Outlined.BatteryFull
        }
}

/**
 * 电量。注册 `ACTION_BATTERY_CHANGED`。
 *
 * 它是个 **sticky** 广播：注册那一刻系统立刻回发一次当前值，所以没有「第一秒显示 0%」的竞态，
 * 不需要自己先同步读一遍 `BatteryManager`。
 *
 * `RECEIVER_NOT_EXPORTED` 是 Android 14 起的硬要求（系统广播也必须显式声明），
 * 走 `ContextCompat` 是为了低版本上也能用同一个调用点。
 */
@Composable
private fun rememberBattery(): BatteryState {
    val context = LocalContext.current
    // -1 = 还不知道。系统值一到就被覆盖。
    var state by remember { mutableStateOf(BatteryState(percent = -1, charging = false)) }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                if (intent == null) return
                val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
                if (level < 0 || scale <= 0) return
                val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                state = BatteryState(
                    percent = level * 100 / scale,
                    charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                        status == BatteryManager.BATTERY_STATUS_FULL,
                )
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        onDispose { context.unregisterReceiver(receiver) }
    }

    return state
}
