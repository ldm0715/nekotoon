package com.wnacgreader.app.data.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * 占比条的取值。
 *
 * 看着只有一个除法，但它是**唯一会把这一页画崩的地方**：
 * 全新安装时每一块都是 0，`0 / 0` 得到 `NaN`，喂给 `LinearProgressIndicator` 直接崩。
 * 所以边界必须钉死，别当成多余的防御。
 */
class StorageUsageTest {

    @Test
    fun `总量为 0 时返回 0 而不是 NaN`() {
        val share = shareOf(bytes = 0, total = 0)

        assertFalse("不能是 NaN —— 空目录是常态，进度条会崩", share.isNaN())
        assertEquals(0f, share, 0f)
    }

    @Test
    fun `总量为负时也返回 0`() {
        assertEquals(0f, shareOf(bytes = 100, total = -1), 0f)
    }

    @Test
    fun `按比例返回`() {
        assertEquals(0.25f, shareOf(bytes = 25, total = 100), 0.0001f)
        assertEquals(1f, shareOf(bytes = 100, total = 100), 0.0001f)
    }

    @Test
    fun `单项大于总量时被夹到 1`() {
        // 安装包那个数字来自 PackageManager，split 安装时可能大于我们自己累加出来的总量
        assertEquals(1f, shareOf(bytes = 200, total = 100), 0.0001f)
    }

    @Test
    fun `负数被夹到 0`() {
        assertEquals(0f, shareOf(bytes = -5, total = 100), 0.0001f)
    }

    @Test
    fun `usage 能按类别取字节数，取不到时是 0`() {        val usage = StorageUsage(
            listOf(
                StorageItem(StorageKind.IMAGE_CACHE, 300),
                StorageItem(StorageKind.DOWNLOADS, 700),
            ),
        )

        assertEquals(1000L, usage.total)
        assertEquals(300L, usage.bytesOf(StorageKind.IMAGE_CACHE))
        assertEquals(0L, usage.bytesOf(StorageKind.DATABASE))
    }

    @Test
    fun `百分比按段给精度`() {
        assertEquals("0%", percentText(0f))
        assertEquals("92%", percentText(0.92f))
        assertEquals("100%", percentText(1f))
        // 10% 是整数档的下界
        assertEquals("10%", percentText(0.10f))
    }

    @Test
    fun `小于 1% 的显示成 小于1% 而不是 0%`() {
        // ★ 这一条是这一页最容易出现的错。已下载作品常年占九成以上，
        // 剩下几块只剩零点几个百分点 —— 全用整数的话它们会一律显示 0%，
        // 那是**错的**：它们不是零，只是很小。用户会以为统计坏了。
        assertEquals("<1%", percentText(0.005f))
        assertEquals("<1%", percentText(0.0001f))
    }

    @Test
    fun `1% 到 10% 之间给一位小数`() {
        assertEquals("3.4%", percentText(0.034f))
        assertEquals("9.9%", percentText(0.099f))
    }
}
