package com.nekotoon.app.ui.home

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import com.nekotoon.app.data.prefs.WorkMode
import com.nekotoon.app.ui.common.AppTabRow
import com.nekotoon.app.ui.common.IconButtonSurface
import com.nekotoon.app.ui.common.icon
import com.nekotoon.app.ui.common.label
import com.nekotoon.app.ui.common.next
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing

/**
 * 把「到底了」那段余量还给可折叠表头的嵌套滚动连接（投稿者页使用）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun rememberHeaderTopConnection(behavior: TopAppBarScrollBehavior): NestedScrollConnection =
    remember(behavior) {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (available.y <= 0f) return Offset.Zero
                val state = behavior.state
                if (state.heightOffset >= 0f) return Offset.Zero
                val before = state.heightOffset
                state.heightOffset = before + available.y
                return Offset(0f, state.heightOffset - before)
            }
        }
    }

/**
 * 首页单行悬浮顶栏：左侧三段玻璃胶囊切页，右侧显示级别圆钮（搜索入口独立位于底栏右侧）。
 */
@Composable
fun HomeHeader(
    labels: List<String>,
    selectedIndex: Int,
    onSelectTab: (Int) -> Unit,
    workMode: WorkMode,
    onCycleWorkMode: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = Sizes.TouchTarget)
            .padding(top = Spacing.sm, start = Spacing.lg, end = Spacing.lg, bottom = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppTabRow(
            labels = labels,
            selectedIndex = selectedIndex,
            onSelect = onSelectTab,
            modifier = Modifier.weight(1f),
            cleanHeight = Sizes.ToolbarHeight,
        )
        Spacer(Modifier.width(Spacing.sm))
        IconButtonSurface(
            icon = workMode.icon,
            contentDescription = "显示级别：${workMode.label}（点击切换到${workMode.next().label}）",
            onClick = onCycleWorkMode,
            size = Sizes.ToolbarHeight,
            iconSize = Sizes.IconBar,
        )
    }
}
