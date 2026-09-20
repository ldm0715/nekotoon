package com.wnacgreader.app.ui.settings

import com.wnacgreader.app.data.prefs.BackupStamp
import com.wnacgreader.app.data.prefs.WebdavSettings
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 界面上的那几句话与行内校验。
 *
 * 抽成纯函数的理由同 `GroupNameDialog.groupNameError`：Compose 侧的校验在没有设备的环境里
 * 验不了，而这里每一条都是「说错了会让用户做错事」的文案。
 */
class WebdavFormatTest {

    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")

    /** 2026-09-20 12:00（东八区） */
    private val noon = 1_789_876_800_000L

    private fun daysAgo(days: Long) = noon - days * 86_400_000L

    private val configured = WebdavSettings(
        enabled = true,
        url = "https://dav.example.com/dav/wnacg",
        user = "u",
        password = "p",
    )

    // ---------------- 主页那行摘要 ----------------

    @Test
    fun `没启用就直接说没启用`() {
        assertEquals(
            "未启用",
            webdavSummary(configured.copy(enabled = false), null, noon),
        )
    }

    @Test
    fun `启用了但没填完`() {
        assertEquals("还没填完", webdavSummary(configured.copy(url = ""), null, noon))
        assertEquals("还没填完", webdavSummary(configured.copy(user = "  "), null, noon))
        // 地址不是 http(s) 也算没填完 —— 否则用户会看到「还没备份过」而不知道是地址不对
        assertEquals("还没填完", webdavSummary(configured.copy(url = "dav.example.com"), null, noon))
    }

    @Test
    fun `配好了但从没备份过`() {
        assertEquals("还没备份过", webdavSummary(configured, null, noon))
        assertEquals("还没备份过", webdavSummary(configured, BackupStamp(), noon))
    }

    @Test
    fun `备份过就说多久以前`() {
        assertEquals("今天备份过", webdavSummary(configured, BackupStamp(okAt = noon), noon))
        assertEquals("昨天备份过", webdavSummary(configured, BackupStamp(okAt = daysAgo(1)), noon))
        assertEquals(
            "上次备份 3 天前",
            webdavSummary(configured, BackupStamp(okAt = daysAgo(3)), noon),
        )
    }

    @Test
    fun `太久没备份就加一句建议`() {
        // 这行是用户唯一会无意中看见的备份状态，隔太久要主动说一句
        assertEquals(
            "上次备份 12 天前 · 建议备份",
            webdavSummary(configured, BackupStamp(okAt = daysAgo(12)), noon),
        )
        // 刚好到线的当天还不算
        assertEquals(
            "上次备份 6 天前",
            webdavSummary(configured, BackupStamp(okAt = daysAgo(6)), noon),
        )
    }

    @Test
    fun `失败优先于成功 而且不会被成功的时间盖掉`() {
        // 「三天前成功过」+「刚才失败了」是最需要被看见的组合
        val stamp = BackupStamp(okAt = daysAgo(3), favorites = 128, error = "连不上服务器", errorAt = noon)
        assertEquals("上次备份失败", webdavSummary(configured, stamp, noon))
    }

    // ---------------- 失败提示里那两个时间戳 ----------------

    @Test
    fun `成功和失败的时间戳互不覆盖`() {
        val stamp = BackupStamp(okAt = daysAgo(3), favorites = 128, groups = 6)
            .copy(error = "写不进去", errorAt = noon)

        // 摘要说失败，但「上次成功是三天前」这条信息还在 —— 那是用户判断
        // 「我还安不安全」时唯一要看的东西
        assertTrue(stamp.failed)
        assertTrue(stamp.hasSuccess)
        assertEquals(6, stamp.groups)
    }

    // ---------------- 备份列表的日期 ----------------

    @Test
    fun `备份列表按文件名给相对日期`() {
        val today = LocalDate.of(2026, 9, 20)
        assertEquals("今天", backupNameLabel("2026-09-20.json", today))
        assertEquals("昨天", backupNameLabel("2026-09-19.json", today))
        assertEquals("3 天前", backupNameLabel("2026-09-17.json", today))
        // 超过 30 天就不说「几个月前」了 —— 那时候它既分不出先后也没有信息量
        assertEquals("2026-07-01", backupNameLabel("2026-07-01.json", today))
    }

    @Test
    fun `认不出名字时原样显示 而不是显示空白`() {
        assertEquals("weird.json", backupNameLabel("weird.json", LocalDate.of(2026, 9, 20)))
    }

    // ---------------- 输入框校验 ----------------

    @Test
    fun `地址校验是逐条说的`() {
        assertNull(webdavUrlError("https://dav.example.com/dav"))
        assertNull(webdavUrlError("http://192.168.1.5:5005/dav"))

        assertEquals("地址不能为空", webdavUrlError(""))
        assertTrue(webdavUrlError("dav.example.com")!!.contains("https://"))
        assertTrue(webdavUrlError("https://user:pw@dav.example.com/dav")!!.contains("用户名"))
        assertTrue(webdavUrlError("https://dav.example.com/dav?a=1")!!.contains("?"))
    }

    @Test
    fun `账号不能为空`() {
        assertNull(webdavUserError("u"))
        assertEquals("账号不能为空", webdavUserError(""))
        assertEquals("账号不能为空", webdavUserError("   "))
    }

    @Test
    fun `http 地址本身是合法的 只是要被标出来`() {
        // 不能一刀切禁掉：家用 NAS 的 WebDAV 多半就是 http，
        // 局域网里那段明文是用户自己划的安全边界。所以它是「合法但要确认」。
        val url = "http://192.168.1.5:5005/dav"
        assertNull(webdavUrlError(url))
        assertTrue(isInsecureHttp(url))
        assertTrue(!isInsecureHttp("https://dav.example.com/dav"))
    }

    // ---------------- 文件夹 ----------------

    @Test
    fun `文件夹那一行的摘要`() {
        assertEquals("用入口地址", webdavFolderLabel(""))
        assertEquals("用入口地址", webdavFolderLabel("  "))
        assertEquals("我的备份/wnacg", webdavFolderLabel("我的备份/wnacg"))
    }

    @Test
    fun `配不配得成看的是拼出来的地址`() {
        // 地址和账号都在，但文件夹带路径穿越 → 不算配好
        assertTrue(webdavConfigured(configured))
        assertTrue(webdavConfigured(configured.copy(folder = "我的备份")))
        assertTrue(!webdavConfigured(configured.copy(folder = "../别处")))
        // 密码留空是合法的（有些 WebDAV 服务对局域网开放）
        assertTrue(webdavConfigured(configured.copy(password = "")))
    }

    @Test
    fun `拼出来的基址是入口加文件夹`() {
        assertEquals("https://dav.example.com/dav/wnacg", webdavBase(configured))
        // 文件夹为空时就是入口本身 —— **老配置正是这个形状**，
        // 所以加了 folder 这一项不需要任何迁移
        assertEquals("https://dav.example.com/dav/wnacg", webdavBase(configured.copy(folder = "")))
    }

    // ---------------- 新建文件夹的名字 ----------------

    @Test
    fun `新建文件夹的名字校验`() {
        assertNull(webdavFolderNameError("我的备份"))
        assertNull(webdavFolderNameError("  wnacg  "))

        assertEquals("名字不能为空", webdavFolderNameError(""))
        assertEquals("名字不能为空", webdavFolderNameError("   "))
        // ⚠️ 带斜杠必须挡：名字会进路径，再列出来就变成两层，用户看到一个自己没建过的层级
        assertTrue(webdavFolderNameError("a/b")!!.contains("斜杠"))
        assertTrue(webdavFolderNameError("a\\b")!!.contains("斜杠"))
        assertTrue(webdavFolderNameError("..")!!.contains("用不了"))
        assertTrue(webdavFolderNameError(".")!!.contains("用不了"))
        assertTrue(webdavFolderNameError("字".repeat(65))!!.contains("最多"))
        // 刚好到线还算能用
        assertNull(webdavFolderNameError("字".repeat(64)))
    }

    // ---------------- 浏览页走过的层级 ----------------

    @Test
    fun `浏览页只把入口之后的那几层存成路径`() {
        // 第一项是「入口」自己，它不是「选中的文件夹」
        assertEquals("", relativeFolderPath(listOf("入口")))
        assertEquals("我的备份", relativeFolderPath(listOf("入口", "我的备份")))
        assertEquals("我的备份/wnacg", relativeFolderPath(listOf("入口", "我的备份", "wnacg")))
        // 中间某一层名字是空的（服务器回了怪东西）不能让路径里出现空段
        assertEquals("wnacg", relativeFolderPath(listOf("入口", "", "wnacg")))
        assertEquals("", relativeFolderPath(emptyList()))
    }

    // ---------------- 时间换算 ----------------

    @Test
    fun `天数按自然日算而不是按 24 小时算`() {
        // 昨晚 23:00 到今天 00:30 只隔了一个半小时，但那是「昨天」
        val tonight = LocalDate.of(2026, 9, 20).atTime(23, 0).atZone(zone).toInstant().toEpochMilli()
        val tomorrow = LocalDate.of(2026, 9, 21).atTime(0, 30).atZone(zone).toInstant().toEpochMilli()
        assertEquals(1L, daysBetween(tonight, tomorrow, zone))
    }

    @Test
    fun `时间戳文案带上时分`() {
        assertEquals("2026-09-20 12:00", webdavStamp(noon, zone))
    }
}
