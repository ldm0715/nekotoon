package com.nekotoon.app.data.repo

import com.nekotoon.app.data.db.FavoriteTagEntity
import com.nekotoon.app.data.db.FavoriteTagGroupEntity

/** 未分组抽屉的 key。真实的组 id 从 1 开始（AUTOINCREMENT），不会撞上。 */
const val TAG_UNGROUPED_DRAWER: Long = -1

/**
 * 书架「标签」列里的一个分组抽屉。
 *
 * [groupId] 为 `null` 的是**未分组**抽屉 —— 它**恒存在**，否则没归组的标签会没有家。
 */
data class TagDrawer(
    val key: Long,
    val name: String,
    val groupId: Long?,
    val tags: List<FavoriteTagEntity>,
)

/**
 * 标签行 + 分组 → 抽屉列表。**纯函数**，所以排序与「幽灵分组」的兜底能进 JVM 单测。
 *
 * - 每个用户分组一个抽屉（**空分组也留着**，否则刚建的分组会像没建上）。
 * - 未分组抽屉**永远排最后、永远存在**，哪怕一个标签都没有。
 * - 指向已不存在的分组的标签（理论上被 `deleteTagGroup` 清掉了）按未分组处理。
 */
fun buildTagDrawers(
    tags: List<FavoriteTagEntity>,
    groups: List<FavoriteTagGroupEntity>,
): List<TagDrawer> {
    val groupIds = groups.mapTo(HashSet()) { it.id }
    val byGroup = tags.groupBy { tag -> tag.groupId?.takeIf { it in groupIds } }

    val drawers = groups.map { group ->
        TagDrawer(
            key = group.id,
            name = group.name,
            groupId = group.id,
            tags = byGroup[group.id].orEmpty(),
        )
    }
    val ungrouped = tags.filter { it.groupId == null || it.groupId !in groupIds }
    return drawers + TagDrawer(
        key = TAG_UNGROUPED_DRAWER,
        name = UNGROUPED_GROUP_NAME,
        groupId = null,
        tags = ungrouped,
    )
}
