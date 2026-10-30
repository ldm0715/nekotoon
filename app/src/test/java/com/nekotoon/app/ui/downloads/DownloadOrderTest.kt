package com.nekotoon.app.ui.downloads

import com.nekotoon.app.data.db.DownloadEntity
import com.nekotoon.app.data.db.DownloadStatus
import com.nekotoon.app.data.db.QueueRow
import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadOrderTest {

    private fun row(aid: Long, seriesId: Long? = null, idx: Int = 0) = QueueRow(
        download = DownloadEntity(
            aid = aid,
            title = "t$aid",
            cover = "",
            pageCount = 10,
            doneCount = 0,
            status = DownloadStatus.PAUSED,
            seriesId = seriesId,
            chapterIdx = idx,
        ),
    )

    @Test
    fun `合集内按话序`() {
        val queue = listOf(row(10, 1, 3), row(11, 1, 1), row(12, 1, 2))
        assertEquals(listOf(11L, 12L, 10L), downloadOrder(queue))
    }

    @Test
    fun `合集卡的位置取第一话出现的位置`() {
        val queue = listOf(row(1), row(10, 9, 2), row(2), row(11, 9, 1))
        assertEquals(listOf(1L, 11L, 10L, 2L), downloadOrder(queue))
    }

    @Test
    fun `单本保持队列顺序`() {
        val queue = listOf(row(4), row(2), row(8))
        assertEquals(listOf(4L, 2L, 8L), downloadOrder(queue))
    }
}
