package com.nekotoon.app.data.repo

import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.data.api.dto.AlbumListData
import com.nekotoon.app.data.api.dto.HomeSection
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException

/** 同一次首页刷新共用分类分页，转屏和分栏时复用已取到的作品。 */
internal class HomeCategoryPages(
    private val pageSize: Int,
    private val fetch: suspend (cateId: Int, page: Int, limit: Int) -> AlbumListData,
) {
    private val pages = ConcurrentHashMap<Pair<Int, Int>, AlbumListData>()

    suspend fun firstPage(cateId: Int): List<AlbumBrief> = page(cateId, 1).list

    /** 原推荐优先，按组内作品 ID 去重。分类接口可能忽略 limit 或返回重叠页。 */
    suspend fun fill(section: HomeSection, target: Int): HomeSection {
        val items = section.items.distinctBy { it.id }.toMutableList()
        if (items.size >= target) return section.copy(items = items)
        val seen = items.mapTo(HashSet()) { it.id }
        for (number in 1..MAX_PAGES) {
            val data = page(section.cate_id, number)
            val previousSize = items.size
            for (album in data.list) {
                if (seen.add(album.id)) items += album
                if (items.size >= target) break
            }
            if (items.size >= target || data.ended || data.has_more == false) break
            if (data.list.isEmpty() && data.pages == null && data.has_more != true) break
            if (data.pages != null && number >= data.pages) break
            if (data.total != null && seen.size >= data.total) break
            if (number > 1 && data.list.isNotEmpty() && items.size == previousSize) break
        }
        return section.copy(items = items)
    }

    private suspend fun page(cateId: Int, number: Int): AlbumListData {
        val key = cateId to number
        pages[key]?.let { return it }
        val data = try {
            fetch(cateId, number, pageSize)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // 单个分类失败时保留已有推荐，下拉刷新再试。
            AlbumListData()
        }
        pages[key] = data
        return data
    }

    private companion object {
        const val MAX_PAGES = 3
    }
}
