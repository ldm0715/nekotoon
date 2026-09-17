package com.wnacgreader.app.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * 把「静态」的加载中 / 空 / 错误三态包成**能接住下拉手势**的。
 *
 * ## 为什么需要这个
 *
 * [androidx.compose.material3.pulltorefresh.PullToRefreshBox] 是靠 **nested scroll**
 * 收手势的：它挂一个父级 `NestedScrollConnection`，接子级没消费掉的滚动量。
 * 如果内容是静态 `Box`（没有滚动来源），**一个事件都不会派发上来，下拉完全没反应**。
 *
 * 这不是边角情况 —— **加载失败的时候恰恰最想下拉重试**。
 * 早先只有列表那一支能拉，结果接口一挂，首页整个变成错误态，下拉直接失效。
 *
 * ## 做法
 *
 * 用一个「刚好一屏高」的单元素 `LazyColumn`：
 * - `LazyColumn` 天生带 `scrollable`，nested scroll 事件照常派发
 * - `fillParentMaxSize()` 让那一个 item 正好占满视口（这是 `LazyItemScope` 的能力，
 *   普通 `fillMaxSize()` 在 LazyColumn 里会拿到无限高约束直接崩）
 * - 内容撑不满一屏时它自己滚不动，但滚动量会原样上抛给下拉刷新
 */
@Composable
internal fun PullableState(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    LazyColumn(modifier = modifier.fillMaxSize()) {
        item {
            Box(Modifier.fillParentMaxSize()) { content() }
        }
    }
}
