package com.nekotoon.app.ui.reader

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.BatteryFull
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.content.ContextCompat
import com.nekotoon.app.ui.common.LocalWorkMode
import com.nekotoon.app.ui.common.formatClock
import com.nekotoon.app.ui.common.maskedTitle
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import kotlinx.coroutines.delay

/** 低于这个电量换警示图标。 */
private const val LOW_BATTERY = 15

/** 一分钟。睡到下一个整点刻度用。 */
private const val ONE_MINUTE_MS = 60_000L

@Composable
private fun readerHeading(title: String, albumId: Long, chapterTag: String?): String {
    val masked = maskedTitle(title, albumId, LocalWorkMode.current)
    val fallbackTitle = if (albumId > 0L) "作品 #$albumId" else "作品详情"
    return listOfNotNull(
        chapterTag?.takeIf { it.isNotBlank() },
        masked.takeIf { it.isNotBlank() },
    ).joinToString(" · ").ifBlank { fallbackTitle }
}

/** 平板把作品和设备信息收在返回键旁，长标题只占一行。 */
@Composable
internal fun TabletReaderInfo(
    title: String,
    albumId: Long,
    chapterTag: String?,
    offline: Boolean,
    onOpenDetail: () -> Unit,
) {
    Column(
        modifier = Modifier
            .heightIn(min = Sizes.TouchTarget)
            .clip(AppShapes.Card)
            .clickable(onClickLabel = "查看作品详情", onClick = onOpenDetail)
            .padding(start = Spacing.xs, end = Spacing.lg, top = Spacing.xs, bottom = Spacing.xs),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = readerHeading(title, albumId, chapterTag),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = readerChromeTint(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = readerChromeTint(muted = true),
                modifier = Modifier.size(Sizes.IconRow),
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            ReaderStatus()
            if (offline) {
                Text("离线", style = MaterialTheme.typography.labelSmall, color = readerChromeTint(muted = true))
            }
        }
    }
}

/**
 * 底部控制面板顶部的信息行：作品标题 · 24 小时制时间 · 电量。
 *
 * 标题必须经过 [maskedTitle]（工作场合模式门禁）。
 */
@Composable
fun ReaderInfoBar(
    title: String,
    albumId: Long,
    modifier: Modifier = Modifier,
    /** 合集独立话序前导（如「第 3/12 话」），独立于 [maskedTitle] 避免工作场合模式抹掉话序。 */
    chapterTag: String? = null,
    onOpenDetail: (() -> Unit)? = null,
) {
    val heading = readerHeading(title, albumId, chapterTag)

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = Sizes.IconButtonSlot)
                .clip(AppShapes.Chip)
                .then(
                    if (onOpenDetail != null) {
                        Modifier.clickable(onClick = onOpenDetail)
                    } else {
                        Modifier
                    },
                )
                .padding(vertical = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Text(
                text = heading,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = readerChromeTint(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (onOpenDetail != null) {
                Row(
                    modifier = Modifier
                        .clip(AppShapes.Button)
                        .background(Color.White.copy(alpha = 0.14f))
                        .padding(start = Spacing.sm, end = Spacing.xs, top = Spacing.hairline, bottom = Spacing.hairline),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "详情",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = readerChromeTint(),
                        maxLines = 1,
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "查看作品详情",
                        tint = readerChromeTint(),
                        modifier = Modifier.size(Sizes.IconInline),
                    )
                }
            }
        }
        ReaderStatus()
    }
}

@Composable
private fun RowScope.ReaderStatus() {
    val battery = rememberBattery()
    Text(
        text = rememberClock(),
        style = MaterialTheme.typography.labelSmall,
        color = readerChromeTint(muted = true),
        maxLines = 1,
    )
    if (battery.percent >= 0) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.hairline),
        ) {
            Icon(
                imageVector = battery.icon,
                contentDescription = null,
                tint = readerChromeTint(muted = true),
                modifier = Modifier
                    .size(Sizes.IconInline)
                    .rotate(BATTERY_ROTATION),
            )
            Text(
                text = "${battery.percent}%",
                style = MaterialTheme.typography.labelSmall,
                color = readerChromeTint(muted = true),
                maxLines = 1,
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
