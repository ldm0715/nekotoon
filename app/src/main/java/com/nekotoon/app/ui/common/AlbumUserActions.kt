package com.nekotoon.app.ui.common

import com.nekotoon.app.data.api.ApiException
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.data.db.AlbumEntity
import com.nekotoon.app.data.db.DownloadVersion
import com.nekotoon.app.data.download.DownloadScheduler
import com.nekotoon.app.di.AppContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException

typealias AlbumFavoriteAction = (AlbumBrief, (String) -> Unit) -> Unit

/** 收藏状态由书架订阅更新，提示只在写入结束后发送。 */
internal fun CoroutineScope.launchFavoriteAction(
    notify: (String) -> Unit,
    successMessage: String? = null,
    action: suspend () -> Unit,
): Job = launch {
    try {
        action()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        val reason = when (e) {
            is ApiException -> e.serverMsg?.takeIf { it.isNotBlank() } ?: e.toUiError().message
            is SerializationException -> "无法解析官方书架响应"
            else -> e.toUiError().message
        }
        notify("收藏操作失败，$reason")
        return@launch
    }
    successMessage?.let(notify)
}

/**
 * 加入下载队列。
 *
 * `addToQueue` 对**已下载 / 正在跑的条目是 no-op**（DAO 的条件 UPDATE 保证），
 * 所以重复点不会把下好的书打回队列。
 *
 * ⚠️ 传的是 `album.cover`（**原始** `*.wnacg.download` URL）——
 * `DownloadEntity.cover` 的契约就是存原始值，渲染时才过 `coverUrl()`。
 */
fun addAlbumToQueue(container: AppContainer, album: AlbumBrief, version: DownloadVersion) {
    DownloadScheduler.addToQueue(
        repo = container.downloadRepo,
        scope = container.appScope,
        aid = album.id,
        title = album.title,
        cover = album.cover,
        pageCount = album.pages,
        version = version,
    )
}

/**
 * 加入收藏。
 *
 * ⚠️ **库里已有这本时要拿旧行去写，不能直接用 `album.toEntity()`** ——
 * `AlbumBrief` 里没有 `author`，直接转会把详情页写进去的作者冲成空串。
 */
fun addAlbumFavorite(container: AppContainer, scope: CoroutineScope, album: AlbumBrief, notify: (String) -> Unit) {
    scope.launchFavoriteAction(notify, "已收藏") {
        val existing = container.shelfCoordinator.albumOf(album.id)
        container.shelfCoordinator.setFavorite(
            aid = album.id,
            album = existing?.copy(
                hasMtr = album.has_mtr || existing.hasMtr,
                hasMcolor = album.has_mcolor || existing.hasMcolor,
            ) ?: album.toEntity(),
            favorite = true,
        )
    }
}

/**
 * 取消收藏。
 *
 * 本地模式会同事务清掉分组归属；官方模式先调 `fav_del` 再清镜像行。
 */
fun removeAlbumFavorite(container: AppContainer, scope: CoroutineScope, album: AlbumBrief, notify: (String) -> Unit) {
    scope.launchFavoriteAction(notify, "已取消收藏") {
        container.shelfCoordinator.setFavorite(aid = album.id, album = null, favorite = false)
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
