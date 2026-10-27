package com.nekotoon.app.ui.common

/**
 * 下载页 / 缓存页的一张卡：普通作品一行一张，同一合集的各话收成一张。
 *
 * [key] 是这张卡的身份（普通作品是 aid，合集是 sid），多选与 `LazyColumn` 的 key 都用它。
 */
sealed interface SeriesGroup<T> {
    val key: Long

    data class Single<T>(override val key: Long, val row: T) : SeriesGroup<T>

    data class Series<T>(override val key: Long, val rows: List<T>) : SeriesGroup<T>
}

/**
 * 按所属合集分组，**组的位置取它第一话出现的位置**，组内保持原顺序。
 * 这样上游 SQL 的排序（下载页按状态、缓存页按时间）对卡片仍然成立。
 */
fun <T> groupBySeries(rows: List<T>, aidOf: (T) -> Long, seriesOf: (T) -> Long?): List<SeriesGroup<T>> {
    val bySeries = rows.filter { seriesOf(it) != null }.groupBy { seriesOf(it)!! }
    val emitted = HashSet<Long>()
    return buildList {
        rows.forEach { row ->
            val sid = seriesOf(row)
            if (sid == null) {
                add(SeriesGroup.Single(aidOf(row), row))
            } else if (emitted.add(sid)) {
                add(SeriesGroup.Series(sid, bySeries.getValue(sid)))
            }
        }
    }
}

/** 把选中的卡片 key 展开成实际的 aid（合集展开成它的各话）。 */
fun <T> List<SeriesGroup<T>>.expandKeys(keys: Collection<Long>, aidOf: (T) -> Long): List<Long> =
    filter { it.key in keys }.flatMap { group ->
        when (group) {
            is SeriesGroup.Single -> listOf(aidOf(group.row))
            is SeriesGroup.Series -> group.rows.map(aidOf)
        }
    }
