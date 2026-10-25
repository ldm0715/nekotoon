package com.nekotoon.app.data.api.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** `act=handshake` 的 `data`。 */
@Serializable
data class HandshakeData(
    val token: String,
    @SerialName("session_key") val sessionKey: String,
    /** 有效期（秒）。服务端没给时按 7200 处理。 */
    val expires: Long? = null,
)
