package com.wnacgreader.app.ui.proxy

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wnacgreader.app.ui.common.PrimaryButton
import com.wnacgreader.app.ui.common.SecondaryButton
import com.wnacgreader.app.ui.theme.Spacing

/**
 * 「没检测到代理」的全屏提醒。
 *
 * ## 没有关闭出口
 *
 * 同 `LockScreen`：不存在「点外面关掉」或「关掉就进」。两个出路就是两个按钮，
 * 返回键用 [BackHandler] 显式接到 [onExit] —— **不能**让它落回默认行为，
 * 那样在某些机型上会变成「关掉提醒直接进应用」，恰好绕过了这道门唯一的作用。
 *
 * ## 「仍然继续」是主按钮，「退出应用」是次按钮
 *
 * 没有把「退出」做成高亮那个，理由是：用户是**自己**打开这个功能的，
 * 而且大多数冷启动时他确实就是想用这个应用。每个冷启动都高亮一次「退出」，
 * 只会把人训练成闭着眼点它 —— 那时这道门就退化成一个每次都要多点一下的仪式。
 * 提醒的意义在于**让他看见**，不在于替代他做决定。
 */
@Composable
fun ProxyWarningScreen(
    onExit: () -> Unit,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onExit)

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = Spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Outlined.Shield,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(32.dp),
        )
        Spacer(Modifier.height(Spacing.md))
        Text(
            text = "没有检测到代理",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(Spacing.md))
        Text(
            text = "系统当前没有开启 VPN 或代理。继续使用的话，浏览和下载都会带着本机 IP " +
                "直接连到站点服务器。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(Spacing.sm))
        // 这句是**诚实**需要的，不是客套：应用只能看到 VPN 通道和 HTTP 代理设置，
        // 在路由器 / 别的设备上做的转发它看不见。不说清楚的话，用户会以为
        // 「它说没开 = 我一定在裸奔」，或者反过来「我明明转发了它却说没开，这功能坏了」。
        Text(
            text = "如果你是在路由器或别的设备上做的转发，应用检测不到，可以直接继续。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.height(Spacing.xl))

        PrimaryButton(
            onClick = onContinue,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("仍然继续")
        }
        Spacer(Modifier.height(Spacing.sm))
        SecondaryButton(
            onClick = onExit,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("退出应用")
        }
    }
}
