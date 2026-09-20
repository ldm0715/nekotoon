package com.wnacgreader.app.ui.common

import androidx.compose.runtime.compositionLocalOf

/**
 * 本地库里**已收藏 / 已下完**的作品 id。
 *
 * 列表页的封面角标靠它做命中判断 —— `AlbumBrief` 是网络层的东西，
 * 上面一个本地状态字段都没有（`favs` 是服务端的点赞数，不是「我收藏了没有」）。
 *
 * ## 为什么是 `CompositionLocal` 而不是一层层传
 *
 * 和 [LocalWorkMode] 同类：**全 App 一份的状态**，任何深度的一张卡片都要读。
 * 对比 [com.wnacgreader.app.ui.common.AlbumListPane] 那些 `xxxOf` 参数 ——
 * 那些是「这一屏的数据从哪取」的每页配置，来源各不相同；
 * 这个的来源只有一个（本地库），传的话要动三个 Screen、`AlbumListPane`、
 * `AlbumGrid`、`AlbumList`、`ShelfTab`、`RecommendPane`，
 * 还得把 `HomeViewModel` 的 factory 从 `BrowseRepo` 改成整个 `container`。
 *
 * 提供点在 `ui/nav/AppNav.kt`，和 `LocalWorkMode` 同一个 `CompositionLocalProvider`。
 *
 * ⚠️ 默认值是**三个空集合**（不是 null）：没被提供时角标全部不显示。
 * 这样 `AlbumCover` 的预览 / 单测里不会因为缺 provider 直接崩。
 */
data class LibraryIds(
    val favorites: Set<Long> = emptySet(),
    val cached: Set<Long> = emptySet(),
    /**
     * 加入了下载队列、但**还没下完**的（`status != 'DONE'`）。
     *
     * ⚠️ 与 [cached] **互斥**：封面右上角那个位置两者二选一，
     * [cached] 优先。见 `DownloadRepo.observeQueuedIds`。
     */
    val queued: Set<Long> = emptySet(),
)

val LocalLibraryIds = compositionLocalOf { LibraryIds() }
