package com.nekotoon.app.data.prefs

import com.nekotoon.app.data.backup.BackupPart
import com.nekotoon.app.data.net.joinBase
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 备份目录的默认值。`WebdavStore` 自己没法单测（要 `Context`），所以规则抽在
 * [webdavFolderOrDefault] 上，这里钉的就是它。
 *
 * ⚠️ 这里每条用例都来自一个**真的会踩到的**形状：老配置把文件夹写在地址里、那个 key
 * 从来没写过。若默认值不跟地址联动，这批用户升一次级就变成「目标文件夹在服务器上
 * 不存在」，而他们什么也没改。
 */
class WebdavStorePureTest {

    @Test
    fun legacyStampIsReplacedPerPart() {
        val old = BackupStamp(okAt = 123, favorites = 20, tags = 5)
        val newer = BackupStamp(okAt = 456, favorites = 22)
        val stamps = backupStamps(old, newer, null)
        assertEquals(newer, stamps[BackupPart.FAVORITES])
        assertEquals(old, stamps[BackupPart.TAGS])
        assertEquals(setOf(BackupPart.FAVORITES), backupStamps(old.copy(tags = 0), null, null).keys)
    }

    // ---------- 从没配过：给默认目录 ----------

    @Test
    fun `没配过就用默认目录`() {
        assertEquals(DEFAULT_WEBDAV_FOLDER, webdavFolderOrDefault(null, null))
        assertEquals(DEFAULT_WEBDAV_FOLDER, webdavFolderOrDefault(null, ""))
        assertEquals(DEFAULT_WEBDAV_FOLDER, webdavFolderOrDefault(null, "   "))
    }

    // ---------- 老配置：文件夹写在地址里 ----------

    @Test
    fun `地址里有内容的旧配置仍然是空串`() {
        // 这一条是这个函数存在的唯一理由：不给 nekotoon，
        // 否则基址会平白多出一层并不存在的目录
        val url = "https://dav.example.com/dav/我的备份"
        assertEquals("", webdavFolderOrDefault(null, url))
        assertEquals(url, joinBase(url, webdavFolderOrDefault(null, url)))
    }

    // ---------- 显式写过的：原样返回 ----------

    @Test
    fun `写过什么就是什么`() {
        val url = "https://dav.example.com/dav"
        // 点过「不放进子文件夹」再确认 → 空串，语义是「直接用入口地址」
        assertEquals("", webdavFolderOrDefault("", url))
        assertEquals("nekotoon", webdavFolderOrDefault("nekotoon", url))
        assertEquals("我的备份/wnacg", webdavFolderOrDefault("我的备份/wnacg", url))
        // 存过值之后地址怎么改都不影响这一项
        assertEquals("nekotoon", webdavFolderOrDefault("nekotoon", null))
    }
}
