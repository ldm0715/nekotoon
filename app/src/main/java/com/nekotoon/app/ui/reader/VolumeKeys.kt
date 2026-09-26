package com.nekotoon.app.ui.reader

/**
 * 音量键的注册位。
 *
 * ## 为什么要一个全局位置
 *
 * 音量键**只能从 `Activity.onKeyDown` 拦** —— Compose 的 `Modifier.onKeyEvent` 要在节点
 * 持有焦点时才收得到，而阅读器里没有任何可获焦节点（全 App 唯一的 `FocusRequester` 在搜索框）。
 *
 * 于是发起方（`MainActivity`）和处理方（`ReaderViewModel`）互相看不见，得借一个全局位置传一声。
 * 形态同 `JankMonitor` / `ErrorLog`。
 *
 * ## 两条纪律
 *
 * ⚠️ **用「回调在不在」表示「阅读器在不在前台」**，省掉一个要记得清的布尔标志。
 * ⚠️ 注册方必须在 `onCleared` 里**注销**，否则退出阅读器后音量键一直调不动音量。
 * 这是本类唯一会出错的地方，也是 `ReaderViewModel.onCleared` 里那两行的全部理由。
 */
object VolumeKeys {

    /**
     * 返回 `true` = 这个按键已经被吃掉（不再走系统的调音量）。
     *
     * 开关关着时注册方应当返回 `false` 放行 —— 否则「关了这个开关反而调不了音量」。
     */
    @Volatile
    var handler: ((Int) -> Boolean)? = null
}
