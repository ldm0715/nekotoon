package com.nekotoon.app.data.api.dto

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.JsonTransformingSerializer

/** 费用缺失或无法解析时禁止确认，不能把异常值显示为免费。 */
internal object RepairCostSerializer : JsonTransformingSerializer<Int>(Int.serializer()) {
    override fun transformDeserialize(element: JsonElement): JsonElement =
        JsonPrimitive((element as? JsonPrimitive)?.intOrNull ?: -1)
}

@Serializable
data class RepairCheck(
    @Serializable(with = FlexibleBooleanSerializer::class) val can_repair: Boolean = false,
    @Serializable(with = FlexibleLongSerializer::class) val repair_id: Long = 0,
    @Serializable(with = RepairCostSerializer::class) val cost_pages: Int = -1,
    @Serializable(with = FlexibleIntSerializer::class) val batch_size: Int = 3,
    @Serializable(with = FlexibleIntSerializer::class) val keep_days: Int = 7,
    val msg: String = "",
)

@Serializable
data class RepairCreated(
    @Serializable(with = FlexibleLongSerializer::class) val id: Long = 0,
)

@Serializable
data class RepairVersion(
    @Serializable(with = FlexibleIntSerializer::class) val ver: Int = 0,
    val url: String = "",
    val mode_label: String = "",
    @Serializable(with = FlexibleBooleanSerializer::class) val applied: Boolean = false,
)

internal object RepairVersionListSerializer :
    JsonTransformingSerializer<List<RepairVersion>>(ListSerializer(RepairVersion.serializer())) {
    override fun transformDeserialize(element: JsonElement): JsonElement =
        JsonArray((element as? JsonArray).orEmpty().filterIsInstance<JsonObject>())
}

/** 历史记录和详情共用任务标识、页号与状态字段。 */
@Serializable
data class RepairTask(
    @Serializable(with = FlexibleLongSerializer::class) val id: Long = 0,
    @Serializable(with = FlexibleLongSerializer::class) val aid: Long = 0,
    @Serializable(with = FlexibleIntSerializer::class) val page_num: Int = 0,
    val style: String = "",
    val style_label: String = "",
    val title: String = "",
    @Serializable(with = FlexibleIntSerializer::class) val status: Int = -1,
    @Serializable(with = FlexibleBooleanSerializer::class) val expired: Boolean = false,
    @Serializable(with = FlexibleBooleanSerializer::class) val can_regen: Boolean = false,
    @Serializable(with = RepairCostSerializer::class) val cost_pages: Int = -1,
    @Serializable(with = FlexibleIntSerializer::class) val quota: Int = -1,
    @Serializable(with = FlexibleIntSerializer::class) val keep_days: Int = 7,
    @Serializable(with = FlexibleIntSerializer::class) val remain_days: Int = -1,
    @Serializable(with = FlexibleIntSerializer::class) val batch_done: Int = 0,
    @Serializable(with = FlexibleIntSerializer::class) val batch_total: Int = 3,
    @Serializable(with = FlexibleIntSerializer::class) val applied_ver: Int = 0,
    @Serializable(with = FlexibleIntSerializer::class) val ver_count: Int = 0,
    val current_url: String = "",
    val orig_url: String = "",
    val msg: String = "",
    @Serializable(with = RepairVersionListSerializer::class)
    val versions: List<RepairVersion> = emptyList(),
) {
    val isExpired get() = expired || status == 5
    val generating get() = !isExpired && status in 0..1
    val appliedVersion get() = applied_ver.takeIf { it > 0 } ?: versions.find { it.applied }?.ver
    val canRegenerate get() = can_regen && !isExpired && !generating && cost_pages >= 0 &&
        (quota < 0 || quota >= cost_pages)

    fun canApply(version: Int): Boolean = !isExpired && status in 2..3 && version > 0 &&
        version != appliedVersion && versions.any { it.ver == version && !it.applied && it.url.isNotBlank() }
}

@Serializable
data class RepairList(val list: List<RepairTask> = emptyList())
