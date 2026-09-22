package com.nekotoon.app.ui.shelf

import com.nekotoon.app.data.db.DoneRow
import com.nekotoon.app.data.db.ShelfRow
import com.nekotoon.app.ui.common.isIdQuery
import com.nekotoon.app.ui.common.parseIdQuery
import com.nekotoon.app.ui.common.titleMatches
import java.time.Instant
import java.time.ZoneId

/**
 * 书架三列的搜索匹配（标题 / `#编号`）与「浏览记录」的时间分档。全是纯函数。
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
 */

/**
 * 书架一行的匹配：**`#编号` 按 `aid` 精确命中，否则按标题**。
 *
 * 编号语法与站内搜索页共用一套（见 `ui/common/AlbumIdQuery.kt`），
 * 纯数字不带 `#` 仍走标题 —— 搜「123」是标题匹配，不该被编号抢走。
 *
 * `#abc` 这类格式错的编号：`[isIdQuery]` 为 true 但 `[parseIdQuery]` 是 null，
 * **一行都不命中**。调用方不为此单开空态，它和「没搜到」落下同一个页面。
 */
internal fun shelfRowMatches(title: String, aid: Long, query: String): Boolean {
    if (isIdQuery(query)) return aid == parseIdQuery(query)
    return titleMatches(title, query)
}

/**
 * 按标题或 `#编号` 过滤「浏览记录」。
 *
 * `query` 为空 / 全空白时原样返回，不做无谓的 list 复制。
 */
internal fun filterHistory(rows: List<ShelfRow>, query: String): List<ShelfRow> =
    if (query.isBlank()) rows else rows.filter { shelfRowMatches(it.album.title, it.album.aid, query) }

/**
 * 按标题或 `#编号` 过滤「收藏」。
 *
 * ⚠️ **标题搜索**：传进来的必须是**已经按分组筛过**的那份（`ShelfViewModel.favorites`）——
 * 用户要的是「搜索仅限当前分组」。喂全量收藏的话，在某个分组里搜索会冒出别的分组的作品。
 *
 * ⚠️ **编号搜索是例外**：编号是精确标识，跟作品在哪个分组无关，调用方要喂**全集**
 * （`ShelfViewModel.allFavorites`）—— 搜索态下那枚分组 chip 根本不可见，限分组会让
 * 用户误判成「书架里没有」。同一个 `filterFavorites`，两种数据源，这条不对称是有意的。
 */
internal fun filterFavorites(rows: List<ShelfRow>, query: String): List<ShelfRow> =
    if (query.isBlank()) rows else rows.filter { shelfRowMatches(it.album.title, it.album.aid, query) }

/** 同 [filterHistory]，数据源是「已缓存」那一列。 */
internal fun filterCached(rows: List<DoneRow>, query: String): List<DoneRow> =
    if (query.isBlank()) rows else rows.filter { shelfRowMatches(it.download.title, it.download.aid, query) }

// ---------- 浏览记录的时间分档 ----------

/**
 * 浏览记录的**时间档**。
 *
 * ## 为什么是分档，不是日期范围选择器
 *
 * 用户要的是「把范围收窄」，而绝大多数时候那句「更精确」指的是「上周左右的那些」，
 * 不是「8 月 3 日到 8 月 17 日」。而「任意起止」的代价不是筛选逻辑，是**要引进全 App
 * 唯一一个日历**（M3 `DateRangePicker` 是一整屏 modal，自带 header / 输入框 /
 * 编辑与日历的切换）—— 为了一个筛选冒出一套新的视觉语言，这笔账不划算。
 *
 * ## 语义
 *
 * 全部按**「最后一次看」**算（[ShelfRow.lastSeenAt]），也就是这一列自己的排序表达式
 * （`COALESCE(reading_progress.updatedAt, browse_history.viewedAt)`）。
 * 拿 `viewedAt` 筛会和排序对不上：一本三天前打开、刚刚又读了两页的书，
 * 按「进详情页那一刻」算会落到「更早」那一档里去。
 *
 * 四档互相**嵌套**（今天 ⊆ 近 7 天 ⊆ 近 30 天），「更早」是 30 天以外的那条尾巴 ——
 * 这是「近 N 天」这类档位通行的读法，用户按「越往回想不起来、就往越下面的档找」来用。
 *
 * @param label 工具条上那枚 chip 的文字，弹层里也是它。
 */
enum class HistoryTimeFilter(val label: String) {
    ALL("全部时间"),
    TODAY("今天"),
    WEEK("近 7 天"),
    MONTH("近 30 天"),
    OLDER("更早"),
}

private const val DAY_MS = 24L * 60 * 60 * 1000

/**
 * [seen] 落不落在 [time] 这一档里。
 *
 * ⚠️ **`seen` 取不到时不命中任何一档**（`ALL` 除外）—— 库里那一列是空的，
 * 证明不了它落在窗口里；把它捞出来等于**筛了还多给**，比漏掉更让人困惑
 * （「我筛的是今天，怎么冒出来一本没时间的」）。
 *
 * [zone] 只为「今天」这个**日历日**服务（「近 N 天」是滚动窗口，与时区无关）。
 * 显式传参是为了单测能钉死它 —— 拿 `systemDefault()` 当默认值的话，测试结果会跟着
 * 跑测机器的时区变。
 */
internal fun inHistoryTimeWindow(
    seen: Long?,
    time: HistoryTimeFilter,
    now: Long,
    zone: ZoneId,
): Boolean {
    if (time == HistoryTimeFilter.ALL) return true
    if (seen == null) return false
    return when (time) {
        // 上面已经返回；写出来只是为了让 `when` 穷尽，免得以后加档位时漏掉一支
        HistoryTimeFilter.ALL -> true
        HistoryTimeFilter.TODAY -> seen >= startOfDay(now, zone)
        HistoryTimeFilter.WEEK -> seen >= now - 7 * DAY_MS
        HistoryTimeFilter.MONTH -> seen >= now - 30 * DAY_MS
        HistoryTimeFilter.OLDER -> seen < now - 30 * DAY_MS
    }
}

/** [time] 这一档的记录。[ALL] 原样返回，不做无谓的 list 复制。 */
internal fun filterHistoryByTime(
    rows: List<ShelfRow>,
    time: HistoryTimeFilter,
    now: Long,
    zone: ZoneId,
): List<ShelfRow> =
    if (time == HistoryTimeFilter.ALL) {
        rows
    } else {
        rows.filter { inHistoryTimeWindow(it.lastSeenAt, time, now, zone) }
    }

/** [now] 当天的零点，按 [zone] 算。 */
private fun startOfDay(now: Long, zone: ZoneId): Long =
    Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        .atStartOfDay(zone).toInstant().toEpochMilli()
