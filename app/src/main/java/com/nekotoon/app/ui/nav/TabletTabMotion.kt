package com.nekotoon.app.ui.nav

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.nekotoon.app.ui.theme.Motion
import kotlin.math.abs

/** 侧栏立即响应点击，内容先滑出，再直接定位到目标页并滑入。 */
internal class TabletTabMotion(initialPage: Int) {
    var target by mutableIntStateOf(initialPage)
        private set

    private val position = Animatable(0f)
    val offset get() = position.value

    fun select(page: Int) {
        target = page
    }

    suspend fun transitionTo(page: Int, current: Int, switchPage: suspend (Int) -> Unit) {
        if (page != target || (page == current && offset == 0f)) return
        val direction = page.compareTo(current).toFloat()
        if (direction != 0f) {
            position.animateTo(-direction, Motion.tabletTabExit)
            if (page != target) return
            switchPage(page)
            position.snapTo(direction)
        }
        position.animateTo(0f, Motion.tabletTabEnter)
    }

    @Composable
    fun pageModifier(): Modifier {
        val sign = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
        return Modifier.graphicsLayer {
            translationX = sign * size.width * 0.12f * offset
            alpha = 1f - abs(offset)
        }
    }
}

@Composable
internal fun rememberTabletTabMotion(pager: PagerState): TabletTabMotion {
    val motion = remember(pager) { TabletTabMotion(pager.currentPage) }
    val target = motion.target
    // 连点时取消上一段，反向点击当前页也能从中途回到原位。
    LaunchedEffect(motion, target) {
        motion.transitionTo(target, pager.currentPage) { pager.scrollToPage(it) }
    }
    return motion
}
