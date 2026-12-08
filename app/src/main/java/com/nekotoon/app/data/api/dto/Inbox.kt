package com.nekotoon.app.data.api.dto

import kotlinx.serialization.Serializable

/** `act=sixin` 会话列表项；`partner_uid == 0` 表示系统通知（不可回复）。 */
@Serializable
data class SixinThreadDto(
    @Serializable(with = FlexibleLongSerializer::class)
    val repid: Long = 0L,
    val partner: String = "",
    @Serializable(with = FlexibleLongSerializer::class)
    val partner_uid: Long = -1L,
    val last: String = "",
    val time: String = "",
    @Serializable(with = FlexibleIntSerializer::class)
    val unread: Int = 0,
)

/** `act=sixin` 的 `data`。 */
@Serializable
data class SixinListData(
    val list: List<SixinThreadDto> = emptyList(),
)

/** `act=sixin_dialog` 中的单条消息。 */
@Serializable
data class SixinMessageDto(
    @Serializable(with = FlexibleLongSerializer::class)
    val id: Long = 0L,
    @Serializable(with = FlexibleBooleanSerializer::class)
    val mine: Boolean = false,
    val content: String = "",
    val time: String = "",
)

/** `act=sixin_dialog` 的 `data`。 */
@Serializable
data class SixinDialogData(
    val list: List<SixinMessageDto> = emptyList(),
)
