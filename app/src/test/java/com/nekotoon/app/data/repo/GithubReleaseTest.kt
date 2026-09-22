package com.nekotoon.app.data.repo

import com.nekotoon.app.data.api.dto.GithubRelease
import java.time.Instant
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * GitHub release 响应 → [ReleaseInfo]。
 *
 * 这一层要守的是**挑 asset 的规则**：挑错一个，弹层里那颗「更新」就会去下一个
 * 不是安装包的东西。JSON 解析本身用真实形态的样例钉住（GitHub 会加字段，
 * `ignoreUnknownKeys` 得真的生效）。
 */
class GithubReleaseTest {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        explicitNulls = false
    }

    private val sample = """
        {
          "tag_name": "v0.2.0",
          "name": "NekoToon 0.2.0",
          "body": "## 新增\n- 书架支持 #编号搜索\n",
          "html_url": "https://github.com/ldm0715/nekotoon/releases/tag/v0.2.0",
          "draft": false,
          "prerelease": false,
          "assets": [
            {
              "name": "nekotoon-0.2.0.apk",
              "browser_download_url": "https://github.com/ldm0715/nekotoon/releases/download/v0.2.0/nekotoon-0.2.0.apk",
              "size": 12345678
            },
            {
              "name": "nekotoon-0.2.0.apk.sha256",
              "browser_download_url": "https://example.com/checksum",
              "size": 64
            }
          ]
        }
    """.trimIndent()

    @Test
    fun `解析真实形态的响应`() {
        val info = json.decodeFromString<GithubRelease>(sample).toReleaseInfo()

        assertEquals("0.2.0", info.version)
        assertEquals("## 新增\n- 书架支持 #编号搜索", info.notes)
        assertEquals("https://github.com/ldm0715/nekotoon/releases/tag/v0.2.0", info.htmlUrl)
        assertEquals("nekotoon-0.2.0.apk", info.apkName)
        assertEquals(12345678L, info.apkSize)
    }

    /** `.sha256` 那个也以 `.apk` 开头，**不能**被选中。 */
    @Test
    fun `只挑 apk 结尾的资产`() {
        val info = json.decodeFromString<GithubRelease>(sample).toReleaseInfo()
        assertEquals(true, info.apkUrl?.endsWith("nekotoon-0.2.0.apk"))
    }

    @Test
    fun `没有 apk 时 apkUrl 为 null`() {
        val release = GithubRelease(
            tag_name = "v0.2.0",
            html_url = "https://example.com",
            assets = listOf(
                com.nekotoon.app.data.api.dto.GithubAsset("notes.md", "https://example.com/notes.md"),
            ),
        )
        assertNull(release.toReleaseInfo().apkUrl)
    }

    /** 空 assets 也要给 null，不能退化成「随便挑一个」。 */
    @Test
    fun `完全没有资产时也是 null`() {
        assertNull(GithubRelease(tag_name = "v1.0.0").toReleaseInfo().apkUrl)
    }

    @Test
    fun `地址为空的资产不算数`() {
        val release = GithubRelease(
            tag_name = "v0.2.0",
            assets = listOf(com.nekotoon.app.data.api.dto.GithubAsset("x.apk", "")),
        )
        assertNull(release.toReleaseInfo().apkUrl)
    }

    @Test
    fun `tag 的 v 前缀被剥掉`() {
        assertEquals("1.2.3", GithubRelease(tag_name = "v1.2.3").toReleaseInfo().version)
        assertEquals("1.2.3", GithubRelease(tag_name = "1.2.3").toReleaseInfo().version)
    }

    /** 没有 tag 时退回人写的标题，总比版本号是空串强。 */
    @Test
    fun `没有 tag 时退回 name`() {
        assertEquals("0.2.0", GithubRelease(tag_name = "", name = "0.2.0").toReleaseInfo().version)
    }

    /** 少给 `html_url` 时也要有个能跳的地方，不能是空串（点「前往下载」会没反应）。 */
    @Test
    fun `缺少 html_url 时兜底到仓库页`() {
        assertEquals(REPO_URL, GithubRelease(tag_name = "v1.0.0").toReleaseInfo().htmlUrl)
    }

    @Test
    fun `发布时间解析成时间戳`() {
        val info = GithubRelease(published_at = "2026-09-21T12:34:56Z").toReleaseInfo()
        assertEquals(Instant.parse("2026-09-21T12:34:56Z").toEpochMilli(), info.publishedAt)
    }

    /** 带偏移量的形态也认。 */
    @Test
    fun `发布时间带时区偏移也认`() {
        val info = GithubRelease(published_at = "2026-09-21T20:34:56+08:00").toReleaseInfo()
        assertEquals(Instant.parse("2026-09-21T12:34:56Z").toEpochMilli(), info.publishedAt)
    }

    /** 解析不了就是 0（弹层据此不画日期），不能让格式变动把整次检查打挂。 */
    @Test
    fun `发布时间格式怪就退回零，不抛异常`() {
        assertEquals(0L, GithubRelease(published_at = "上周二").toReleaseInfo().publishedAt)
        assertEquals(0L, GithubRelease().toReleaseInfo().publishedAt)
    }

    @Test
    fun `仓库地址常量与 slug 一致`() {
        assertEquals("https://github.com/$REPO_SLUG", REPO_URL)
    }
}
