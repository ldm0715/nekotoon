package com.nekotoon.app.data.api.dto

import kotlinx.serialization.Serializable

@Serializable
data class TagSuggestData(val list: List<TagSuggestion> = emptyList())

@Serializable
data class TagSuggestion(val name: String = "")

/** 额度缺失时不显示该项，明确返回 0 才表示已用完。 */
@Serializable
data class TagStatusData(
    @Serializable(with = FlexibleBooleanSerializer::class)
    val can_submit: Boolean = false,
    val block_reason: String = "",
    @Serializable(with = FlexibleNullableBooleanSerializer::class)
    val is_priv: Boolean? = null,
    @Serializable(with = FlexibleIntSerializer::class)
    val max_per_submit: Int = 0,
    val tag_left: Int? = null,
    val tag_limit: Int? = null,
    val new_tag_left: Int? = null,
    val new_tag_limit: Int? = null,
    val report_left: Int? = null,
    val report_limit: Int? = null,
    val title_left: Int? = null,
    val title_limit: Int? = null,
    val title_pending: Int? = null,
    val title_pending_limit: Int? = null,
)

@Serializable
data class CorrectionResult(
    val msg: String = "",
    @Serializable(with = FlexibleBooleanSerializer::class)
    val immediate: Boolean = false,
    val tags: List<String>? = null,
)
