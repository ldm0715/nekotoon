package com.nekotoon.app.data.api.dto

import kotlinx.serialization.Serializable

@Serializable
data class BlockedUploader(
    @Serializable(with = FlexibleLongSerializer::class)
    val uid: Long = 0L,
    @Serializable(with = FlexibleStringSerializer::class)
    val name: String = "",
) {
    val displayName: String get() = name.ifBlank { "UID $uid" }
}

/** 查询返回账号名单，写入响应可能缺少部分条目。 */
@Serializable
data class ContentBlocks(
    val uploaders: List<BlockedUploader> = emptyList(),
    val tags: List<String> = emptyList(),
) {
    companion object {
        const val MAX_UPLOADERS = 10
        const val MAX_TAGS = 20
    }
}
