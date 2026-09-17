package com.wnacgreader.app.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.wnacgreader.app.ui.theme.AppShapes
import com.wnacgreader.app.ui.theme.Spacing

/**
 * 设置页里**装一组行**的卡片容器。
 *
 * ## 为什么行需要容器
 *
 * 曾经把设置项做成「无容器的悬浮行 + 细分割线」，结果文字飘在页面灰底上，
 * 像没写完的 HTML 列表 —— Material 3 的设置列表是**成组的行放在一个容器里**，
 * 不是裸铺在页面底色上（系统设置自己也是这么做的：灰底 + 白色圆角卡）。
 *
 * 注意这跟「不要每一块都套卡片」不冲突：那条针对的是**每一条线路各一张卡**，
 * 一屏七八个同权重的圆角块。这里是**一组行共用一张卡**，
 * 容器数量从「行数」降到「分组数」。
 *
 * 卡片自带 [Spacing.lg] 的页面左右边距，所以父容器必须是通栏的。
 */
@Composable
fun SettingsCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg),
        shape = AppShapes.Card,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(content = content)
    }
}
