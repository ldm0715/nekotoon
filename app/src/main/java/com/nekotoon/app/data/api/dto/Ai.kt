package com.nekotoon.app.data.api.dto

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** AI 中心和搜索筛选共用的服务类型。 */
enum class AiMod(val api: String, val label: String) {
    MTR("mtr", "AI 翻译"),
    MCOLOR("mcolor", "AI 上色");

    val crowdTabLabel: String
        get() = if (this == MTR) "众筹翻译" else "众筹上色"

    companion object {
        fun fromApi(raw: String?): AiMod =
            if (raw.equals("mcolor", ignoreCase = true)) MCOLOR else MTR
    }
}

// ---------- AI 翻译（MTR） ----------

/** `act=mtr_status` 与 `act=mtr_request` 的 `data`。 */
@Serializable
data class MtrStatusData(
    val state: String = "none",
    @Serializable(with = FlexibleIntSerializer::class)
    val maint: Int = 0,
    @Serializable(with = FlexibleIntSerializer::class)
    val ahead: Int = 0,
    @Serializable(with = FlexibleIntSerializer::class)
    val eta: Int = 0,
    val progress: String = "",
    val msg: String = "",
    @Serializable(with = FlexibleIntSerializer::class)
    val need: Int = 0,
    @Serializable(with = FlexibleIntSerializer::class)
    val got: Int = 0,
    @Serializable(with = FlexibleIntSerializer::class)
    val days: Int = 0,
    @Serializable(with = FlexibleIntSerializer::class)
    val mine: Int = 0,
    val quota: Int? = null,
    val limit: Int? = null,
    val refill: Int? = null,
    val pages: Int? = null,
    val vip: Int? = null,
    val vip_until: Long? = null,
)

/** `act=mtr_result` 返回的整本译文数据（也直接作为本地缓存文件结构落盘）。 */
@Serializable
data class MtrResultData(
    @Serializable(with = FlexibleIntSerializer::class)
    val ver: Int = 0,
    val pages: List<MtrPageData> = emptyList(),
)

/** 单页译文信息。 */
@Serializable
data class MtrPageData(
    val path: String = "",
    @Serializable(with = FlexibleIntSerializer::class)
    val w: Int = 0,
    @Serializable(with = FlexibleIntSerializer::class)
    val h: Int = 0,
    val boxes: List<MtrBox> = emptyList(),
)

/** 单个气泡的归一化区域与繁/简译文及切分提示。 */
@Serializable
data class MtrBox(
    val x: Float = 0f,
    val y: Float = 0f,
    val w: Float = 0f,
    val h: Float = 0f,
    /** 是否竖排。 */
    @Serializable(with = FlexibleBooleanSerializer::class)
    val v: Boolean = false,
    /** 繁体译文。 */
    val zh: String = "",
    /** 简体译文。 */
    val zs: String = "",
    /** 繁体短语切分（优先不断词换行）。 */
    val pt: List<String> = emptyList(),
    /** 简体短语切分。 */
    val ps: List<String> = emptyList(),
    /** 繁体分词（回退换行）。 */
    val tk: List<String> = emptyList(),
    /** 简体分词。 */
    val tks: List<String> = emptyList(),
    /** 可选气泡自定义文字颜色（如 `#111`）。 */
    val c: String = "",
    @Serializable(with = FlexibleBooleanSerializer::class)
    val skip: Boolean = false,
)

// ---------- AI 上色（MCOLOR） ----------

/** 服务端下发的上色档位项（如 `default` 厚涂 / `lighting` 光影）。 */
@Serializable
data class McolorStyleOption(
    val key: String = "",
    val name: String = "",
)

/** 上色额度信息（在 `mcolor_status` 顶层扁平下发，在 `mcolor_exchange` 里嵌套为 `quota`）。 */
@Serializable
data class McolorQuotaData(
    @Serializable(with = FlexibleBooleanSerializer::class)
    val is_paid_user: Boolean = false,
    val free: Int? = null,
    val paid: Int? = null,
    val total: Int? = null,
    val eligible: Int? = null,
    val new_account_wait: Int? = null,
    val daily_gift: Int? = null,
    val vip_active: Int? = null,
    val vip_days: Int? = null,
    val vip_until: Long? = null,
    val vip_day_rate: Int? = null,
    val paid_expire: Long? = null,
    val paid_expire_date: String? = null,
    val paid_days_left: Int? = null,
    val exchange_valid_days: Int? = null,
    val pool_days: Int? = null,
)

/** `act=mcolor_status` 与 `act=mcolor_request` 的 `data`。 */
@Serializable
data class McolorStatusData(
    val state: String = "none",
    @Serializable(with = FlexibleIntSerializer::class)
    val done_pages: Int = 0,
    val colored_pages: Int? = null,
    @Serializable(with = FlexibleIntSerializer::class)
    val skip_pages: Int = 0,
    val pages: Int? = null,
    val need_pages: Int? = null,
    @Serializable(with = FlexibleIntSerializer::class)
    val ahead: Int = 0,
    @Serializable(with = FlexibleIntSerializer::class)
    val eta: Int = 0,
    @Serializable(with = FlexibleIntSerializer::class)
    val prio: Int = 0,
    val progress: String = "",
    val msg: String = "",
    val err_msg: String = "",
    @Serializable(with = FlexibleIntSerializer::class)
    val maint: Int = 0,
    val maint_msg: String = "",
    @Serializable(with = FlexibleIntSerializer::class)
    val need: Int = 0,
    @Serializable(with = FlexibleIntSerializer::class)
    val got: Int = 0,
    @Serializable(with = FlexibleIntSerializer::class)
    val days: Int = 0,
    @Serializable(with = FlexibleIntSerializer::class)
    val mine: Int = 0,
    @Serializable(with = FlexibleIntSerializer::class)
    val has_paid: Int = 0,
    val style: String = "",
    @Serializable(with = McolorOptionsSerializer::class)
    val styles: List<McolorStyleOption>? = null,
    @Serializable(with = McolorKeysSerializer::class)
    val completed_styles: List<String> = emptyList(),
    @Serializable(with = McolorStatesSerializer::class)
    val style_states: Map<String, McolorStatusData> = emptyMap(),
    @Serializable(with = FlexibleBooleanSerializer::class)
    val is_paid_user: Boolean = false,
    @Serializable(with = FlexibleBooleanSerializer::class)
    val has_other_style: Boolean = false,
    @Serializable(with = FlexibleBooleanSerializer::class)
    val can_request: Boolean = true,
    @Serializable(with = FlexibleIntSerializer::class)
    val result_ver: Int = 0,
    @Serializable(with = FlexibleBooleanSerializer::class)
    val finished: Boolean = false,
    // 额度字段（与官方 applyQuota 对齐）
    val free: Int? = null,
    val paid: Int? = null,
    val total: Int? = null,
    val eligible: Int? = null,
    val new_account_wait: Int? = null,
    val daily_gift: Int? = null,
    val vip_active: Int? = null,
    val vip_days: Int? = null,
    val vip_until: Long? = null,
    val vip_day_rate: Int? = null,
    val paid_expire: Long? = null,
    val paid_expire_date: String? = null,
    val paid_days_left: Int? = null,
    val exchange_valid_days: Int? = null,
    val pool_days: Int? = null,
) {
    fun toQuotaPatch(): McolorQuotaData = McolorQuotaData(
        is_paid_user = is_paid_user,
        free = free,
        paid = paid,
        total = total,
        eligible = eligible,
        new_account_wait = new_account_wait,
        daily_gift = daily_gift,
        vip_active = vip_active,
        vip_days = vip_days,
        vip_until = vip_until,
        vip_day_rate = vip_day_rate,
        paid_expire = paid_expire,
        paid_expire_date = paid_expire_date,
        paid_days_left = paid_days_left,
        exchange_valid_days = exchange_valid_days,
        pool_days = pool_days,
    )
}

/** `act=mcolor_result` 中单页的上色图地址。 */
@Serializable
data class McolorPageEntry(
    val url: String = "",
)

/** `act=mcolor_result` 的 `data`。 */
@Serializable
data class McolorResultData(
    @Serializable(with = McolorKeysSerializer::class)
    val completed_styles: List<String> = emptyList(),
    @Serializable(with = FlexibleMcolorPagesSerializer::class)
    val pages: Map<String, McolorPageEntry> = emptyMap(),
    val done_pages: Int? = null,
    val colored_pages: Int? = null,
    @Serializable(with = FlexibleIntSerializer::class)
    val skip_pages: Int = 0,
    val style: String = "",
    @Serializable(with = FlexibleIntSerializer::class)
    val ver: Int = 0,
)

/** `act=mcolor_exchange` 的 `data`。 */
@Serializable
data class McolorExchangeData(
    val msg: String = "",
    val quota: McolorQuotaData? = null,
)

/** `act=ai_center_summary` 中的 AI 翻译额度信息。 */
@Serializable
data class MtrQuotaData(
    val quota: Int? = null,
    val limit: Int? = null,
    val refill: Int? = null,
    val vip: Int? = null,
    val vip_until: Long? = null,
)

/** `act=ai_center_summary` 中的服务维护状态。 */
@Serializable
data class AiMaintData(
    @Serializable(with = FlexibleIntSerializer::class)
    val maint: Int = 0,
    val msg: String = "",
)

/** 任务大厅总览统计（同时由 `ai_center_summary` 与 `ai_hall` 下发）。 */
@Serializable
data class AiHallSummaryData(
    @Serializable(with = FlexibleIntSerializer::class)
    val running: Int = 0,
    @Serializable(with = FlexibleIntSerializer::class)
    val queued: Int = 0,
    @Serializable(with = FlexibleIntSerializer::class)
    val done_today: Int = 0,
    @Serializable(with = FlexibleIntSerializer::class)
    val pool_cnt: Int = 0,
    val done_total: Int? = null,
)

/** `act=ai_center_summary` 的 `data`，一次返回 AI 翻译与 AI 上色额度及大厅概览。 */
@Serializable
data class AiCenterSummaryData(
    val mtr_quota: MtrQuotaData? = null,
    val color_quota: McolorQuotaData? = null,
    val mtr_maint: AiMaintData? = null,
    val color_maint: AiMaintData? = null,
    @Serializable(with = FlexibleNullableHallSummarySerializer::class)
    val mtr_summary: AiHallSummaryData? = null,
    @Serializable(with = FlexibleNullableHallSummarySerializer::class)
    val color_summary: AiHallSummaryData? = null,
)

// ---------- AI 中心：我的任务 / 任务大厅 / 众筹 ----------

/** `act=ai_my_tasks` 各子状态数量。 */
@Serializable
data class AiMyTasksCounts(
    @Serializable(with = FlexibleIntSerializer::class)
    val all: Int = 0,
    @Serializable(with = FlexibleIntSerializer::class)
    val active: Int = 0,
    @Serializable(with = FlexibleIntSerializer::class)
    val pool: Int = 0,
    @Serializable(with = FlexibleIntSerializer::class)
    val done: Int = 0,
    @Serializable(with = FlexibleIntSerializer::class)
    val failed: Int = 0,
)

/** `act=ai_my_tasks` 的单条任务。 */
@Serializable
data class AiMyTaskRow(
    @Serializable(with = FlexibleLongSerializer::class)
    val aid: Long = 0L,
    val cover: String = "",
    val name: String = "",
    val cate_name: String = "",
    @Serializable(with = FlexibleIntSerializer::class)
    val pages: Int = 0,
    val tab_key: String = "",
    val state: String = "",
    val state_text: String = "",
    @Serializable(with = FlexibleIntSerializer::class)
    val prio: Int = 0,
    @Serializable(with = FlexibleIntSerializer::class)
    val pool_need: Int = 0,
    @Serializable(with = FlexibleIntSerializer::class)
    val pool_got: Int = 0,
    @Serializable(with = FlexibleIntSerializer::class)
    val pool_pct: Int = 0,
    val hint: String = "",
    @Serializable(with = FlexibleIntSerializer::class)
    val my_pages: Int = 0,
    val time_str: String = "",
)

/** `act=ai_my_tasks` 的 `data`。 */
@Serializable
data class AiMyTasksData(
    val rows: List<AiMyTaskRow> = emptyList(),
    @Serializable(with = FlexibleNullableMyTasksCountsSerializer::class)
    val counts: AiMyTasksCounts? = null,
    @Serializable(with = FlexibleIntSerializer::class)
    val page: Int = 1,
    @Serializable(with = FlexibleIntSerializer::class)
    val pages: Int = 1,
)

/** `act=ai_hall` 的单条记录（兼容 `view=queue` 排队项与 `view=done` 已完成项）。 */
@Serializable
data class AiHallRow(
    @Serializable(with = FlexibleLongSerializer::class)
    val aid: Long = 0L,
    val cover: String = "",
    val name: String = "",
    val cate_name: String = "",
    @Serializable(with = FlexibleIntSerializer::class)
    val pages: Int = 0,
    @Serializable(with = FlexibleIntSerializer::class)
    val status: Int = 0,
    @Serializable(with = FlexibleIntSerializer::class)
    val rank: Int = 0,
    @Serializable(with = FlexibleIntSerializer::class)
    val prio: Int = 0,
    val progress: String = "",
    @Serializable(with = FlexibleIntSerializer::class)
    val eta_min: Int = 0,
    @Serializable(with = FlexibleIntSerializer::class)
    val wait_min: Int = 0,
    @Serializable(with = FlexibleBooleanSerializer::class)
    val watching: Boolean = false,
    val done_time: String = "",
    @Serializable(with = FlexibleBooleanSerializer::class)
    val has_mtr: Boolean = false,
    @Serializable(with = FlexibleBooleanSerializer::class)
    val has_mcolor: Boolean = false,
)

/** `act=ai_hall` 的 `data`。 */
@Serializable
data class AiHallData(
    @Serializable(with = FlexibleNullableHallSummarySerializer::class)
    val summary: AiHallSummaryData? = null,
    val rows: List<AiHallRow> = emptyList(),
    @Serializable(with = FlexibleIntSerializer::class)
    val page: Int = 1,
    @Serializable(with = FlexibleIntSerializer::class)
    val pages: Int = 1,
)

/** `act=ai_hall_watch` 的 `data`。 */
@Serializable
data class AiHallWatchData(
    val msg: String = "",
)

/** `act=ai_crowd` 顶层附带的当前用户可用额度（翻译用 `quota`，上色用 `total`）。 */
@Serializable
data class AiCrowdQuotaData(
    val quota: Int? = null,
    val total: Int? = null,
)

/** `act=ai_crowd` 的单条众筹项目。 */
@Serializable
data class AiCrowdRow(
    @Serializable(with = FlexibleLongSerializer::class)
    val aid: Long = 0L,
    val cover: String = "",
    val name: String = "",
    val cate_name: String = "",
    @Serializable(with = FlexibleIntSerializer::class)
    val left_need: Int = 0,
    @Serializable(with = FlexibleIntSerializer::class)
    val prio: Int = 0,
    @Serializable(with = FlexibleIntSerializer::class)
    val pct: Int = 0,
    @Serializable(with = FlexibleIntSerializer::class)
    val got: Int = 0,
    @Serializable(with = FlexibleIntSerializer::class)
    val need: Int = 0,
    @Serializable(with = FlexibleIntSerializer::class)
    val days_left: Int = 0,
    @Serializable(with = FlexibleIntSerializer::class)
    val contributors: Int = 0,
    @Serializable(with = FlexibleIntSerializer::class)
    val mine: Int = 0,
    val ctime_str: String = "",
)

/** `act=ai_crowd` 的 `data`。 */
@Serializable
data class AiCrowdData(
    val rows: List<AiCrowdRow> = emptyList(),
    @Serializable(with = FlexibleNullableCrowdQuotaSerializer::class)
    val quota: AiCrowdQuotaData? = null,
    @Serializable(with = FlexibleIntSerializer::class)
    val page: Int = 1,
    @Serializable(with = FlexibleIntSerializer::class)
    val pages: Int = 1,
)

/** `act=ai_crowd_contrib` 返回的 `data.status`。 */
@Serializable
data class AiCrowdContribStatus(
    val state: String = "",
)

/** `act=ai_crowd_contrib` 的 `data`。 */
@Serializable
data class AiCrowdContribData(
    val msg: String = "",
    @Serializable(with = FlexibleNullableCrowdStatusSerializer::class)
    val status: AiCrowdContribStatus? = null,
)

/** 兼容 PHP 将空对象序列化成 `[]` 或 `null` 的可空对象反序列化基类。 */
internal abstract class FlexibleNullableObjectSerializer<T : Any>(
    private val delegate: KSerializer<T>,
) : KSerializer<T?> {
    override val descriptor = delegate.descriptor

    override fun deserialize(decoder: Decoder): T? {
        val json = decoder as? JsonDecoder ?: return delegate.deserialize(decoder)
        val element = json.decodeJsonElement()
        if (element !is JsonObject) return null
        return json.json.decodeFromJsonElement(delegate, element)
    }

    @OptIn(ExperimentalSerializationApi::class)
    override fun serialize(encoder: Encoder, value: T?) {
        if (value == null) encoder.encodeNull() else delegate.serialize(encoder, value)
    }
}

internal object FlexibleNullableHallSummarySerializer :
    FlexibleNullableObjectSerializer<AiHallSummaryData>(AiHallSummaryData.serializer())

internal object FlexibleNullableMyTasksCountsSerializer :
    FlexibleNullableObjectSerializer<AiMyTasksCounts>(AiMyTasksCounts.serializer())

internal object FlexibleNullableCrowdQuotaSerializer :
    FlexibleNullableObjectSerializer<AiCrowdQuotaData>(AiCrowdQuotaData.serializer())

internal object FlexibleNullableCrowdStatusSerializer :
    FlexibleNullableObjectSerializer<AiCrowdContribStatus>(AiCrowdContribStatus.serializer())

/** 兼容服务端把空对象序列化成 PHP 空数组 `[]` 或 `null` 的情况。 */
internal object FlexibleMcolorPagesSerializer : KSerializer<Map<String, McolorPageEntry>> {
    private val delegate = MapSerializer(String.serializer(), McolorPageEntry.serializer())
    override val descriptor = delegate.descriptor

    override fun deserialize(decoder: Decoder): Map<String, McolorPageEntry> {
        val json = decoder as? JsonDecoder ?: return delegate.deserialize(decoder)
        return when (val element = json.decodeJsonElement()) {
            is JsonNull, is JsonArray -> emptyMap()
            is JsonObject -> buildMap(element.size) {
                element.forEach { (key, value) ->
                    val url = when (value) {
                        is JsonObject -> (value["url"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                        is JsonPrimitive -> value.contentOrNull.orEmpty()
                        else -> ""
                    }
                    put(key, McolorPageEntry(url = url))
                }
            }
            else -> emptyMap()
        }
    }

    override fun serialize(encoder: Encoder, value: Map<String, McolorPageEntry>) {
        delegate.serialize(encoder, value)
    }
}
