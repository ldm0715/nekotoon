package com.nekotoon.app.ui.common

import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.data.db.AlbumEntity
import com.nekotoon.app.data.download.DownloadScheduler
import com.nekotoon.app.di.AppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * 列表行那两个按钮的**实际动作**。四处 ViewModel（分类 / 排行 / 搜索 / 书架）共用。
 *
 * 抽出来是因为四个 ViewModel 的构造参数都是 `AppContainer`，各自写一遍的话
 * 迟早有一处漏了「保留已有 `author`」那一句（见下）。
 *
 * ⚠️ 两者都**不返回结果、也不做乐观更新** —— 界面上的状态来自 `LocalLibraryIds`
 * （一个 Room Flow），落库之后它会自己推过来。这和详情页那对开关的做法不同：
 * 那边是单本、要立刻反馈，所以先翻本地状态；这边是列表，多一次重组没有感知。
 */

/**
 * 加入下载队列。
 *
 * `addToQueue` 对**已下载 / 正在跑的条目是 no-op**（DAO 的条件 UPDATE 保证），
 * 所以重复点不会把下好的书打回队列。
 *
 * ⚠️ 传的是 `album.cover`（**原始** `*.wnacg.download` URL）——
 * `DownloadEntity.cover` 的契约就是存原始值，渲染时才过 `coverUrl()`。
 */
fun addAlbumToQueue(container: AppContainer, scope: CoroutineScope, album: AlbumBrief) {
    DownloadScheduler.addToQueue(
        repo = container.downloadRepo,
        scope = scope,
        aid = album.id,
        title = album.title,
        cover = album.cover,
        pageCount = album.pages,
    )
}

/**
 * 加入收藏。
 *
 * ⚠️ **库里已有这本时要拿旧行去写，不能直接用 `album.toEntity()`** ——
 * `AlbumBrief` 里没有 `author`，直接转会把详情页写进去的作者冲成空串。
 */
fun addAlbumFavorite(container: AppContainer, scope: CoroutineScope, album: AlbumBrief) {
    scope.launch {
        runCatching {
            val existing = container.libraryRepo.albumOf(album.id)
            container.libraryRepo.setFavorite(
                aid = album.id,
                album = existing?.copy(
                    hasMtr = album.has_mtr || existing.hasMtr,
                    hasMcolor = album.has_mcolor || existing.hasMcolor,
                ) ?: album.toEntity(),
                favorite = true,
            )
        }
    }
}

/**
 * 取消收藏。
 *
 * ⚠️ **不能只删 `favorites` 那一行** —— `LibraryDao.setFavorite(favorite = false)`
 * 会**同事务**清掉这本的分组归属，分两步写会在中间留出
 * 「取消收藏 → 再收藏 → 分组悄悄回来了」的窗口。所以走同一个入口。
 *
 * 被阅读进度 / 浏览记录引用的那份 `albums` 行**不动** —— 取消收藏不等于忘记读过。
 */
fun removeAlbumFavorite(container: AppContainer, scope: CoroutineScope, album: AlbumBrief) {
    scope.launch {
        runCatching {
            container.libraryRepo.setFavorite(aid = album.id, album = null, favorite = false)
        }
    }
}

/**
 * `AlbumBrief` → 库里的行。**`author` 留空** —— `AlbumBrief` 里没有这个字段
 * （它只在详情接口上）。只在库里还没有这一行时才会用到，见 [addAlbumFavorite]。
 */
private fun AlbumBrief.toEntity(now: Long = System.currentTimeMillis()) = AlbumEntity(
    aid = id,
    title = title,
    cover = cover,
    category = category,
    pages = pages,
    updatedAt = now,
    isSeries = is_series,
    seriesStatus = series_status,
    hasMtr = has_mtr,
    hasMcolor = has_mcolor,
)
