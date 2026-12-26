package com.nekotoon.app.data.api.dto

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * `act=chapters&sid=&page=&limit=&order=` 的 `data`。
 *
 * 字段取自官方 OTA bundle 的 `rChapters`，未真机抓包。
 */
@Serializable
data class ChaptersData(
    val list: List<ChapterBrief> = emptyList(),
    val total: Int = 0,
)

/** 合集里的一话。[id] 就是这一话自己的 aid，阅读走 `act=pages&aid=`。 */
@Serializable
data class ChapterBrief(
    @Serializable(with = FlexibleLongSerializer::class)
    val id: Long = 0,
    val title: String = "",
    val cover: String = "",
    /** 话序，从 1 开始 */
    @Serializable(with = FlexibleIntSerializer::class)
    val idx: Int = 0,
    val pages: Int = 0,
    val time: String = "",
    @Serializable(with = FlexibleBooleanSerializer::class)
    val has_mtr: Boolean = false,
    @Serializable(with = FlexibleBooleanSerializer::class)
    val has_mcolor: Boolean = false,
    val mcolor_style: String = "",
    @Serializable(with = McolorKeysSerializer::class)
    val mcolor_styles: List<String> = emptyList(),
)

/** 章节详情里的 `series`：所属合集与相邻两话。 */
@Serializable
data class SeriesRef(
    @Serializable(with = FlexibleLongSerializer::class)
    val id: Long = 0,
    val title: String = "",
    @Serializable(with = FlexibleIntSerializer::class)
    val idx: Int = 0,
    @Serializable(with = FlexibleIntSerializer::class)
    val total: Int = 0,
    @Serializable(with = FlexibleLongSerializer::class)
    val prev_aid: Long = 0,
    @Serializable(with = FlexibleLongSerializer::class)
    val next_aid: Long = 0,
)

/**
 * 数字、数字字符串、空串 / null 都吃的 Long，后两者落 0。
 *
 * 合集相关字段官方客户端一律 `Number()` / `String()` 包一层，线上形状未确认。
 */
internal object FlexibleLongSerializer : KSerializer<Long> {
    override val descriptor = PrimitiveSerialDescriptor("FlexibleLong", PrimitiveKind.LONG)

    override fun deserialize(decoder: Decoder): Long {
        val json = decoder as? JsonDecoder ?: return decoder.decodeLong()
        val element = json.decodeJsonElement() as? JsonPrimitive ?: return 0
        return element.longOrNull ?: element.content.trim().toLongOrNull() ?: 0
    }

    override fun serialize(encoder: Encoder, value: Long) = encoder.encodeLong(value)
}

/** 同 [FlexibleLongSerializer]，Int 版。 */
internal object FlexibleIntSerializer : KSerializer<Int> {
    override val descriptor = PrimitiveSerialDescriptor("FlexibleInt", PrimitiveKind.INT)

    override fun deserialize(decoder: Decoder): Int {
        val json = decoder as? JsonDecoder ?: return decoder.decodeInt()
        val element = json.decodeJsonElement() as? JsonPrimitive ?: return 0
        return (element.longOrNull ?: element.content.trim().toLongOrNull() ?: 0).toInt()
    }

    override fun serialize(encoder: Encoder, value: Int) = encoder.encodeInt(value)
}
