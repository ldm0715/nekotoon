package com.nekotoon.app.data.repo

import com.nekotoon.app.data.prefs.WorkMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 导出到相册的三个纯函数。
 *
 * 这三条都有「猜错不会崩、只会让用户看到一张打不开的图 / 一个认不出的文件名」的性质 ——
 * 正是最该被单测钉住的那一类。
 */
class GalleryRepoTest {

    // ---------- 门禁 ----------

    /**
     * 工作场合模式下**任何非 OFF 档**都不许导出。
     *
     * 屏幕上糊着马赛克、甚至根本没发图片请求，`ReaderPage` 里存的仍然是原图 URL ——
     * 不显式拦就会在马赛克上开一个后门，而 `WorkSafeGuardTest` 扫的那四条约定
     * 一条都碰不到这条路径。
     */
    @Test
    fun `只有正常模式允许导出`() {
        assertTrue(canExportToGallery(WorkMode.OFF))
        assertFalse(canExportToGallery(WorkMode.MOSAIC))
        assertFalse(canExportToGallery(WorkMode.NO_IMAGES))
    }

    // ---------- 文件名 ----------

    @Test
    fun `文件名是标题加补零的页号`() {
        assertEquals("葬送的芙莉莲_007.jpg", galleryFileName("葬送的芙莉莲", 385414L, 7, "jpg"))
    }

    /**
     * 页号补零是为了**同一本在相册里按顺序排**。
     *
     * 不补零的话 10 会排在 2 前面（字符串序），一整本看起来是乱的。
     */
    @Test
    fun `页号补零到三位`() {
        assertEquals("A_001.jpg", galleryFileName("A", 1L, 1, "jpg"))
        assertEquals("A_042.jpg", galleryFileName("A", 1L, 42, "jpg"))
    }

    /** 标题里出现路径分隔符会把文件写到别的目录去；其余非法字符会让部分相册直接拒收。 */
    @Test
    fun `标题里的非法字符被换掉`() {
        val name = galleryFileName("""a/b\c:d*e?f"g<h>i|j""", 1L, 3, "jpg")
        assertEquals("a_b_c_d_e_f_g_h_i_j_003.jpg", name)
    }

    @Test
    fun `标题里的换行与连续空白被折叠`() {
        assertEquals("黑白的 本子_001.png", galleryFileName("黑白的 \n\n 本子", 1L, 1, "png"))
    }

    /**
     * 洗空了就回落 `NekoToon_{aid}`。
     *
     * 库里的元数据拿不到时（`album == null`）标题就是空串 —— 那时候文件名不能是 `_001.jpg`。
     */
    @Test
    fun `空标题回落成带 aid 的名字`() {
        assertEquals("NekoToon_385414_001.jpg", galleryFileName("", 385414L, 1, "jpg"))
        assertEquals("NekoToon_385414_001.jpg", galleryFileName("   ", 385414L, 1, "jpg"))
        assertEquals("NekoToon_385414_001.jpg", galleryFileName("...", 385414L, 1, "jpg"))
    }

    /**
     * 超长标题要截断 —— 文件名撑太长在部分 ROM 上会被系统改名或截尾，
     * 截在哪里由我们决定好过由系统决定。
     */
    @Test
    fun `超长标题截到 40 字`() {
        val name = galleryFileName("字".repeat(80), 1L, 2, "jpg")
        assertEquals("字".repeat(40) + "_002.jpg", name)
    }

    /** 截断之后末尾不能留空格或点 —— 前者看起来是脏数据，后者会被当成隐藏文件。 */
    @Test
    fun `截断后不留尾巴上的空格与点`() {
        assertEquals("ab_001.jpg", galleryFileName("ab          ", 1L, 1, "jpg"))
        assertEquals("abc_001.jpg", galleryFileName("abc.", 1L, 1, "jpg"))
    }

    // ---------- 格式嗅探 ----------

    @Test
    fun `按 magic bytes 认出四种格式`() {
        assertEquals(ImageFormat.JPEG, imageFormatOf(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())))
        assertEquals(ImageFormat.PNG, imageFormatOf(byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 0x0D)))
        assertEquals(ImageFormat.GIF, imageFormatOf("GIF89a".toByteArray()))
        assertEquals(ImageFormat.WEBP, imageFormatOf(riff("WEBP")))
    }

    /**
     * 认不出来**按 JPEG 兜底**而不是抛错。
     *
     * 站点绝大多数页图就是 JPEG；宁可扩展名偶尔猜错，也不能因为嗅探失败让整个保存失败。
     */
    @Test
    fun `认不出的格式兜底成 JPEG`() {
        assertEquals(ImageFormat.JPEG, imageFormatOf(byteArrayOf(1, 2, 3, 4)))
        assertEquals(ImageFormat.JPEG, imageFormatOf(ByteArray(0)))
        // RIFF 开头但不是 WEBP（比如 .wav）—— 只认前 4 字节是不够的
        assertEquals(ImageFormat.JPEG, imageFormatOf(riff("WAVE")))
    }

    /** 只有 4 个字节时 WEBP 那段不能越界读。 */
    @Test
    fun `短到只剩 RIFF 也不越界`() {
        assertEquals(ImageFormat.JPEG, imageFormatOf(byteArrayOf(0x52, 0x49, 0x46, 0x46)))
    }

    /** `RIFF____WEBP` 的 12 字节头。 */
    private fun riff(fourCC: String): ByteArray =
        "RIFF".toByteArray() + byteArrayOf(0, 0, 0, 0) + fourCC.toByteArray()
}
