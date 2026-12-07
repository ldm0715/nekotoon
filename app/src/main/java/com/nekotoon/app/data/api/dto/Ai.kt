package com.nekotoon.app.data.api.dto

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
    val styles: List<McolorStyleOption>? = null,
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

/** `act=ai_center_summary` 的 `data`，一次返回 AI 翻译与 AI 上色额度。 */
@Serializable
data class AiCenterSummaryData(
    val mtr_quota: MtrQuotaData? = null,
    val color_quota: McolorQuotaData? = null,
    val mtr_maint: AiMaintData? = null,
    val color_maint: AiMaintData? = null,
)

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
