package com.wnacgreader.app.ui.shelf

import com.wnacgreader.app.data.db.DoneRow
import com.wnacgreader.app.data.db.ShelfRow
import com.wnacgreader.app.ui.common.titleMatches

/**
 * 书架两列的标题过滤。纯函数，和 [titleMatches] 一起被单测钉住。
 *
 * ## 为什么单独一个文件
 *
 * `WorkSafeGuardTest` 有一条**源码扫描**规则：凡是文件里出现 `Text(` **且**出现
 * `xxx.title`、却**没有** `maskedTitle(` 的，就判为「渲染了作品标题却没脱敏」。
 * 那是条启发式规则（它守的是工作场合模式），而**过滤**这件事天然要碰 `album.title` ——
 * 写在 `ShelfScreen.kt` 里会直接踩中它。
 *
 * 挪到这里就没问题：本文件里一个 `Text(` 都没有，扫描规则不适用，
 * 而 `ShelfScreen` 那边也就不用为了「不影响测试」去调一次它根本不需要的 `maskedTitle`。
 *
 * ⚠️ **不要把这些逻辑挪回 `ShelfScreen.kt`。** 那不是「多调一次 maskedTitle 就完了」——
 * 在一个只做过滤的地方调脱敏函数，会让下一个人以为这里也在渲染。
 *
 * `query` 为空 / 全空白时原样返回，不做无谓的 list 复制。
 */
internal fun filterHistory(rows: List<ShelfRow>, query: String): List<ShelfRow> =
    if (query.isBlank()) rows else rows.filter { titleMatches(it.album.title, query) }

/**
 * 按标题过滤「收藏」。
 *
 * ⚠️ 传进来的必须是**已经按分组筛过**的那份（`ShelfViewModel.favorites`）——
 * 用户要的是「搜索仅限当前分组」。喂全量收藏的话，在某个分组里搜索会冒出别的分组的作品。
 */
internal fun filterFavorites(rows: List<ShelfRow>, query: String): List<ShelfRow> =
    if (query.isBlank()) rows else rows.filter { titleMatches(it.album.title, query) }

/** 同 [filterHistory]，数据源是「已缓存」那一列。 */
internal fun filterCached(rows: List<DoneRow>, query: String): List<DoneRow> =
    if (query.isBlank()) rows else rows.filter { titleMatches(it.download.title, query) }
