package com.nekotoon.app.data.api

import com.nekotoon.app.data.api.dto.AccountData
import com.nekotoon.app.data.api.dto.AiCenterSummaryData
import com.nekotoon.app.data.api.dto.AiCrowdContribData
import com.nekotoon.app.data.api.dto.AiCrowdData
import com.nekotoon.app.data.api.dto.AiHallData
import com.nekotoon.app.data.api.dto.AiHallWatchData
import com.nekotoon.app.data.api.dto.AiMyTasksData
import com.nekotoon.app.data.api.dto.AlbumDetail
import com.nekotoon.app.data.api.dto.AlbumListData
import com.nekotoon.app.data.api.dto.ApiEnvelope
import com.nekotoon.app.data.api.dto.EmptyData
import com.nekotoon.app.data.api.dto.CategoryTreeData
import com.nekotoon.app.data.api.dto.ChaptersData
import com.nekotoon.app.data.api.dto.CnDirectStatusData
import com.nekotoon.app.data.api.dto.CommentsData
import com.nekotoon.app.data.api.dto.ContentBlocks
import com.nekotoon.app.data.api.dto.CorrectionResult
import com.nekotoon.app.data.api.dto.HomeData
import com.nekotoon.app.data.api.dto.McolorExchangeData
import com.nekotoon.app.data.api.dto.McolorResultData
import com.nekotoon.app.data.api.dto.McolorStatusData
import com.nekotoon.app.data.api.dto.MtrStatusData
import com.nekotoon.app.data.api.dto.OfficialFavClassListData
import com.nekotoon.app.data.api.dto.OfficialFavSyncData
import com.nekotoon.app.data.api.dto.OfficialFavoritesPageData
import com.nekotoon.app.data.api.dto.OfficialHistoryData
import com.nekotoon.app.data.api.dto.PagesData
import com.nekotoon.app.data.api.dto.RepairCheck
import com.nekotoon.app.data.api.dto.RepairCreated
import com.nekotoon.app.data.api.dto.RepairList
import com.nekotoon.app.data.api.dto.RepairTask
import kotlinx.serialization.json.JsonElement
import com.nekotoon.app.data.api.dto.SixinDialogData
import com.nekotoon.app.data.api.dto.SixinListData
import com.nekotoon.app.data.api.dto.SuggestData
import com.nekotoon.app.data.api.dto.TagStatusData
import com.nekotoon.app.data.api.dto.TagSuggestData
import com.nekotoon.app.data.api.dto.UploadAvatarData
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Field
import retrofit2.http.FieldMap
import retrofit2.http.FormUrlEncoded
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Url

/**
 * 全部接口。URL 用 [Url] 由调用方拼好 ——
 * 这样**一个 Retrofit 实例就能服务所有线路**，线路切换时只需换 URL 前缀，
 * 不必为每条线路各建一个 Retrofit。
 *
 * 调用一律经 `LineManager.withLine { base -> … }`，由它负责失败换线。
 */
interface WnacgService {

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

    /** `act=search&kw=&page=&sort=[&cate=][&c=]` —— ⚠️ 参数名是 **`kw`**，用 `q` 会返回 openresty 404。 */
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

    @GET
    suspend fun tagSuggest(@Url url: String): ApiEnvelope<TagSuggestData>

    @GET
    suspend fun tagStatus(@Url url: String): ApiEnvelope<TagStatusData>

    @FormUrlEncoded
    @POST
    suspend fun tagSubmit(
        @Url url: String,
        @Field("aid") aid: Long,
        @Field("tags") tags: String,
        @Field("source") source: String = "app",
    ): ApiEnvelope<CorrectionResult>

    @FormUrlEncoded
    @POST
    suspend fun tagReport(
        @Url url: String,
        @Field("aid") aid: Long,
        @Field("tag") tag: String,
        @Field("reason_type") reasonType: String,
        @Field("note") note: String,
    ): ApiEnvelope<CorrectionResult>

    @FormUrlEncoded
    @POST
    suspend fun titleSuggest(
        @Url url: String,
        @Field("aid") aid: Long,
        @Field("title") title: String,
        @Field("reason") reason: String,
        @Field("source") source: String = "app",
    ): ApiEnvelope<CorrectionResult>

    /** `act=chapters&sid=&page=&limit=&order=` —— 合集的章节列表。取自官方 OTA bundle，未真机验证。 */
    @GET
    suspend fun chapters(@Url url: String): ApiEnvelope<ChaptersData>

    /** `act=pages&aid=` ★ 阅读器核心。每次进阅读器都要重拉，URL 不可长期缓存。 */
    @GET
    suspend fun pages(@Url url: String): ApiEnvelope<PagesData>

    /**
     * `POST {base}/?ctl=api&act=login`，body 为 `account=&password=[&slider_pass=]`。
     *
     * ⚠️ **不是 GET。** 官方 1.2.5 bundle 的 `api(act, params)` 统一用
     * `method: 'POST'` + `Content-Type: application/x-www-form-urlencoded`，
     * 参数在 body 里。用 GET query 时服务端拿不到参数，会返回「未输入账号密码」。
     *
     * ⚠️ `slider_login_app = 1` 时服务端会要求 `slider_pass`（滑块验证），本版未实现滑块。
     */
    @FormUrlEncoded
    @POST
    suspend fun login(
        @Url url: String,
        @Field("account") account: String,
        @Field("password") password: String,
    ): ApiEnvelope<AccountData>

    /** `act=me` — 当前账号资料。**未登录时 body 返回 `code=401`。** */
    @GET
    suspend fun me(@Url url: String): ApiEnvelope<AccountData>

    @GET
    suspend fun blockGet(@Url url: String): ApiEnvelope<ContentBlocks>

    @FormUrlEncoded
    @POST
    suspend fun blockUpdate(@Url url: String, @FieldMap fields: Map<String, String>): ApiEnvelope<ContentBlocks>

    /** `act=logout` — 注销当前设备上的登录态。响应内容不读。 */
    @GET
    suspend fun logout(@Url url: String): ApiEnvelope<EmptyData>

    /** `POST act=update_profile` — 修改昵称、个人签名与性别。 */
    @FormUrlEncoded
    @POST
    suspend fun updateProfile(
        @Url url: String,
        @Field("nicename") nicename: String,
        @Field("psign") psign: String,
        @Field("u_sex") sex: Int,
    ): ApiEnvelope<EmptyData>

    /** `POST act=upload_avatar` — 上传头像（纯 Base64 图片字节）。 */
    @FormUrlEncoded
    @POST
    suspend fun uploadAvatar(
        @Url url: String,
        @Field("img") imgBase64: String,
    ): ApiEnvelope<UploadAvatarData>

    /** `act=comments&aid=&page=` */
    @GET
    suspend fun comments(@Url url: String): ApiEnvelope<CommentsData>

    /** `act=mtr_status&aid=` — 查询 AI 翻译状态与额度。 */
    @GET
    suspend fun mtrStatus(@Url url: String): ApiEnvelope<MtrStatusData>

    /** `POST act=mtr_request` — 发起 AI 翻译或众筹凑额度。 */
    @FormUrlEncoded
    @POST
    suspend fun mtrRequest(
        @Url url: String,
        @Field("aid") aid: String,
        @Field("pool") pool: Int,
    ): ApiEnvelope<MtrStatusData>

    /** `act=mtr_result&aid=` — 拉取整本译文 JSON（HTTP 404 返回 null，顶层可能无信封）。 */
    @GET
    suspend fun mtrResult(@Url url: String): Response<ResponseBody>

    /** `act=mcolor_status&aid=` — 查询 AI 上色状态、档位与额度。 */
    @GET
    suspend fun mcolorStatus(@Url url: String): ApiEnvelope<McolorStatusData>

    /** `POST act=mcolor_request` — 发起 AI 上色或众筹；`style` 为空时不传。 */
    @FormUrlEncoded
    @POST
    suspend fun mcolorRequest(
        @Url url: String,
        @FieldMap fields: Map<String, String>,
    ): ApiEnvelope<McolorStatusData>

    /** `act=mcolor_result&aid=` — 拉取已完成页的上色图 URL 映射表。 */
    @GET
    suspend fun mcolorResult(@Url url: String): ApiEnvelope<McolorResultData>

    @GET
    suspend fun mcolorRepairCheck(@Url url: String): ApiEnvelope<RepairCheck>

    @GET
    suspend fun mcolorRepairList(@Url url: String): ApiEnvelope<RepairList>

    @GET
    suspend fun mcolorRepairDetail(@Url url: String): ApiEnvelope<RepairTask>

    @FormUrlEncoded
    @POST
    suspend fun mcolorRepairCreate(@Url url: String, @FieldMap fields: Map<String, String>): ApiEnvelope<RepairCreated>

    @FormUrlEncoded
    @POST
    suspend fun mcolorRepairApply(
        @Url url: String,
        @Field("id") id: Long,
        @Field("ver") version: Int,
    ): ApiEnvelope<JsonElement>

    /** `POST act=mcolor_exchange` — 用翻译月卡天数兑换上色额度。 */
    @FormUrlEncoded
    @POST
    suspend fun mcolorExchange(
        @Url url: String,
        @Field("days") days: Int,
    ): ApiEnvelope<McolorExchangeData>

    /** `act=ai_center_summary&mod=` — 查询当前账号的 AI 翻译与 AI 上色额度及大厅概览。 */
    @GET
    suspend fun aiCenterSummary(@Url url: String): ApiEnvelope<AiCenterSummaryData>

    /** `act=ai_my_tasks&mod=&tab=&page=` — 我的 AI 任务列表与分类计数。 */
    @GET
    suspend fun aiMyTasks(@Url url: String): ApiEnvelope<AiMyTasksData>

    /** `act=ai_hall&mod=&view=&page=` — AI 任务大厅（总览 / 排队中 / 最近完成）。 */
    @GET
    suspend fun aiHall(@Url url: String): ApiEnvelope<AiHallData>

    /** `POST act=ai_hall_watch` — 订阅排队中任务的完成提醒。 */
    @FormUrlEncoded
    @POST
    suspend fun aiHallWatch(
        @Url url: String,
        @Field("mod") mod: String,
        @Field("aid") aid: String,
    ): ApiEnvelope<AiHallWatchData>

    /** `act=ai_crowd&mod=&sort=&page=` — AI 众筹翻译 / 众筹上色列表。 */
    @GET
    suspend fun aiCrowd(@Url url: String): ApiEnvelope<AiCrowdData>

    /** `POST act=ai_crowd_contrib` — 向众筹项目投入指定页数额度。 */
    @FormUrlEncoded
    @POST
    suspend fun aiCrowdContrib(
        @Url url: String,
        @Field("mod") mod: String,
        @Field("aid") aid: String,
        @Field("pages") pages: Int,
    ): ApiEnvelope<AiCrowdContribData>

    /** `act=sixin&page=` — 站内会话列表（`partner_uid == 0` 为系统通知）。 */
    @GET
    suspend fun sixinList(@Url url: String): ApiEnvelope<SixinListData>

    /** `act=sixin_dialog&repid=` — 拉取某会话消息流并在服务端自动标记已读。 */
    @GET
    suspend fun sixinDialog(@Url url: String): ApiEnvelope<SixinDialogData>

    /** `act=cn_direct_status` — 查询中国直连加速状态、流量额度与直连节点。 */
    @GET
    suspend fun cnDirectStatus(@Url url: String): ApiEnvelope<CnDirectStatusData>

    /** `act=fav_sync` — 官方书架全量/增量收藏同步。 */
    @GET
    suspend fun favSync(@Url url: String): ApiEnvelope<OfficialFavSyncData>

    /** `act=favorites&page=&favcid=` — 官方收藏分页列表（`fav_sync` 无数据时兜底）。 */
    @GET
    suspend fun officialFavorites(@Url url: String): ApiEnvelope<OfficialFavoritesPageData>

    /** `act=favclass&aid=` — 官方收藏分类列表（`aid=0` 查全部分类）。 */
    @GET
    suspend fun favclass(@Url url: String): ApiEnvelope<OfficialFavClassListData>

    /** `POST act=favclass_add` — 新建官方收藏分类，返回最新分类列表。 */
    @FormUrlEncoded
    @POST
    suspend fun favclassAdd(
        @Url url: String,
        @Field("name") name: String,
    ): ApiEnvelope<OfficialFavClassListData>

    /** `POST act=favclass_edit` — 重命名官方收藏分类，返回最新分类列表。 */
    @FormUrlEncoded
    @POST
    suspend fun favclassEdit(
        @Url url: String,
        @Field("id") id: Long,
        @Field("name") name: String,
    ): ApiEnvelope<OfficialFavClassListData>

    /** `POST act=favclass_del` — 删除官方收藏分类，返回最新分类列表。 */
    @FormUrlEncoded
    @POST
    suspend fun favclassDel(
        @Url url: String,
        @Field("id") id: Long,
    ): ApiEnvelope<OfficialFavClassListData>

    /** 加入官方收藏或移动分类，表单与官方弹窗的 rFavTo 一致。 */
    @FormUrlEncoded
    @POST
    suspend fun favAdd(
        @Url url: String,
        @Field("aid") aid: Long,
        @Field("favcid") favcid: Long,
    ): ApiEnvelope<JsonElement>

    /** `POST act=fav_del` — 取消官方收藏。 */
    @FormUrlEncoded
    @POST
    suspend fun favDel(
        @Url url: String,
        @Field("aid") aid: Long,
    ): ApiEnvelope<JsonElement>

    /** `act=history&page=` — 官方服务端浏览记录。 */
    @GET
    suspend fun officialHistory(@Url url: String): ApiEnvelope<OfficialHistoryData>

    /** `POST act=history_del` — 删除单条官方浏览记录。 */
    @FormUrlEncoded
    @POST
    suspend fun historyDel(
        @Url url: String,
        @Field("aid") aid: Long,
    ): ApiEnvelope<EmptyData>

    /** `POST act=history_clear` — 清空官方浏览记录。 */
    @FormUrlEncoded
    @POST
    suspend fun historyClear(
        @Url url: String,
        @FieldMap fields: Map<String, String> = emptyMap(),
    ): ApiEnvelope<EmptyData>

    /** `POST act=read_mark` — 向官方上报阅读进度。 */
    @FormUrlEncoded
    @POST
    suspend fun readMark(
        @Url url: String,
        @Field("aid") aid: Long,
        @Field("page") page: Int,
    ): ApiEnvelope<EmptyData>
}
