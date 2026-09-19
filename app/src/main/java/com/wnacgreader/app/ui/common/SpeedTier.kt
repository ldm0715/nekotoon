package com.wnacgreader.app.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import com.wnacgreader.app.ui.theme.LocalSpeedColors

/** 测速结果的三档。见 [speedTierOf]。 */
enum class SpeedTier { FAST, MEDIUM, SLOW }

/**
 * 三档的边界（ms）。
 *
 * ⚠️ **这两个数没有实测数据支撑。** 项目文档里只有 `api_rtt_v1` 这个持久化键名，
 * 从没记录过任何真实 RTT 数值。这两个值是按「交互上能不能感觉到」估的：
 * 300ms 以内点什么都是"立刻"，超过 800ms 开始明显等。
 *
 * 装上看到真实数字之后**可能要调** —— 所以写成两个具名常量，而不是散在判断里。
 * 唯一的硬约束是探测超时是 5s（`HttpClients.probe`），所以接近 5s 就等于不可用。
 */
const val SPEED_FAST_MAX_MS = 300L
const val SPEED_MEDIUM_MAX_MS = 800L

/**
 * 延迟落在哪一档。**`null`（没测过 / 测失败）不属于任何一档** —— 不要给它一个颜色，
 * 「未测速」不是"慢"，给它上色等于陈述一个我们并不掌握的事实。
 *
 * 抽成纯函数是为了能单测：边界（正好 300、正好 800）是最容易写反的地方
 * （`<` 还是 `<=`）。
 */
fun speedTierOf(rttMs: Long?): SpeedTier? = when {
    rttMs == null -> null
    rttMs < SPEED_FAST_MAX_MS -> SpeedTier.FAST
    rttMs < SPEED_MEDIUM_MAX_MS -> SpeedTier.MEDIUM
    else -> SpeedTier.SLOW
}

/** 这一档对应的颜色。取值理由见 `ui/theme/Colors.kt` 里那段语义状态色的注释。 */
@Composable
@ReadOnlyComposable
fun SpeedTier.color(): Color = with(LocalSpeedColors.current) {
    when (this@color) {
        SpeedTier.FAST -> fast
        SpeedTier.MEDIUM -> medium
        SpeedTier.SLOW -> slow
    }
}
