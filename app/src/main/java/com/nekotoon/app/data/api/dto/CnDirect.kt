package com.nekotoon.app.data.api.dto

import kotlinx.serialization.Serializable

/** `act=cn_direct_status` 返回的中国直连加速状态与流量额度。 */
@Serializable
data class CnDirectStatusData(
    @Serializable(with = FlexibleBooleanSerializer::class)
    val on: Boolean = false,
    @Serializable(with = FlexibleNullableBooleanSerializer::class)
    val logged_in: Boolean? = null,
    @Serializable(with = FlexibleBooleanSerializer::class)
    val region_ok: Boolean = false,
    @Serializable(with = FlexibleNullableBooleanSerializer::class)
    val has_pkg: Boolean? = null,
    @Serializable(with = FlexibleBooleanSerializer::class)
    val claimed: Boolean = false,
    @Serializable(with = FlexibleBooleanSerializer::class)
    val expired: Boolean = false,
    @Serializable(with = FlexibleLongSerializer::class)
    val expire_at: Long = 0L,
    @Serializable(with = FlexibleStringSerializer::class)
    val expire_date: String = "",
    @Serializable(with = FlexibleIntSerializer::class)
    val tier: Int = 0,
    @Serializable(with = FlexibleStringSerializer::class)
    val tier_key: String = "none",
    @Serializable(with = FlexibleLongSerializer::class)
    val quota_bytes: Long = 0L,
    @Serializable(with = FlexibleLongSerializer::class)
    val used_bytes: Long = 0L,
    @Serializable(with = FlexibleLongSerializer::class)
    val remain_bytes: Long = 0L,
    @Serializable(with = FlexibleBooleanSerializer::class)
    val exhausted: Boolean = false,
    @Serializable(with = FlexibleStringSerializer::class)
    val host: String = "",
    @Serializable(with = FlexibleStringSerializer::class)
    val probe_host: String = "",
    @Serializable(with = FlexibleStringSerializer::class)
    val vt: String = "",
    @Serializable(with = FlexibleLongSerializer::class)
    val vt_exp: Long = 0L,
)

/** `{probeHost}/geo` 响应体：`cn == 1` 表示当前出口处于中国大陆直连环境。 */
@Serializable
data class CnDirectGeoData(
    @Serializable(with = FlexibleIntSerializer::class)
    val cn: Int = 0,
)
