package com.nekotoon.app.ui.settings

import com.nekotoon.app.data.repo.BackupDiff
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 行内差值的两个方向。
 *
 * 同一组数字在「覆盖」与「恢复」里后果不同：覆盖会删掉云端独有的那部分（红），
 * 恢复不会删本机独有的那部分（中性「保留」）。这一层错了，确认框就会说一句不会发生的事。
 */
class BackupDiffRowsTest {

    private val diff = BackupDiff(
        cloudOnlyFavorites = 5,
        cloudOnlyGroups = 2,
        cloudOnlyTags = 3,
        cloudOnlyTagGroups = 1,
        localOnlyFavorites = 4,
        localOnlyGroups = 1,
        localOnlyTags = 2,
        localOnlyTagGroups = 0,
    )

    @Test
    fun `覆盖方向 本机独有是新增 云端独有是减少`() {
        val deltas = overwriteDeltas(diff)
        assertEquals(4, deltas.added.favorites)
        assertEquals(1, deltas.added.groups)
        assertEquals(2, deltas.added.tags)
        assertEquals(0, deltas.added.tagGroups)
        assertEquals(5, deltas.removed.favorites)
        assertEquals(2, deltas.removed.groups)
        assertEquals(3, deltas.removed.tags)
        assertEquals(1, deltas.removed.tagGroups)
        assertTrue("覆盖里减少的那一侧全部是真丢", deltas.removedIsLoss)
    }

    @Test
    fun `恢复方向 云端独有是新增 本机独有是保留`() {
        val deltas = restoreDeltas(diff)
        assertEquals(5, deltas.added.favorites)
        assertEquals(2, deltas.added.groups)
        assertEquals(3, deltas.added.tags)
        assertEquals(1, deltas.added.tagGroups)
        assertEquals(4, deltas.removed.favorites)
        assertEquals(1, deltas.removed.groups)
        assertEquals(2, deltas.removed.tags)
        assertEquals(0, deltas.removed.tagGroups)
        assertFalse("恢复不会删本机内容", deltas.removedIsLoss)
    }
}
