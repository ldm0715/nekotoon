package com.nekotoon.app.data.repo

import com.nekotoon.app.data.backup.BackupFile
import com.nekotoon.app.data.backup.BackupPart
import com.nekotoon.app.data.backup.combineBackup
import com.nekotoon.app.data.db.BackupSnapshot

enum class RestoreMode { FULL, MERGE }

data class RestoreChanges(val added: Int, val removed: Int, val changed: Int) {
    val unchanged: Boolean get() = added == 0 && removed == 0 && changed == 0
}

data class RestoreImpact(val items: RestoreChanges, val groups: RestoreChanges) {
    val hasRemovals: Boolean get() = items.removed > 0 || groups.removed > 0
    val unchanged: Boolean get() = items.unchanged && groups.unchanged
}

private fun <T, K> changes(
    local: List<T>,
    remote: List<T>,
    key: (T) -> K,
    same: (T, T) -> Boolean = { a, b -> a == b },
): RestoreChanges {
    val remaining = local.associateByTo(mutableMapOf(), key)
    var added = 0
    var changed = 0
    for (item in remote) {
        val existing = remaining.remove(key(item))
        if (existing == null) added++ else if (!same(existing, item)) changed++
    }
    return RestoreChanges(added, local.size - (remote.size - added), changed)
}

/** 收藏只比较收藏时间和分组归属，共用的作品信息不参与回退。 */
fun restoreImpact(part: BackupPart, local: BackupFile, remote: BackupFile): RestoreImpact = when (part) {
    BackupPart.FAVORITES -> RestoreImpact(
        items = changes(local.favorites, remote.favorites, { it.aid }) { a, b ->
            a.addedAt == b.addedAt && a.groups.toSet() == b.groups.toSet()
        },
        groups = changes(local.groups, remote.groups, { it.name }),
    )
    BackupPart.TAGS -> RestoreImpact(
        items = changes(local.tags, remote.tags, { it.name }),
        groups = changes(local.tagGroups, remote.tagGroups, { it.name }),
    )
}

/** 确认期间只有所选数据发生变化时才中止。 */
internal fun BackupSnapshot.matchesPreview(expected: BackupSnapshot, parts: Set<BackupPart>): Boolean {
    if (BackupPart.FAVORITES in parts) {
        if (favorites.toSet() != expected.favorites.toSet() ||
            groups.toSet() != expected.groups.toSet() ||
            memberships.toSet() != expected.memberships.toSet()
        ) return false
    }
    if (BackupPart.TAGS in parts) {
        if (tags.toSet() != expected.tags.toSet() || tagGroups.toSet() != expected.tagGroups.toSet()) return false
    }
    return true
}

/** 同时创建的分组依靠 ID 排序，只在不改变备份顺序时复用本机 ID。 */
private fun <T> restoreGroupIds(
    groups: List<T>,
    createdAt: (T) -> Long,
    localId: (T) -> Long?,
    assign: (T, Long) -> T,
): List<T> {
    var time: Long? = null
    var lastId = 0L
    return groups.map { group ->
        if (time != createdAt(group)) {
            time = createdAt(group)
            lastId = 0L
        }
        val id = localId(group)?.takeIf { it > lastId }
        lastId = id ?: Long.MAX_VALUE
        assign(group, id ?: 0L)
    }
}

/** 按空库生成全量写入计划，校验后再替换本机所选内容。 */
internal fun planReplacement(
    current: BackupSnapshot,
    files: Map<BackupPart, BackupFile>,
    at: Long,
): MergePlan {
    val remote = combineBackup(files)
    val plan = planMerge(BackupSnapshot(), remote, at)
    val groups = current.groups.associateBy { it.name }
    val tagGroups = current.tagGroups.associateBy { it.name }
    require(
        plan.newFavorites.size == remote.favorites.size &&
            plan.newTags.size == remote.tags.size &&
            plan.newGroups.size == remote.groups.size &&
            plan.newTagGroups.size == remote.tagGroups.size &&
            plan.tagGroupByTag.size == remote.tags.count { it.group != null } &&
            plan.membershipsByGroup.values.sumOf { it.size } == remote.favorites.sumOf { it.groups.distinct().size }
    ) { "备份包含重复条目或无效分组，无法完整恢复，请检查备份或选择合并恢复" }
    return plan.copy(
        newGroups = restoreGroupIds(plan.newGroups, { it.createdAt }, { groups[it.name]?.id }) { group, id ->
            group.copy(id = id)
        },
        newTagGroups = restoreGroupIds(plan.newTagGroups, { it.createdAt }, { tagGroups[it.name]?.id }) { group, id ->
            group.copy(id = id)
        },
    )
}
