package com.wnacgreader.app.data.repo

import com.wnacgreader.app.data.api.WnacgService
import com.wnacgreader.app.data.api.apiUrl
import com.wnacgreader.app.data.api.dto.AlbumDetail
import com.wnacgreader.app.data.api.dto.AlbumListData
import com.wnacgreader.app.data.api.dto.CategoryTreeData
import com.wnacgreader.app.data.api.dto.HomeData
import com.wnacgreader.app.data.api.dto.RankingType
import com.wnacgreader.app.data.api.dto.SuggestData
import com.wnacgreader.app.data.api.unwrap
import com.wnacgreader.app.data.net.LineManager

/**
 * 浏览相关的全部接口。
 *
 * 每个方法都经 [LineManager.withLine] 执行，网络层失败会自动换线路重试。
 */
class BrowseRepo(
    private val service: WnacgService,
    private val lines: LineManager,
) {

    suspend fun home(): HomeData = lines.withLine { base ->
        service.home(apiUrl(base, "home")).unwrap()
    }

    /**
     * 取一个**原始封面 URL** 当图片域名测速的样本。
     *
     * 封面 URL 不带 `verify`，可以持久化；页图 URL 不行（签名按 6 小时轮换）。
     * 返回的是 `//t4.wnacg.download/...` 这种原样值 —— **不要拿去喂 Coil**，
     * 它是 NXDOMAIN，只用来提取 subdomain。
     */
    suspend fun firstCoverSample(): String? = home()
        .sections.asSequence()
        .flatMap { it.items.asSequence() }
        .map { it.cover }
        .firstOrNull { it.isNotBlank() }

    /** 分类可能增减，**动态取树**而不是写死 ID 表。 */
    suspend fun categoryTree(): CategoryTreeData = lines.withLine { base ->
        service.categoryTree(apiUrl(base, "category_tree")).unwrap()
    }

    /**
     * 分类下的相册列表。
     *
     * ⚠️ 参数名是 **`cate_id`**，不是 `cate`。实测（2026-09-18）：
     *
     * | 参数 | pages | 返回列表 |
     * |---|---|---|
     * | 不带 / `cate=0` / `cate=5` / `cate=19` | 24910 | **完全相同** |
     * | `cate_id=0` | 24910 | 全部 |
     * | `cate_id=5` | 17590 | 同人誌（含全部子类） |
     *
     * 服务端**静默忽略未知参数** —— 不报错、不返回空，只是照常给全量列表。
     * 所以写错参数名的症状是「点任何分类列表都不变」，且没有任何报错可循。
     *
     * 顶级 id 和子类 id **都有效**（`cate_id=5` 返回 5 旗下全部子类的作品），
     * 不需要先降到叶子分类。
     *
     * ⚠️ `albums` **不支持排序** —— 固定按最新优先（id 倒序）。
     * 不要做「按图片数排序」这类功能，API 没有对应能力。
     */
    suspend fun albums(cateId: Int, page: Int): AlbumListData = lines.withLine { base ->
        service.albums(
            apiUrl(
                base,
                "albums",
                mapOf("cate_id" to cateId.toString(), "page" to page.toString()),
            ),
        ).unwrap()
    }

    /**
     * 搜索。
     *
     * ⚠️ 参数名是 **`kw`**，不是 `q` —— 用 `q=` 会返回 openresty 的 HTTP 404。
     * 响应体里那个 `"q":""` 是**误导字段**，不是查询词。
     */
    suspend fun search(keyword: String, page: Int): AlbumListData = lines.withLine { base ->
        service.search(
            apiUrl(base, "search", mapOf("kw" to keyword, "page" to page.toString())),
        ).unwrap()
    }

    /** 搜索联想，同样是 `kw`。 */
    suspend fun suggest(keyword: String): SuggestData = lines.withLine { base ->
        service.suggest(apiUrl(base, "suggest", mapOf("kw" to keyword))).unwrap()
    }

    /**
     * 排行榜。
     *
     * ⚠️ [type] 传错值服务端会**静默回退**到默认榜，不报错 —— 别指望通过报错发现问题。
     */
    suspend fun ranking(type: RankingType, page: Int): AlbumListData = lines.withLine { base ->
        service.ranking(
            apiUrl(base, "ranking", mapOf("type" to type.value, "page" to page.toString())),
        ).unwrap()
    }
}

/** 详情。 */
class DetailRepo(
    private val service: WnacgService,
    private val lines: LineManager,
) {
    /** 相册不存在时服务端返回 `code=404`，[unwrap] 会抛 `ApiException` 且 `isNotFound` 为 true。 */
    suspend fun detail(aid: Long): AlbumDetail = lines.withLine { base ->
        service.detail(apiUrl(base, "detail", mapOf("aid" to aid.toString()))).unwrap()
    }
}
