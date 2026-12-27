package com.nekotoon.app.data.repo

import com.nekotoon.app.data.backup.BackupAlbum
import com.nekotoon.app.data.backup.BackupDay
import com.nekotoon.app.data.backup.BackupFavorite
import com.nekotoon.app.data.backup.BackupGroup
import com.nekotoon.app.data.backup.BackupPart
import com.nekotoon.app.data.backup.BackupPart.FAVORITES
import com.nekotoon.app.data.backup.BackupPart.TAGS
import com.nekotoon.app.data.backup.BackupTag
import com.nekotoon.app.data.backup.BackupTagGroup
import com.nekotoon.app.data.backup.only
import com.nekotoon.app.data.db.AlbumEntity
import com.nekotoon.app.data.db.BackupSnapshot
import com.nekotoon.app.data.db.FavoriteEntity
import com.nekotoon.app.data.db.FavoriteGroupEntity
import com.nekotoon.app.data.db.FavoriteGroupMemberEntity
import com.nekotoon.app.data.db.FavoriteTagEntity
import com.nekotoon.app.data.db.FavoriteTagGroupEntity
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RestorePlanTest {
    private val current = BackupSnapshot(
        favorites = listOf(FavoriteEntity(1, 200), FavoriteEntity(2, 300)),
        groups = listOf(FavoriteGroupEntity(7, "收藏夹", 100, pinned = false)),
        memberships = listOf(FavoriteGroupMemberEntity(7, 1)),
        tags = listOf(FavoriteTagEntity("甲", 200, 8), FavoriteTagEntity("乙", 300)),
        tagGroups = listOf(FavoriteTagGroupEntity(8, "画师", 100)),
    )
    private val local = buildBackupFile(current, 999, "")
    private val old = local.copy(
        favorites = listOf(BackupFavorite(1, 120), BackupFavorite(3, 80, listOf("收藏夹"))),
        groups = listOf(BackupGroup("收藏夹", 90, pinned = true)),
        tags = listOf(BackupTag("甲", 200), BackupTag("丙", 80, "画师")),
    )
    private val files = BackupPart.entries.associateWith { old.only(it) }

    @Test
    fun equalTotalsStillHaveAddsRemovalsAndChanges() {
        val favorites = restoreImpact(FAVORITES, local, old)
        assertEquals(RestoreChanges(1, 1, 1), favorites.items)
        assertEquals(RestoreChanges(0, 0, 1), favorites.groups)
        val tags = restoreImpact(TAGS, local, old)
        assertEquals(RestoreChanges(1, 1, 1), tags.items)
        assertTrue(tags.groups.unchanged)
    }

    @Test
    fun fullRestoresTimesPinsAndExactMembershipsWhileMergeKeepsLocal() {
        val replacement = planReplacement(current, files, 999)
        assertEquals(listOf(FavoriteEntity(1, 120), FavoriteEntity(3, 80)), replacement.newFavorites)
        assertEquals(FavoriteGroupEntity(7, "收藏夹", 90, true), replacement.newGroups.single())
        assertEquals(mapOf("收藏夹" to listOf(3L)), replacement.membershipsByGroup)
        assertEquals(mapOf("丙" to "画师"), replacement.tagGroupByTag)
        assertEquals(8L, replacement.newTagGroups.single().id)
        assertEquals(listOf("甲", "丙"), replacement.newTags.map { it.name })
        val merge = planMerge(current, old, 999)
        assertEquals(listOf(FavoriteEntity(3, 80)), merge.newFavorites)
        assertTrue(merge.newGroups.isEmpty())
        assertEquals(listOf("丙"), merge.newTags.map { it.name })
    }

    @Test
    fun groupsCreatedTogetherKeepBackupOrder() {
        val file = old.only(TAGS).copy(tagGroups = listOf(BackupTagGroup("新", 100), BackupTagGroup("画师", 100)))
        val plan = planReplacement(current, mapOf(TAGS to file), 999)
        assertEquals(listOf("新", "画师"), plan.newTagGroups.map { it.name })
        assertEquals(listOf(0L, 0L), plan.newTagGroups.map { it.id })
    }

    @Test
    fun selectedPartDoesNotWriteOtherData() {
        val tags = planReplacement(current, mapOf(TAGS to old.only(TAGS)), 999)
        assertTrue(tags.newFavorites.isEmpty() && tags.newGroups.isEmpty() && tags.newAlbums.isEmpty())
        assertTrue(tags.membershipsByGroup.isEmpty())
        val favorites = planReplacement(current, mapOf(FAVORITES to old.only(FAVORITES)), 999)
        assertTrue(favorites.newTags.isEmpty() && favorites.newTagGroups.isEmpty())
        assertTrue(favorites.tagGroupByTag.isEmpty())
    }

    @Test
    fun changedLocalSnapshotOnlyBlocksAffectedParts() {
        val later = current.copy(tags = current.tags + FavoriteTagEntity("新", 400))
        assertFalse(later.matchesPreview(current, setOf(TAGS)))
        assertTrue(later.matchesPreview(current, setOf(FAVORITES)))
        val moved = current.copy(memberships = emptyList())
        assertFalse(moved.matchesPreview(current, setOf(FAVORITES)))
        assertTrue(moved.matchesPreview(current, setOf(TAGS)))
        val refreshed = current.copy(albums = listOf(AlbumEntity(1, "新标题", "cover")))
        assertTrue(refreshed.matchesPreview(current, files.keys))
    }

    @Test
    fun confirmationIsScopedToSelectedRemovalsAndFullMode() {
        val emptyTags = old.only(TAGS).copy(tags = emptyList(), tagGroups = emptyList())
        val remote = RestoreFiles(mapOf(FAVORITES to local.only(FAVORITES), TAGS to emptyTags), emptySet(), emptyMap())
        val preview = RestorePreview(
            BackupDay(LocalDate.of(2026, 12, 24), true, false), remote, ImportCounts(), false, current,
        )
        assertFalse(preview.needsConfirmation(setOf(FAVORITES), RestoreMode.FULL))
        assertFalse(preview.needsConfirmation(files.keys, RestoreMode.MERGE))
        assertTrue(preview.needsConfirmation(setOf(TAGS), RestoreMode.FULL))
        assertEquals(2, preview.impacts.getValue(TAGS).items.removed)
        assertTrue(planReplacement(current, mapOf(TAGS to emptyTags), 999).isEmpty)
    }

    @Test
    fun groupRemovalAloneRequiresConfirmationAndMovingTagsCountsAsChange() {
        val remote = local.copy(tagGroups = listOf(BackupTagGroup("新分组", 100)))
        val changes = restoreImpact(TAGS, local, remote)
        assertTrue(changes.hasRemovals)
        assertEquals(RestoreChanges(1, 1, 0), changes.groups)
        assertEquals(0, changes.items.removed)
        val moved = local.copy(tags = local.tags.map { it.copy(group = null) })
        assertEquals(1, restoreImpact(TAGS, local, moved).items.changed)
    }

    @Test
    fun favoriteMembershipOrderAndAlbumMetadataAreNotChanges() {
        val a = local.copy(favorites = listOf(BackupFavorite(1, 50, listOf("A", "B"))))
        val b = a.copy(favorites = listOf(BackupFavorite(1, 50, listOf("B", "A"), BackupAlbum("新标题", ""))))
        assertTrue(restoreImpact(FAVORITES, a, b).unchanged)
        assertEquals(1, restoreImpact(FAVORITES, a, b.copy(favorites = listOf(BackupFavorite(1, 50)))).items.changed)
    }

    @Test
    fun duplicateRecordsOrInvalidLinksCannotReplaceLocalData() {
        val duplicate = old.only(TAGS).copy(tags = old.tags + old.tags.first())
        val invalid = old.only(TAGS).copy(tags = listOf(BackupTag("甲", group = "缺失")))
        for (file in listOf(duplicate, invalid)) {
            val result = runCatching { planReplacement(current, mapOf(TAGS to file), 999) }
            assertTrue(result.exceptionOrNull() is IllegalArgumentException)
        }
    }
}
