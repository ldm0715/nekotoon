package com.nekotoon.app.data.backup

import java.time.LocalDate
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 备份文件的格式、命名与版本门槛。
 *
 * 用**和 `AppContainer` 同一套配置**的 `Json`（`ignoreUnknownKeys` / `explicitNulls = false`），
 * 因为「`format` / `version` 到底写不写得出去」这件事完全取决于这套配置 ——
 * 换个默认配置来测就测不到真正会出问题的那个组合。
 */
class BackupFileTest {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        explicitNulls = false
    }

    private fun sample() = BackupFile(
        format = BACKUP_FORMAT,
        version = LEGACY_VERSION,
        exportedAt = 1_758_350_000_000,
        appVersion = "1.0",
        groups = listOf(BackupGroup(name = "待读", createdAt = 1_758_000_000_000, pinned = true)),
        tagGroups = listOf(BackupTagGroup(name = "画师", createdAt = 1_758_000_000_000)),
        tags = listOf(BackupTag(name = "画师甲", addedAt = 1_758_100_000_000, group = "画师")),
        favorites = listOf(
            BackupFavorite(
                aid = 385236,
                addedAt = 1_758_123_456_789,
                groups = listOf("待读"),
                album = BackupAlbum(
                    title = "标题",
                    cover = "//img1.wnacg.download/a.jpg",
                    category = "同人誌",
                    pages = 24,
                    author = "作者",
                ),
            ),
        ),
    )

    // ---------------- 文件名 ----------------

    @Test
    fun `文件名就是本地日期`() {
        assertEquals("2026-09-20.json", backupFileName(LocalDate.of(2026, 9, 20)))
        assertEquals("2026-01-05.json", backupFileName(LocalDate.of(2026, 1, 5)))
    }

    @Test
    fun `文件名解析只认自己那种`() {
        assertEquals(LocalDate.of(2026, 9, 20), parseBackupDate("2026-09-20.json"))

        // 临时文件不是备份：它要被列举逻辑过滤掉，所以解析也必须是 null
        assertNull(parseBackupDate("2026-09-20.json.tmp"))
        assertNull(parseBackupDate("notes.json"))
        assertNull(parseBackupDate("2026-9-20.json"))
        assertNull(parseBackupDate("20260920.json"))
        assertNull(parseBackupDate("2026-09-20.json.bak"))
        // 形状对但日期非法：不能让它把 `LocalDate.of` 抛出去
        assertNull(parseBackupDate("2026-13-40.json"))
    }

    // ---------------- 编码 ----------------

    @Test
    fun `format 和 version 一定写得出去`() {
        // ⚠️ 这两条是本文件里最要紧的一个断言。共享的 Json **没开 `encodeDefaults`**，
        // 所以只要这两个字段带上默认值，编码时就会被省掉 —— 而它们正是
        // 「这到底是不是本应用的备份」的判据。省掉之后我们自己写的备份自己都读不回来。
        val text = encodeBackup(sample(), json)
        assertTrue("没有写出 format：$text", text.contains("\"format\":\"$BACKUP_FORMAT\""))
        assertTrue("没有写出 version：$text", text.contains("\"version\":$LEGACY_VERSION"))
    }

    @Test
    fun `往返之后内容不变`() {
        val decoded = decodeBackup(encodeBackup(sample(), json), json)
        assertTrue("解不出来", decoded is BackupParse.Ok)
        assertEquals(sample(), (decoded as BackupParse.Ok).file)
    }

    @Test
    fun `封面存的是 API 原样的地址`() {
        // 换过域名的 URL 一落库就死了（见 AlbumEntity 的类注释），备份里同理
        val text = encodeBackup(sample(), json)
        assertTrue(text.contains("//img1.wnacg.download/a.jpg"))
    }

    // ---------------- 解码的三道门 ----------------

    @Test
    fun splitFilesContainOnlyTheirOwnData() {
        val original = sample()
        val favorites = original.only(BackupPart.FAVORITES)
        val tags = original.only(BackupPart.TAGS)
        assertEquals(2, favorites.version)
        assertEquals(1, tags.version)
        assertEquals(TAG_FORMAT, tags.format)
        assertTrue(favorites.tags.isEmpty() && favorites.tagGroups.isEmpty())
        assertTrue(tags.favorites.isEmpty() && tags.groups.isEmpty())
        for (file in listOf(favorites, tags)) {
            assertEquals(BackupParse.Ok(file), decodeBackup(encodeBackup(file, json), json))
        }
        assertTrue(decodeBackup(encodeBackup(tags.copy(version = 2), json), json) is BackupParse.Bad)
        assertTrue(decodeBackup(encodeBackup(original.copy(version = 2), json), json) is BackupParse.Bad)
        assertTrue(decodeBackup(encodeBackup(original.copy(format = TAG_FORMAT), json), json) is BackupParse.Bad)
    }

    @Test
    fun `缺 format 就当不是本应用的备份`() {
        val text = """{"version":1,"exportedAt":1,"favorites":[]}"""
        assertEquals(BackupParse.Bad("这不是本应用的备份文件"), decodeBackup(text, json))
    }

    @Test
    fun `缺 version 也当不是本应用的备份`() {
        val text = """{"format":"$BACKUP_FORMAT","exportedAt":1}"""
        assertTrue(decodeBackup(text, json) is BackupParse.Bad)
    }

    @Test
    fun `format 对不上就拒绝`() {
        val text = """{"format":"someone.else","version":1,"exportedAt":1}"""
        assertEquals(BackupParse.Bad("这不是本应用的备份文件"), decodeBackup(text, json))
    }

    @Test
    fun `根本不是 JSON 就拒绝`() {
        assertTrue(decodeBackup("这不是 JSON", json) is BackupParse.Bad)
        assertTrue(decodeBackup("", json) is BackupParse.Bad)
    }

    @Test
    fun `version 比我们新就拒绝 而且要说明白`() {
        val text = """{"format":"$BACKUP_FORMAT","version":${SUPPORTED_VERSION + 1},"exportedAt":1}"""
        val result = decodeBackup(text, json)
        assertTrue(result is BackupParse.Bad)
        // 不能含混地归到「不是本应用的备份」—— 用户需要知道该去升级应用
        assertTrue((result as BackupParse.Bad).reason.contains("更新版本"))
    }

    @Test
    fun `version 是 0 或负数也拒绝`() {
        listOf(0, -1).forEach { v ->
            val text = """{"format":"$BACKUP_FORMAT","version":$v,"exportedAt":1}"""
            assertTrue("version=$v 不该被接受", decodeBackup(text, json) is BackupParse.Bad)
        }
    }

    @Test
    fun `陌生人加了字段不影响我们读`() {
        val text = """
            {"format":"$BACKUP_FORMAT","version":1,"exportedAt":1,"whatever":{"deep":[1,2]}}
        """.trimIndent()
        assertTrue(decodeBackup(text, json) is BackupParse.Ok)
    }

    @Test
    fun `分组和收藏缺省时是空表 不是解析失败`() {
        val text = """{"format":"$BACKUP_FORMAT","version":1,"exportedAt":1}"""
        val result = decodeBackup(text, json)
        assertTrue(result is BackupParse.Ok)
        assertTrue((result as BackupParse.Ok).file.favorites.isEmpty())
        assertTrue(result.file.groups.isEmpty())
        // 加 tags 之前的备份就是没有这个键，必须照常读进来
        assertTrue(result.file.tags.isEmpty())
    }

    @Test
    fun `标签往返之后内容不变`() {
        val text = encodeBackup(sample(), json)
        assertTrue("没有写出 tags：$text", text.contains("\"tags\""))
        val decoded = decodeBackup(text, json) as BackupParse.Ok
        assertEquals(
            listOf(BackupTag(name = "画师甲", addedAt = 1_758_100_000_000, group = "画师")),
            decoded.file.tags,
        )
        assertEquals(listOf(BackupTagGroup(name = "画师", createdAt = 1_758_000_000_000)), decoded.file.tagGroups)
    }

    @Test
    fun `旧备份没有标签分组时落空表`() {
        val text = """{"format":"$BACKUP_FORMAT","version":1,"exportedAt":1,"tags":[{"name":"甲"}]}"""
        val decoded = decodeBackup(text, json) as BackupParse.Ok
        assertTrue(decoded.file.tagGroups.isEmpty())
        assertNull(decoded.file.tags.single().group)
    }
}
