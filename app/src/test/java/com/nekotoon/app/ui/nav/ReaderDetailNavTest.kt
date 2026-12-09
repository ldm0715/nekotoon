package com.nekotoon.app.ui.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderDetailNavTest {

    @Test
    fun readerDetailTargetPrefersPositiveSeriesId() {
        assertEquals(200L, readerDetailTargetAid(aid = 100L, sid = 200L))
        assertEquals(100L, readerDetailTargetAid(aid = 100L, sid = null))
        assertEquals(100L, readerDetailTargetAid(aid = 100L, sid = 0L))
        assertEquals(100L, readerDetailTargetAid(aid = 100L, sid = -1L))
    }

    @Test
    fun popsExistingReaderOnlyWhenResumingSameBookAndMode() {
        assertTrue(
            shouldPopToExistingReader(
                previousRoute = Routes.READER,
                previousAid = 100L,
                previousSid = 200L,
                previousCachedOnly = false,
                targetAid = 100L,
                startPage = null,
                targetSid = 200L,
                targetCachedOnly = false,
            ),
        )
        // 指定页码跳转必须打开新页码，不直接 pop
        assertFalse(
            shouldPopToExistingReader(
                previousRoute = Routes.READER,
                previousAid = 100L,
                previousSid = null,
                previousCachedOnly = false,
                targetAid = 100L,
                startPage = 5,
                targetSid = null,
                targetCachedOnly = false,
            ),
        )
        // 切换章节或缓存模式时正常推入
        assertFalse(
            shouldPopToExistingReader(
                previousRoute = Routes.READER,
                previousAid = 100L,
                previousSid = 200L,
                previousCachedOnly = false,
                targetAid = 101L,
                startPage = null,
                targetSid = 200L,
                targetCachedOnly = false,
            ),
        )
        assertFalse(
            shouldPopToExistingReader(
                previousRoute = Routes.READER,
                previousAid = 100L,
                previousSid = null,
                previousCachedOnly = false,
                targetAid = 100L,
                startPage = null,
                targetSid = null,
                targetCachedOnly = true,
            ),
        )
    }
}
