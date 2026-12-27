package com.nekotoon.app.ui.settings

import com.nekotoon.app.data.backup.BackupPart
import com.nekotoon.app.data.backup.BackupPart.FAVORITES
import com.nekotoon.app.data.backup.BackupPart.TAGS
import com.nekotoon.app.data.repo.BackupDiff
import org.junit.Assert.assertEquals
import org.junit.Test

class BackupDiffRowsTest {
    private val cloud = BackupCounts(1216, 23, 42, 2)
    private val local = BackupCounts(13, 2, 42, 2)
    private val diff = BackupDiff(cloudOnlyFavorites = 1203, cloudOnlyGroups = 22, localOnlyGroups = 1)

    @Test
    fun compareLocalWithCloudWithoutNettingAdditionsAndRemovals() {
        val rows = overwriteRows(BackupPart.entries.toSet(), cloud, local, diff)
        assertEquals(
            listOf(
                OverwriteRow("收藏", 1216, 13, 0, 1203),
                OverwriteRow("收藏分组", 23, 2, 1, 22),
                OverwriteRow("标签", 42, 42, 0, 0),
                OverwriteRow("标签分组", 2, 2, 0, 0),
            ),
            rows,
        )
        assertEquals(listOf("1216", "13", "—", "1203"), rows.first().values)
        assertEquals(listOf("42", "42", "—", "—"), rows[2].values)
    }

    @Test
    fun onlyIncludeOverwrittenPartsEvenWhenOtherFilesAreBeingCreated() {
        val tagDiff = BackupDiff(localOnlyTags = 2, cloudOnlyTags = 2, localOnlyTagGroups = 1, cloudOnlyTagGroups = 1)
        val rows = overwriteRows(setOf(TAGS), cloud, local, tagDiff)
        assertEquals(listOf(OverwriteRow("标签", 42, 42, 2, 2), OverwriteRow("标签分组", 2, 2, 1, 1)), rows)
        assertEquals(listOf("收藏", "收藏分组"), overwriteRows(setOf(FAVORITES), cloud, local, diff).map { it.label })
    }

    @Test
    fun realZeroCountsRemainVisible() {
        val empty = BackupCounts(0, 0, 0, 0)
        val rows = overwriteRows(setOf(FAVORITES), cloud, empty, BackupDiff(cloudOnlyFavorites = 1216, cloudOnlyGroups = 23))
        assertEquals(listOf("1216", "0", "—", "1216"), rows.first().values)
    }

    @Test
    fun showSharedTimeOnceAndKeepDifferentTimesLabeled() {
        val date = "2026-12-27"
        val times = mapOf(FAVORITES to "18:19", TAGS to "18:19")
        assertEquals("云端备份 · $date 18:19", backupTimeLabel(date, times))
        assertEquals("云端备份 · $date 18:19", backupTimeLabel(date, mapOf(TAGS to "18:19")))
        assertEquals("云端备份 · $date\n收藏 18:19 · 标签 20:30", backupTimeLabel(date, times + (TAGS to "20:30")))
    }
}
