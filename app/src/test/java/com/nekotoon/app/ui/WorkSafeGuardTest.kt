package com.nekotoon.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 工作场合模式的**防绕过测试**。这是个源码扫描测试，不是行为测试 ——
 * 项目没有 Compose UI 测试基建，而这里要守的是「有没有人新写了一个绕过点」，
 * 那是个结构性属性，扫源码反而比跑 UI 更直接、更便宜。
 *
 * ## 为什么必须有这条
 *
 * 「马赛克 / 不出图」靠两条约定生效：
 * 1. 图片必须走 [com.nekotoon.app.ui.common.workSafeImageModel]
 *    （`NO_IMAGES` 时返回 null，**不发请求**）
 * 2. 作品标题必须走 [com.nekotoon.app.ui.common.maskedTitle]
 * 3. 作品简介必须走 [com.nekotoon.app.ui.common.freeTextSuppressed]
 *
 * 三者都是**约定**，编译器不会拦。只要有一个页面直接写
 * `AsyncImage(model = coverUrl(...))`，或者直接 `Text(album.title)`，
 * 那一页就整页漏掉 —— 而作者自己测的时候是正常模式，根本看不见。
 *
 * 所以这里把它变成可执行的：**新增展示封面的组件时必须走 `AlbumCover`，
 * 新增展示标题的地方必须走 `maskedTitle`，新增展示简介的地方必须走
 * `freeTextSuppressed`**，否则这个测试红。
 */
class WorkSafeGuardTest {

    /**
     * 允许直接出现 `AsyncImage` 的文件。
     *
     * - `AlbumCover.kt` —— 封面图的唯一入口，三分支都在里面
     * - `ReaderPageImage.kt` —— **整页图**的唯一入口（阅读器的 `PageImage` 和
     *   详情页预览九宫格都走它）。它不是封面（页图本来就没有标题），
     *   但带域名降级链，和封面不是一回事
     * - `UserAvatar.kt` —— 用户头像。不是作品封面（没有 3:4 / 角标 / 标题），
     *   但它**照样走 `workSafeImageModel`**：头像本身可能就是一张作品图，
     *   隐蔽 / 不出图两档不能在头像这里开一个口子
     *
     * 新增展示图片的组件时**不要往这里加名字** —— 先想清楚能不能复用上面两个。
     * 这个白名单每次变长都应该是一次经过思考的例外。
     */
    private val asyncImageAllowed = setOf("AlbumCover.kt", "ReaderPageImage.kt", "UserAvatar.kt")

    /**
     * 会被当成「作品实体」的接收者名。标题规则和简介规则共用这一张名单。
     *
     * ⚠️ 这是个**启发式**，不是类型分析 —— 所以特意用了白名单而不是
     * 「凡是 `.title` 都算」。`section.title`（首页分组的分类名，如「最新更新」）
     * 是普通字符串，不需要脱敏；如果放开成 `.title` 就会误伤它。
     *
     * 新增实体类型时把变量名加进来即可。
     */
    private val workReceivers = listOf("album", "detail", "item", "entry", "work")

    private val albumTitlePattern = Regex(
        """\b(${workReceivers.joinToString("|")})\.title\b""",
    )

    /**
     * 会被当成「作品简介」的字段名。
     *
     * 同上，也是启发式：来源只有 `AlbumDetail.desc` 一个字段，
     * 但同一个值可能挂着不同的变量名传进渲染函数，所以按名单匹配而不是写死 `detail`。
     */
    private val freeTextPattern = Regex(
        """\b(${workReceivers.joinToString("|")})\.desc\b""",
    )

    // ---------- 基本前提 ----------

    @Test
    fun `单测的工作目录下能定位到源码根`() {
        val src = sourceRoot()
        // 显式断言而不是让它在空文件列表上"通过"——
        // 路径假设一旦失效，这个测试就会变成安慰剂，静默地什么都不检查。
        assertTrue("源码根不存在：${src.absolutePath}", src.isDirectory)
        assertTrue("源码根下没有 kt 文件：${src.absolutePath}", sourceFiles().isNotEmpty())
    }

    // ---------- 规则一：图片 ----------

    @Test
    fun `AsyncImage 只允许出现在 AlbumCover 与 PageImage 里`() {
        val offenders = sourceFiles()
            .filter { it.name !in asyncImageAllowed }
            .filter { it.readText().contains("AsyncImage(") }
            .map { it.relativePath() }
            .sorted()

        assertEquals(
            "这些文件直接用了 AsyncImage —— 绕过 workSafeImageModel 就没法保证" +
                "「不出图」档不发请求。封面的正解是 AlbumCover。",
            emptyList<String>(),
            offenders,
        )
    }

    // ---------- 规则二：标题 ----------

    @Test
    fun `直接渲染作品标题的地方必须同时调 maskedTitle`() {
        val offenders = sourceFiles()
            // 没在渲染的文件（ViewModel 里把标题写进数据库之类）不算
            .filter { it.readText().contains("Text(") }
            .filter { albumTitlePattern.containsMatchIn(it.readText()) }
            .filter { !it.readText().contains("maskedTitle(") }
            .map { it.relativePath() }
            .sorted()

        assertEquals(
            "这些文件渲染了作品标题却没调 maskedTitle —— 标题本身就是最露骨的部分，" +
                "只糊图不糊标题等于没做。",
            emptyList<String>(),
            offenders,
        )
    }

    // ---------- 规则三：简介这类自由文本 ----------

    @Test
    fun `渲染作品简介的地方必须同时调 freeTextSuppressed`() {
        val offenders = sourceFiles()
            .filter { it.readText().contains("Text(") }
            .filter { freeTextPattern.containsMatchIn(it.readText()) }
            .filter { !it.readText().contains("freeTextSuppressed(") }
            .map { it.relativePath() }
            .sorted()

        assertEquals(
            "这些文件渲染了作品简介却没调 freeTextSuppressed —— 简介里常常就是标题原文，" +
                "标题遮成「作品 #id」而底下原样叉出一段简介，等于标题白遮。",
            emptyList<String>(),
            offenders,
        )
    }

    // ---------- 规则四：缓存 key ----------

    @Test
    fun `图片请求必须挂稳定的磁盘缓存 key`() {
        val workSafe = File(sourceRoot(), "com/nekotoon/app/ui/common/WorkSafe.kt")
        assertTrue("WorkSafe.kt 不见了：${workSafe.absolutePath}", workSafe.isFile)

        val text = workSafe.readText()
        assertTrue(
            "workSafeImageModel 必须给远程 URL 设 diskCacheKey。" +
                "不设的话 Coil 拿整个 URL 当 key，而 URL 里的 verify 签名走 6 小时 UTC 网格轮换、" +
                "域名也会随线路降级变化 —— 等于周期性地把整个图片磁盘缓存作废，" +
                "重读同一本书要整本重下。见 ImageHostMapper.cacheKey 与基础测试 ImageCacheKeyTest。",
            text.contains("diskCacheKey("),
        )
        // 反过来也要守住：内存 key 不能跟着一起设。
        // Coil 的内存缓存存的是**按尺寸解码后的位图**，马赛克档解码到 24px、
        // 正常档解码到显示尺寸，共用内存 key 会让两者互相覆盖。
        assertTrue(
            "不要给图片设 memoryCacheKey —— 马赛克档与正常档的解码尺寸不同，" +
                "共用内存缓存 key 会把 24px 的马赛克位图当正常图放大渲染。",
            !text.contains("memoryCacheKey("),
        )
    }

    // ---------- 扫描基建 ----------

    /**
     * AGP 的 JVM 单测工作目录是**模块目录**（`app/`），不是仓库根。
     * 所以这里是 `app/src/main/java`。
     */
    private fun sourceRoot(): File =
        File(System.getProperty("user.dir"), "src/main/java")

    private fun sourceFiles(): List<File> =
        sourceRoot().walkTopDown().filter { it.extension == "kt" }.toList()

    private fun File.relativePath(): String = relativeTo(sourceRoot()).path
}
