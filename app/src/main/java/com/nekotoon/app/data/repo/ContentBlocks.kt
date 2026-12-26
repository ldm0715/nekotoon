package com.nekotoon.app.data.repo

import com.nekotoon.app.data.api.WnacgService
import com.nekotoon.app.data.api.apiUrl
import com.nekotoon.app.data.api.dto.BlockedUploader
import com.nekotoon.app.data.api.dto.ContentBlocks
import com.nekotoon.app.data.api.unwrap

/** 官方接口添加投稿者用昵称，解除屏蔽用 UID。 */
internal sealed interface BlockEdit {
    data class AddUploader(val name: String) : BlockEdit
    data class RemoveUploader(val uid: Long) : BlockEdit
    data class AddTag(val tag: String) : BlockEdit
    data class RemoveTag(val tag: String) : BlockEdit
}

internal fun ContentBlocks.validationError(edit: BlockEdit): String? = when (edit) {
    is BlockEdit.AddUploader -> when {
        edit.name.isBlank() -> "请输入投稿者昵称"
        uploaders.any { it.name == edit.name.trim() } -> "已屏蔽该投稿者"
        uploaders.size >= ContentBlocks.MAX_UPLOADERS -> "最多屏蔽 ${ContentBlocks.MAX_UPLOADERS} 位投稿者"
        else -> null
    }
    is BlockEdit.AddTag -> when {
        edit.tag.isBlank() -> "请输入标签"
        edit.tag.trim() in tags -> "已屏蔽该标签"
        tags.size >= ContentBlocks.MAX_TAGS -> "最多屏蔽 ${ContentBlocks.MAX_TAGS} 个标签"
        else -> null
    }
    is BlockEdit.RemoveUploader -> if (edit.uid <= 0 || uploaders.none { it.uid == edit.uid }) "投稿者不存在" else null
    is BlockEdit.RemoveTag -> if (edit.tag !in tags) "标签不存在" else null
}

internal suspend fun WnacgService.contentBlocks(base: String, edit: BlockEdit?): ContentBlocks {
    if (edit == null) return blockGet(apiUrl(base, "block_get")).unwrap()
    val (action, field) = when (edit) {
        is BlockEdit.AddUploader -> "block_add_user" to ("name" to edit.name.trim())
        is BlockEdit.RemoveUploader -> "block_del_user" to ("uid" to edit.uid.toString())
        is BlockEdit.AddTag -> "block_add_tag" to ("tag" to edit.tag.trim())
        is BlockEdit.RemoveTag -> "block_del_tag" to ("tag" to edit.tag)
    }
    val response = blockUpdate(apiUrl(base, action), mapOf(field))
    if (response.code == 0 && response.data == null) return ContentBlocks()
    return response.unwrap()
}

/** 写入已确认时只应用本次变更，避免旧快照回滚刚刚添加或解除的条目。 */
internal fun ContentBlocks.applyConfirmed(edit: BlockEdit, response: ContentBlocks): ContentBlocks = when (edit) {
    is BlockEdit.AddUploader -> {
        val name = edit.name.trim()
        val uploader = response.uploaderNamed(name) ?: BlockedUploader(name = name)
        val retained = uploaders.filterNot { uploader.uid > 0 && it.uid == uploader.uid }
        copy(uploaders = listOf(uploader) + retained)
    }
    is BlockEdit.RemoveUploader -> copy(uploaders = uploaders.filterNot { it.uid == edit.uid })
    is BlockEdit.AddTag -> copy(tags = listOf(edit.tag.trim()) + tags)
    is BlockEdit.RemoveTag -> copy(tags = tags.filterNot { it == edit.tag })
}

internal fun ContentBlocks.uploaderNamed(name: String): BlockedUploader? =
    uploaders.singleOrNull { it.uid > 0 && it.name.trim() == name }
