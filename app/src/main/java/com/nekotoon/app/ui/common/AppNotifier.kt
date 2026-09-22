package com.nekotoon.app.ui.common

import androidx.compose.runtime.compositionLocalOf

/**
 * 「弹一条提示」。全 App 唯一的提示发送入口，落点是 [AppSnackbarHost]。
 *
 * 用在**动作做完之后界面本身没有任何可见变化**的地方：清理图片缓存、设置启动密码、
 * WebDAV 新建文件夹、批量删除。开关 / 滑杆 / 单选那类「值变即反馈」的不算，
 * 给它们加提示只会把提示条变成噪声。
 *
 * ## 两个约束
 *
 * - **作用域挂在 `AppNavHost` 上，不是页面的 `rememberCoroutineScope()`**。
 *   像「就用这个文件夹」这种点完立刻 `onBack()` 的动作，页面级作用域会在提示条
 *   入场之前就被取消 —— 表现是「有的提示出得来，有的出不来」，很难查。
 * - **`ModalBottomSheet` / `AlertDialog` 是独立 window，会盖住提示条**。
 *   在它们内部触发的动作要么等窗口关掉再发（`AlertDialog` 那一类本来就是先关窗再落库），
 *   要么另想办法（见 `FavoriteGroupSheet` 的说明）。
 *
 * ⚠️ 默认值是空 lambda —— 没接的层发了没反应，不是崩溃。同 [LocalGoHome]。
 */
val LocalNotifier = compositionLocalOf<(String) -> Unit> { {} }

/**
 * ViewModel 侧的一次性提示消息。
 *
 * `id` 单调递增：同一条文案连着发两次也要能触发第二次 —— `StateFlow` 靠相等性去重，
 * 只有文案而 id 不变的话第二次会被吞掉。形态同 `ReaderViewModel.SeekRequest`。
 */
data class Notice(val id: Long, val message: String)
