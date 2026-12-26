package com.nekotoon.app.data.api.dto

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonTransformingSerializer
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/**
 * 所有接口的统一信封。
 *
 * ⚠️ 服务端**恒返回 HTTP 200**，错误在 body 的 [code] 里，不要依赖 HTTP 状态码。
 *
 * | code | 含义 |
 * |---|---|
 * | `0` | 成功 |
 * | `1` | 参数错误 |
 * | `401` | 需要登录（阅读器接口不会出现） |
 * | `404` | 作品不存在 |
 */
@Serializable
data class ApiEnvelope<T>(
    val code: Int,
    val msg: String? = null,
    val data: T? = null,
)

/**
 * `app_config` 的 `data`。
 *
 * ⚠️ [payload] 是**一个 JSON 字符串**，不是对象，需要二次解析成 [AppConfigPayload]。
 */
@Serializable
data class AppConfigData(
    val payload: String,
    val sig: String? = null,
)

/**
 * 分页列表的通用 `data`。`albums` / `search` / `ranking` 共用。
 *
 * 字段全部可选：`albums` 给 `total`+`pages`，`search` 给 `count`+`q`，`ranking` 只给 `list`+`page`。
 */
@Serializable
data class AlbumListData(
    @Serializable(with = AlbumItemsSerializer::class)
    val list: List<AlbumBrief> = emptyList(),
    @Serializable(with = OptionalPageNumberSerializer::class)
    val total: Int? = null,
    @Serializable(with = OptionalPageNumberSerializer::class)
    val pages: Int? = null,
    @Serializable(with = FlexibleIntSerializer::class)
    val page: Int = 1,
    @Serializable(with = OptionalPageNumberSerializer::class)
    val count: Int? = null,
    @Serializable(with = FlexibleNullableBooleanSerializer::class)
    val has_more: Boolean? = null,
    /** ⚠️ 误导性字段：`search` 恒返回空串，**不代表查询词**。查询词在请求参数 `kw` 里。 */
    val q: String? = null,
    /**
     * 分类、排行和投稿者列表的下一页游标。
     * ⚠️ 线上字段就是 camelCase `nextCursor`，不要按本文件其余字段的习惯改成 snake_case。
     */
    @Serializable(with = FlexibleLongSerializer::class)
    val nextCursor: Long = 0,
    /**
     * 是否已到末页。
     *
     * ⚠️ **同一个字段在不同接口里形状不同**：`ranking` 的推荐位给整数 `"ended":1`，
     * `user_albums` 给布尔 `"ended":false`。按单一类型建模会让整个响应解析失败。
     * 用 [FlexibleBooleanSerializer] 两种都吃。
     */
    @Serializable(with = FlexibleBooleanSerializer::class)
    val ended: Boolean = false,
    /** `user_albums` 的投稿者信息；其余接口不返回。 */
    val user: UserBrief? = null,
    /** `act=search` 的下一页游标字符串，翻页时作为参数 `c` 传回；无下一页时为空串或 null。 */
    val next: String? = null,
    /**
     * `act=search` 返回的全量分类统计（分类 ID 字符串 → 篇数）。
     * 兼容服务端 PHP 空数组 `[]` 序列化形态。
     */
    @Serializable(with = FlexibleIntMapSerializer::class)
    val facets: Map<String, Int>? = null,
)

/** 排行翻页会返回空字符串形式的 total，代表未提供统计值。 */
internal object OptionalPageNumberSerializer : KSerializer<Int?> {
    private val delegate = Int.serializer().nullable
    override val descriptor = delegate.descriptor

    override fun deserialize(decoder: Decoder): Int? {
        if (decoder !is JsonDecoder) return delegate.deserialize(decoder)
        val value = decoder.decodeJsonElement() as? JsonPrimitive
        return value?.contentOrNull?.trim()?.toIntOrNull()
    }

    override fun serialize(encoder: Encoder, value: Int?) = delegate.serialize(encoder, value)
}

/** 兼容过滤后保留空位的数组，以及 PHP 将不连续下标编码成的数字键对象。 */
internal object AlbumItemsSerializer : JsonTransformingSerializer<List<AlbumBrief>>(
    ListSerializer(AlbumBrief.serializer()),
) {
    override fun transformDeserialize(element: JsonElement): JsonElement {
        val items = when (element) {
            is JsonObject -> {
                if (element.keys.any { it.toIntOrNull() == null }) return element
                element.values
            }
            is JsonArray -> if (JsonNull in element) element else return element
            else -> return element
        }
        return JsonArray(items.filterNot { it == JsonNull })
    }
}

/**
 * 接受 JSON 对象 `{"1":10}`、PHP 空数组 `[]` 以及 `null` 的整型映射反序列化器。
 * 用于 `act=search` 的 `facets` 字段。
 */
internal object FlexibleIntMapSerializer : KSerializer<Map<String, Int>?> {
    private val delegate = MapSerializer(String.serializer(), Int.serializer())
    override val descriptor = delegate.descriptor

    override fun deserialize(decoder: Decoder): Map<String, Int>? {
        val json = decoder as? JsonDecoder ?: return delegate.deserialize(decoder)
        return when (val element = json.decodeJsonElement()) {
            is JsonNull -> null
            is JsonArray -> emptyMap()
            is JsonObject -> buildMap(element.size) {
                element.forEach { (key, value) ->
                    val count = (value as? JsonPrimitive)?.intOrNull
                    if (count != null) put(key, count)
                }
            }
            else -> null
        }
    }

    override fun serialize(encoder: Encoder, value: Map<String, Int>?) {
        delegate.serialize(encoder, value ?: emptyMap())
    }
}

/**
 * 接受 `true` / `false` 与 `1` / `0` 两种写法的布尔。
 *
 * 只服务 [AlbumListData.ended] —— 那个字段在不同 action 里形状不一致。
 */
internal object FlexibleBooleanSerializer : KSerializer<Boolean> {
    override val descriptor =
        PrimitiveSerialDescriptor("FlexibleBoolean", PrimitiveKind.BOOLEAN)

    override fun deserialize(decoder: Decoder): Boolean {
        val json = decoder as? JsonDecoder ?: return decoder.decodeBoolean()
        return parseFlexibleBoolean(json.decodeJsonElement()) ?: false
    }

    override fun serialize(encoder: Encoder, value: Boolean) = encoder.encodeBoolean(value)
}

/** 兼容 `null` / `true` / `false` / `1` / `0` / `"1"` / `"0"` 的可空布尔。 */
internal object FlexibleNullableBooleanSerializer : KSerializer<Boolean?> {
    override val descriptor =
        PrimitiveSerialDescriptor("FlexibleNullableBoolean", PrimitiveKind.BOOLEAN)

    override fun deserialize(decoder: Decoder): Boolean? {
        val json = decoder as? JsonDecoder ?: return decoder.decodeBoolean()
        return parseFlexibleBoolean(json.decodeJsonElement())
    }

    @OptIn(ExperimentalSerializationApi::class)
    override fun serialize(encoder: Encoder, value: Boolean?) {
        if (value == null) encoder.encodeNull() else encoder.encodeBoolean(value)
    }
}

/** 兼容 `null` / 布尔 `false` / 数字 / 空数组的字符串字段，防止 PHP 弱类型炸裂。 */
internal object FlexibleStringSerializer : KSerializer<String> {
    override val descriptor =
        PrimitiveSerialDescriptor("FlexibleString", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): String {
        val json = decoder as? JsonDecoder ?: return decoder.decodeString()
        val element = json.decodeJsonElement()
        if (element !is JsonPrimitive || element is JsonNull) return ""
        if (!element.isString && element.booleanOrNull == false) return ""
        return element.content
    }

    override fun serialize(encoder: Encoder, value: String) = encoder.encodeString(value)
}

private fun parseFlexibleBoolean(element: JsonElement): Boolean? {
    if (element !is JsonPrimitive || element is JsonNull) return null
    element.booleanOrNull?.let { return it }
    element.intOrNull?.let { return it != 0 }
    return when (element.content.trim().lowercase()) {
        "true", "1" -> true
        "false", "0", "" -> false
        else -> null
    }
}

@Serializable
data class SuggestData(
    val list: List<String> = emptyList(),
    val kw: String = "",
)

@Serializable
data class CommentsData(
    val list: List<Comment> = emptyList(),
    val count: Int = 0,
    val page: Int = 1,
    val has_more: Int = 0,
)

@Serializable
data class Comment(
    val id: Long = 0,
    val content: String = "",
    val time: String = "",
    val author: String = "",
)
