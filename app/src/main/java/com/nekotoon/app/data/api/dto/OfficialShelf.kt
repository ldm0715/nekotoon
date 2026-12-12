package com.nekotoon.app.data.api.dto

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** `act=fav_sync` 的单条作品记录。字段取自官方 1.2.5 OTA `shelf_sync_v3`。 */
@Serializable
data class OfficialFavItemDto(
    @Serializable(with = FlexibleLongSerializer::class)
    val id: Long = 0L,
    @Serializable(with = FlexibleStringSerializer::class)
    val title: String = "",
    @Serializable(with = FlexibleStringSerializer::class)
    val cover: String = "",
    @Serializable(with = FlexibleStringSerializer::class)
    val category: String = "",
    @Serializable(with = FlexibleIntSerializer::class)
    val cate_id: Int = 0,
    @Serializable(with = FlexibleLongSerializer::class)
    val favcid: Long = 0L,
    /** 服务端可能返回秒级数字或日期字符串，统一规范化为毫秒时间戳。 */
    @Serializable(with = FlexibleEpochMillisSerializer::class)
    val favTime: Long = 0L,
    @Serializable(with = FlexibleBooleanSerializer::class)
    val is_series: Boolean = false,
    @Serializable(with = FlexibleIntSerializer::class)
    val series_status: Int = 0,
    @Serializable(with = FlexibleIntSerializer::class)
    val pages: Int = 0,
    @Serializable(with = FlexibleBooleanSerializer::class)
    val has_mtr: Boolean = false,
    @Serializable(with = FlexibleBooleanSerializer::class)
    val has_mcolor: Boolean = false,
)

/** `act=fav_sync` 的 `data`。 */
@Serializable
data class OfficialFavSyncData(
    val list: List<OfficialFavItemDto> = emptyList(),
    @Serializable(with = FlexibleIntSerializer::class)
    val total: Int = 0,
    @Serializable(with = FlexibleBooleanSerializer::class)
    val has_more: Boolean = false,
    @Serializable(with = FlexibleLongSerializer::class)
    val now: Long = 0L,
    /**
     * 增量同步带 `ids=1` 时返回服务端当前全量收藏列表：
     * 官方 1.2.5 `shelf_sync_v3` 中 `ids` 的元素是 `[aid, favcid]` 二元组数组（也兼容纯 aid 数字/字符串）。
     */
    @Serializable(with = OfficialFavIdListSerializer::class)
    val ids: List<OfficialFavIdPair>? = null,
)

/** `fav_sync` 增量对账项：作品 id 与所属分类 id（`favcid == null` 表示仅返回了 aid）。 */
data class OfficialFavIdPair(
    val aid: Long,
    val favcid: Long? = null,
)

internal object OfficialFavIdListSerializer : KSerializer<List<OfficialFavIdPair>?> {
    private val delegate = ListSerializer(Long.serializer())
    override val descriptor = delegate.descriptor

    override fun deserialize(decoder: Decoder): List<OfficialFavIdPair>? {
        val json = decoder as? JsonDecoder ?: return null
        val element = json.decodeJsonElement()
        if (element is JsonNull || element !is JsonArray) return null
        return element.mapNotNull { item ->
            when (item) {
                is JsonArray -> {
                    val aid = (item.getOrNull(0) as? JsonPrimitive)?.let { p ->
                        p.longOrNull ?: p.content.trim().toLongOrNull()
                    } ?: return@mapNotNull null
                    val favcid = (item.getOrNull(1) as? JsonPrimitive)?.let { p ->
                        p.longOrNull ?: p.content.trim().toLongOrNull()
                    }
                    if (aid > 0L) OfficialFavIdPair(aid = aid, favcid = favcid) else null
                }
                is JsonPrimitive -> {
                    val aid = item.longOrNull ?: item.content.trim().toLongOrNull() ?: return@mapNotNull null
                    if (aid > 0L) OfficialFavIdPair(aid = aid, favcid = null) else null
                }
                else -> null
            }
        }
    }

    override fun serialize(encoder: Encoder, value: List<OfficialFavIdPair>?) {
        delegate.serialize(encoder, value?.map { it.aid }.orEmpty())
    }
}

/** `act=favorites&page=&favcid=` 的分页返回（作 `fav_sync` 为空时的兜底）。 */
@Serializable
data class OfficialFavoritesPageData(
    val list: List<OfficialFavItemDto> = emptyList(),
    @Serializable(with = FlexibleIntSerializer::class)
    val total: Int = 0,
    @Serializable(with = FlexibleIntSerializer::class)
    val pages: Int = 0,
)

/** 官方收藏分类条目（`act=favclass` / `favclass_add` / `favclass_edit` / `favclass_del`）。 */
@Serializable
data class OfficialFavClassDto(
    @Serializable(with = FlexibleLongSerializer::class)
    val id: Long = 0L,
    @Serializable(with = FlexibleStringSerializer::class)
    val name: String = "",
)

/** `act=favclass` 及增删改接口的 `data`。 */
@Serializable
data class OfficialFavClassListData(
    val list: List<OfficialFavClassDto> = emptyList(),
    @Serializable(with = FlexibleBooleanSerializer::class)
    val faved: Boolean = false,
    @Serializable(with = FlexibleLongSerializer::class)
    val favcid: Long = 0L,
)

/** `act=history` 的单条记录。 */
@Serializable
data class OfficialHistoryItemDto(
    @Serializable(with = FlexibleLongSerializer::class)
    val id: Long = 0L,
    @Serializable(with = FlexibleStringSerializer::class)
    val title: String = "",
    @Serializable(with = FlexibleStringSerializer::class)
    val cover: String = "",
    @Serializable(with = FlexibleStringSerializer::class)
    val category: String = "",
    @Serializable(with = FlexibleIntSerializer::class)
    val pages: Int = 0,
    @Serializable(with = FlexibleBooleanSerializer::class)
    val is_series: Boolean = false,
    @Serializable(with = FlexibleIntSerializer::class)
    val series_status: Int = 0,
    @Serializable(with = FlexibleBooleanSerializer::class)
    val has_mtr: Boolean = false,
    @Serializable(with = FlexibleBooleanSerializer::class)
    val has_mcolor: Boolean = false,
    @Serializable(with = FlexibleStringSerializer::class)
    val viewTime: String = "",
    @Serializable(with = FlexibleIntSerializer::class)
    val readChIdx: Int = 0,
)

/** `act=history` 的 `data`。 */
@Serializable
data class OfficialHistoryData(
    val list: List<OfficialHistoryItemDto> = emptyList(),
    @Serializable(with = FlexibleIntSerializer::class)
    val total: Int = 0,
    @Serializable(with = FlexibleBooleanSerializer::class)
    val has_more: Boolean = false,
)

/**
 * 兼容秒级/毫秒级时间戳以及 `yyyy-MM-dd HH:mm:ss` / `yyyy-MM-dd` 字符串的反序列化器，
 * 输出统一为毫秒时间戳（无法解析时返回 0L）。
 */
internal object FlexibleEpochMillisSerializer : KSerializer<Long> {
    override val descriptor = PrimitiveSerialDescriptor("FlexibleEpochMillis", PrimitiveKind.LONG)

    override fun deserialize(decoder: Decoder): Long {
        val json = decoder as? JsonDecoder ?: return decoder.decodeLong()
        val element = json.decodeJsonElement()
        if (element !is JsonPrimitive || element is JsonNull) return 0L
        element.longOrNull?.let { return normalizeEpochMillis(it) }
        return parseEpochMillisString(element.content)
    }

    override fun serialize(encoder: Encoder, value: Long) = encoder.encodeLong(value)
}

/** 将秒或毫秒数字时间戳统一转为毫秒。 */
internal fun normalizeEpochMillis(raw: Long): Long = when {
    raw <= 0L -> 0L
    raw < 10_000_000_000L -> raw * 1000L
    else -> raw
}

private val DATE_TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
private val DATE_MINUTE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
private val DATE_ONLY_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd")

/** 解析服务端可能返回的纯数字字符串或常见日期文本为毫秒时间戳。 */
internal fun parseEpochMillisString(raw: String, zone: ZoneId = ZoneId.systemDefault()): Long {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return 0L
    trimmed.toLongOrNull()?.let { return normalizeEpochMillis(it) }
    return runCatching {
        LocalDateTime.parse(trimmed, DATE_TIME_FMT).atZone(zone).toInstant().toEpochMilli()
    }.recoverCatching {
        LocalDateTime.parse(trimmed, DATE_MINUTE_FMT).atZone(zone).toInstant().toEpochMilli()
    }.recoverCatching {
        LocalDate.parse(trimmed, DATE_ONLY_FMT).atStartOfDay(zone).toInstant().toEpochMilli()
    }.getOrDefault(0L)
}
