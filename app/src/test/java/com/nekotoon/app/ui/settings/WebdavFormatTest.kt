package com.nekotoon.app.ui.settings

import com.nekotoon.app.data.backup.BackupPart
import com.nekotoon.app.data.prefs.BackupStamp
import com.nekotoon.app.data.prefs.ShelfMode
import com.nekotoon.app.data.prefs.WebdavSettings
import com.nekotoon.app.data.repo.BackupDiff
import com.nekotoon.app.data.repo.backupParts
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

    @Test
    fun unifiedBackupUsesCurrentShelfMode() {
        val stamps = mapOf(
            BackupPart.FAVORITES to BackupStamp(okAt = noon, favorites = 12, groups = 2),
            BackupPart.TAGS to BackupStamp(okAt = noon, tags = 8, tagGroups = 3),
        )
        val local = ShelfMode.LOCAL.backupParts()
        val official = ShelfMode.OFFICIAL.backupParts()
        assertEquals(stamps.keys, local)
        assertEquals(setOf(BackupPart.TAGS), official)
        assertEquals("${webdavStamp(noon)} · 12 本收藏 · 8 个标签", lastBackupSummary(local, stamps))
        assertEquals("${webdavStamp(noon)} · 8 个标签", lastBackupSummary(official, stamps))
        assertEquals("已备份 12 本收藏、8 个标签", backupResultMessage(stamps))
        assertEquals("已备份 8 个标签", backupResultMessage(stamps.filterKeys { it in official }))
    }

    @Test
    fun partialFailurePreservesIndependentResults() {
        val stamps = mapOf(
            BackupPart.FAVORITES to BackupStamp(okAt = noon, favorites = 12),
            BackupPart.TAGS to BackupStamp(error = "写入失败"),
        )
        assertEquals("已备份 12 本收藏\n标签备份失败，写入失败", backupResultMessage(stamps))
        assertEquals(
            "收藏 · ${webdavStamp(noon)}\n标签 · 还没有备份过",
            lastBackupSummary(ShelfMode.LOCAL.backupParts(), stamps),
        )
    }

    /** 完整可用的一份配置：三个字段都在，也选好了文件夹。 */
    private val configured = WebdavSettings(
        enabled = true,
        url = "https://dav.example.com/dav",
        folder = "nekotoon",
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

    // ---------------- 收藏页同步键的引导语 ----------------

    @Test
    fun `配置完整时同步键没有引导语`() {
        assertNull(webdavSyncHint(configured))
    }

    @Test
    fun `同步键按缺的那一步给引导`() {
        // 顺序：开关 → 凭证 → 文件夹。开关没开时不能先说文件夹，那条路本来就走不通。
        assertEquals(
            "先在「设置 → 书架与同步」里打开开关。",
            webdavSyncHint(configured.copy(enabled = false)),
        )
        assertEquals(
            "先在「设置 → 书架与同步」里填好地址、账号和密码。",
            webdavSyncHint(configured.copy(user = "")),
        )
        assertEquals(
            "还差一个「备份文件夹」，去「设置 → 书架与同步」里选一个。",
            webdavSyncHint(configured.copy(folder = "")),
        )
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
    fun `密码不能为空`() {
        assertNull(webdavPasswordError("p"))
        // 落盘时不 trim（首尾空格可能是密码的一部分），但全空格不可能是本意
        assertNull(webdavPasswordError(" p "))
        assertEquals("密码不能为空", webdavPasswordError(""))
        assertEquals("密码不能为空", webdavPasswordError("   "))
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
        // 没有「用入口地址」这条出路了：备份必须落在某个子文件夹里
        assertEquals("还没选", webdavFolderLabel(""))
        assertEquals("还没选", webdavFolderLabel("  "))
        assertEquals("nekotoon", webdavFolderLabel("nekotoon"))
        assertEquals("nekotoon", webdavFolderLabel("/nekotoon/"))
    }

    @Test
    fun `填完了和选好文件夹是两件事`() {
        assertTrue(webdavCredentialsFilled(configured))
        // ⚠️ 这一条是防死锁的：文件夹为空时「填完了」必须仍然成立 ——
        // 「备份文件夹」那一行靠它才能点，而那一页正是把文件夹选出来的地方
        assertTrue(webdavCredentialsFilled(configured.copy(folder = "")))
        assertTrue(!webdavCredentialsFilled(configured.copy(user = "  ")))
        assertTrue(!webdavCredentialsFilled(configured.copy(url = "")))
    }

    @Test
    fun `配不配得成看的是拼出来的地址`() {
        assertTrue(webdavConfigured(configured))
        assertTrue(webdavConfigured(configured.copy(folder = "我的备份")))
        // 文件夹带路径穿越 → 不算配好
        assertTrue(!webdavConfigured(configured.copy(folder = "../别处")))
        // **必须选了文件夹**：没有目录就不给备份，备份文件不该散落在服务商的入口目录里
        assertTrue(!webdavConfigured(configured.copy(folder = "")))
        assertTrue(!webdavConfigured(configured.copy(folder = "  ")))
        // 密码必填：空密码的 Basic 只在极少数局域网服务上成立，换来的是「确定」测出
        // 一个成功、真正备份时 401 的假象 —— 用户对着一个绿的开关查不出问题
        assertTrue(!webdavConfigured(configured.copy(password = "")))
        assertTrue(!webdavConfigured(configured.copy(password = "   ")))
    }

    @Test
    fun `拼出来的基址是入口加文件夹`() {
        assertEquals("https://dav.example.com/dav/nekotoon", webdavBase(configured))
        // 文件夹为空时就是入口本身 —— 老配置（地址里已经带了文件夹）正是这个形状，
        // 所以 `joinBase` 必须保留这条语义，不能把空串当成默认目录
        assertEquals("https://dav.example.com/dav", webdavBase(configured.copy(folder = "")))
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

    // ---------------- 覆盖确认框里那句「丢了什么」 ----------------

    @Test
    fun `少什么才说什么`() {
        // 只列真的少了的那几项：少的是收藏就别提分组，否则用户会去数一个根本没丢的东西
        assertEquals("32 本收藏", cloudOnlyLabel(BackupDiff(cloudOnlyFavorites = 32)))
        assertEquals("1 个收藏分组", cloudOnlyLabel(BackupDiff(cloudOnlyGroups = 1)))
        assertEquals("3 个标签", cloudOnlyLabel(BackupDiff(cloudOnlyTags = 3)))
        assertEquals("32 本收藏、1 个收藏分组", cloudOnlyLabel(BackupDiff(32, 1)))
        assertEquals(
            "32 本收藏、1 个收藏分组、3 个标签",
            cloudOnlyLabel(BackupDiff(32, 1, 3)),
        )
    }
}
