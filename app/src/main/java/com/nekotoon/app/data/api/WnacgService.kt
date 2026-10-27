package com.nekotoon.app.data.api

import com.nekotoon.app.data.api.dto.AlbumDetail
import com.nekotoon.app.data.api.dto.AlbumListData
import com.nekotoon.app.data.api.dto.ApiEnvelope
import com.nekotoon.app.data.api.dto.AppConfigData
import com.nekotoon.app.data.api.dto.CategoryTreeData
import com.nekotoon.app.data.api.dto.ChaptersData
import com.nekotoon.app.data.api.dto.CommentsData
import com.nekotoon.app.data.api.dto.HomeData
import com.nekotoon.app.data.api.dto.PagesData
import com.nekotoon.app.data.api.dto.SuggestData
import retrofit2.http.GET
import retrofit2.http.Url

/**
 * 全部接口。URL 用 [Url] 由调用方拼好 ——
 * 这样**一个 Retrofit 实例就能服务所有线路**，线路切换时只需换 URL 前缀，
 * 不必为每条线路各建一个 Retrofit。
 *
 * 调用一律经 `LineManager.withLine { base -> … }`，由它负责失败换线。
 */
interface WnacgService {

    /** `act=app_config` —— 线路列表 + 图片域名池。`data.payload` 是 JSON **字符串**，需二次解析。 */
    @GET
    suspend fun appConfig(@Url url: String): ApiEnvelope<AppConfigData>

    /** `act=home` */
    @GET
    suspend fun home(@Url url: String): ApiEnvelope<HomeData>

    /** `act=category_tree` */
    @GET
    suspend fun categoryTree(@Url url: String): ApiEnvelope<CategoryTreeData>

    /**
     * `act=albums&cate_id=&page=` —— ⚠️ **不支持排序**，固定按最新优先。
     *
     * ⚠️ 参数名是 **`cate_id`**，用 `cate` 会被**静默忽略**（返回全量列表、不报错）。
     */
    @GET
    suspend fun albums(@Url url: String): ApiEnvelope<AlbumListData>

    /** `act=search&kw=&page=` —— ⚠️ 参数名是 **`kw`**，用 `q` 会返回 openresty 404。 */
    @GET
    suspend fun search(@Url url: String): ApiEnvelope<AlbumListData>

    /** `act=suggest&kw=` —— 同样是 `kw`。 */
    @GET
    suspend fun suggest(@Url url: String): ApiEnvelope<SuggestData>

    /** `act=ranking&type=&page=` —— ⚠️ `type` 传错会**静默回退**到默认榜，不报错。 */
    @GET
    suspend fun ranking(@Url url: String): ApiEnvelope<AlbumListData>

    /** `act=also_read&aid=&limit=` —— 详情页「看过这本的人也看了」。新版客户端新增，未真机验证。 */
    @GET
    suspend fun alsoRead(@Url url: String): ApiEnvelope<AlbumListData>

    /** `act=tag_rec&aid=&limit=` —— 详情页「相似标签推荐」。新版客户端新增，未真机验证。 */
    @GET
    suspend fun tagRec(@Url url: String): ApiEnvelope<AlbumListData>

    /**
     * `act=user_albums&uid=&limit=&cursor=` —— 某个投稿者的作品。
     * ⚠️ 不是 `page` 翻页，是 cursor；首页不带 `cursor`。
     */
    @GET
    suspend fun userAlbums(@Url url: String): ApiEnvelope<AlbumListData>

    /** `act=detail&aid=[&sid=]` —— 带 `sid` 时返回 `series`（所属合集与相邻两话）。 */
    @GET
    suspend fun detail(@Url url: String): ApiEnvelope<AlbumDetail>

    /** `act=chapters&sid=&page=&limit=&order=` —— 合集的章节列表。取自官方 OTA bundle，未真机验证。 */
    @GET
    suspend fun chapters(@Url url: String): ApiEnvelope<ChaptersData>

    /** `act=pages&aid=` ★ 阅读器核心。每次进阅读器都要重拉，URL 不可长期缓存。 */
    @GET
    suspend fun pages(@Url url: String): ApiEnvelope<PagesData>

    /** `act=comments&aid=&page=` */
    @GET
    suspend fun comments(@Url url: String): ApiEnvelope<CommentsData>
}
