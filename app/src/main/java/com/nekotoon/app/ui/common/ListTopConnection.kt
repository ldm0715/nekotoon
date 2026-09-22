package com.nekotoon.app.ui.common

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection

/**
 * 首页表头要的「列表在不在顶部」信号，由列表 pane 提供。两件事：
 *
 * - [nestedScroll]：挂在 `PullToRefreshBox` 的**内容**上，负责「跟手展开」；
 * - [onAtTop]：列表位置上报，负责「程序性复位后自动展开」。
 *
 * ## 为什么两样都要
 *
 * 嵌套滚动的 post-scroll 是**从最里层往最外层**传的，而 `PullToRefreshBox` 在列表 pane
 * 内部 —— 它比表头挂连接的地方更内层：`PullToRefreshModifierNode.onPostScroll` 在
 * `distanceFraction < 1` 时调 `consumeAvailableOffset(available)`，把下拉余量**整个吃掉**，
 * 表头收到的 `available.y` 永远是 0（`material3 1.5.0-alpha28` 字节码实测）。
 * 所以判断「到底了」的钩子必须挂在比 PTR 更深的地方 —— `.nestedScroll` 写在
 * `LazyColumn` / `AlbumGrid` 的 `modifier` 上就已经是它的外层了，正好。
 *
 * ⚠️ **但只有位移信号不够**：换分类 / 点「更多」跳分类这类**程序性复位**让列表瞬间回到
 * 顶部，一帧滚动位移都不产生，钩子没有任何东西可收 —— 表头会一直停在收起态。
 * 那一路只能靠**位置**：列表 state 回到 `index == 0 && offset == 0` 时主动报一声。
 *
 * 默认 `null` = 这一层不是首页表头（搜索页 / 书架），两样都别挂、也别订阅
 * —— 是「条件性地加修饰符」，不是「挂上去但不生效」。
 */
class ListTopConnection(
    /** 见类注释：必须挂在 `PullToRefreshBox` 的内容上。 */
    val nestedScroll: NestedScrollConnection,
    /** 列表到顶（含程序性复位）时上报 `true`，离开顶部上报 `false`。 */
    val onAtTop: (Boolean) -> Unit,
)

/** 见 [ListTopConnection]。 */
val LocalListTopConnection = compositionLocalOf<ListTopConnection?> { null }
