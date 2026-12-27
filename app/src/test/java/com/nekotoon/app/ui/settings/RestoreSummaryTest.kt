package com.nekotoon.app.ui.settings

import com.nekotoon.app.data.backup.BackupPart
import com.nekotoon.app.data.repo.ImportCounts
import com.nekotoon.app.data.repo.RestoreChanges
import com.nekotoon.app.data.repo.RestoreImpact
import org.junit.Assert.assertEquals
import org.junit.Test

class RestoreSummaryTest {
    private val totals = BackupCounts(favorites = 1235, groups = 23, tags = 46, tagGroups = 2)

    @Test
    fun fullRestoreShowsChangesAndOnlyListsRemovalsInWarning() {
        val impact = RestoreImpact(RestoreChanges(2, 4, 3), RestoreChanges(0, 1, 0))
        val summary = restoreSummary(BackupPart.FAVORITES, totals, ImportCounts(), impact)
        assertEquals(
            listOf(RestoreChangeRow("作品", impact.items), RestoreChangeRow("分组", impact.groups)),
            summary.rows,
        )
        assertEquals("4 本收藏、1 个收藏分组", removalMessage(BackupPart.FAVORITES, impact))
        assertEquals("4 个标签、1 个标签分组", removalMessage(BackupPart.TAGS, impact))
    }

    @Test
    fun largeRemovalCountsStayInSeparateRows() {
        val impact = RestoreImpact(RestoreChanges(0, 1219, 5), RestoreChanges(0, 22, 1))
        val summary = restoreSummary(BackupPart.FAVORITES, BackupCounts(16, 2, 0, 0), ImportCounts(), impact)
        assertEquals("16 本 · 2 个分组", summary.total)
        assertEquals(null, summary.change)
        assertEquals(listOf(1219, 22), summary.rows.map { it.changes.removed })
        assertEquals(listOf(5, 1), summary.rows.map { it.changes.changed })
    }

    @Test
    fun onlyChangedRowsAreShown() {
        val none = RestoreChanges(0, 0, 0)
        val changed = RestoreChanges(0, 0, 3)
        fun summary(items: RestoreChanges, groups: RestoreChanges) =
            restoreSummary(BackupPart.TAGS, totals, ImportCounts(), RestoreImpact(items, groups))
        assertEquals(listOf(RestoreChangeRow("标签", changed)), summary(changed, none).rows)
        assertEquals(listOf(RestoreChangeRow("分组", changed)), summary(none, changed).rows)
        assertEquals(RestoreSummary("46 个 · 2 个分组", "无变化"), summary(none, none))
    }

    @Test
    fun fullyNewBackupShowsCountsOnce() {
        val added = ImportCounts(newFavorites = 1235, newGroups = 23, newTags = 46, newTagGroups = 2)
        assertEquals(
            RestoreSummary("1235 本 · 23 个分组", "全部新增"),
            restoreSummary(BackupPart.FAVORITES, totals, added),
        )
        assertEquals(
            RestoreSummary("46 个 · 2 个分组", "全部新增"),
            restoreSummary(BackupPart.TAGS, totals, added),
        )
    }

    @Test
    fun mixedBackupShowsOnlyPositiveChangesForEachPart() {
        val added = ImportCounts(newFavorites = 15, newGroups = 1, newTagGroups = 2)
        assertEquals("预计新增 15 本、1 个分组", restoreSummary(BackupPart.FAVORITES, totals, added).change)
        assertEquals("预计新增 2 个分组", restoreSummary(BackupPart.TAGS, totals, added).change)
        assertEquals("预计新增 3 个", restoreSummary(BackupPart.TAGS, totals, ImportCounts(newTags = 3)).change)
    }

    @Test
    fun emptyOrAlreadyImportedBackupsAreNotMarkedAllNew() {
        val empty = BackupCounts(0, 0, 0, 0)
        for (part in BackupPart.entries) {
            assertEquals("无新增", restoreSummary(part, empty, ImportCounts()).change)
            assertEquals("无新增", restoreSummary(part, totals, ImportCounts()).change)
        }
    }
}
