package com.nekotoon.app.data.api.dto

import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonTransformingSerializer
import kotlinx.serialization.json.contentOrNull

internal object McolorKeysSerializer : JsonTransformingSerializer<List<String>>(ListSerializer(String.serializer())) {
    override fun transformDeserialize(element: JsonElement): JsonElement = JsonArray(
        (element as? JsonArray).orEmpty().mapNotNull {
            (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotBlank)
        }.distinct().map(::JsonPrimitive),
    )
}

internal object McolorOptionsSerializer :
    JsonTransformingSerializer<List<McolorStyleOption>>(ListSerializer(McolorStyleOption.serializer())) {
    override fun transformDeserialize(element: JsonElement): JsonElement = JsonArray(
        (element as? JsonArray).orEmpty().mapNotNull { value ->
            when (value) {
                is JsonObject -> value
                is JsonPrimitive -> value.contentOrNull?.let { JsonObject(mapOf("key" to JsonPrimitive(it))) }
                else -> null
            }
        },
    )
}

/** 单风格字段与顶层同形。兼容 PHP 将空映射编码为数组的情况。 */
internal object McolorStatesSerializer : KSerializer<Map<String, McolorStatusData>> {
    private val delegate by lazy { MapSerializer(String.serializer(), McolorStatusData.serializer()) }
    override val descriptor = JsonObject.serializer().descriptor

    override fun deserialize(decoder: Decoder): Map<String, McolorStatusData> {
        val input = decoder as JsonDecoder
        val entries = input.decodeJsonElement() as? JsonObject ?: return emptyMap()
        return buildMap {
            for ((key, item) in entries) {
                if (key.isBlank() || item !is JsonObject) continue
                val data = input.json.decodeFromJsonElement(McolorStatusData.serializer(), item)
                put(key.trim(), data.copy(style = key.trim()))
            }
        }
    }

    override fun serialize(encoder: Encoder, value: Map<String, McolorStatusData>) =
        delegate.serialize(encoder, value)
}
