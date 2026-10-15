package com.nekotoon.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 宽屏适配的**防绕过测试**。与 [WorkSafeGuardTest] 同一手法：扫源码而不是跑 UI ——
 * 这里要守的是「有没有人新写了一条绕过分档的路径」，那是个结构性属性。
 *
 * ## 为什么必须有这条
 *
 * 分档只有一条路：`NekoToonTheme` 读窗口宽度 → `LocalWindowWidth` 下发 → 页面读它。
 * 这些全是**约定**，编译器不会拦。只要某个页面自己写 `screenWidthDp > 840`，那一页在
 * 宽屏上就会单独坏掉 —— 而作者在手机上测的时候是正常的，根本看不见。
 *
 * 同理，限宽只有 `ContentFrame` 一个形态（`pageChrome()` 里已内置），列数只有
 * `WindowSize.gridColumns` 一处。
 */
class LayoutGuardTest {

    /**
     * 允许直接读屏幕宽度的文件。**每一个都得有理由**，这个名单每次变长都该是一次
     * 经过思考的例外。
     *
     * - `WindowSize.kt` —— 唯一的分档点
     * - `ReaderPrefetch.kt` —— 量的是**解码尺寸**（页图按窗口宽按比例解码），不是档位
     */
    private val widthReadAllowed = setOf(
        "theme/WindowSize.kt",
        "reader/ReaderPrefetch.kt",
    )

    @Test
    fun `屏幕宽度只在白名单里读取`() {
        val offenders = sourceFiles()
            .filter { it.readText().contains("screenWidthDp") }
            .map { it.relativePath() }
            .filter { path -> widthReadAllowed.none { path.endsWith(it) } }
            .sorted()

        assertEquals(
            "这些文件直接读了屏幕宽度。分档只有 `LocalWindowWidth` 一条路 —— " +
                "页面自己写宽度比较，那一页就会在宽屏上单独坏掉，而手机上测不出来。",
            emptyList<String>(),
            offenders,
        )
    }

    @Test
    fun `窗口宽度档只有一个 provider`() {
        val providers = sourceFiles()
            .filter { it.readText().contains("LocalWindowWidth provides") }
            .map { it.relativePath() }
            .sorted()

        assertEquals(
            "`LocalWindowWidth` 的 provider 只能有一处（`NekoToonTheme`）。" +
                "多提供一处就会出现「半屏一档、半屏另一档」。",
            // ⚠️ 路径相对 `src/main/java`，所以带完整包路径。
            listOf("com/nekotoon/app/ui/theme/Theme.kt"),
            providers,
        )
    }

    // ---------- 扫描基建 ----------

    @Test
    fun `单测的工作目录下能定位到源码根`() {
        val src = sourceRoot()
        // 显式断言而不是让它在空文件列表上"通过" —— 路径假设一旦失效，
        // 上面三条规则会静默地什么都不检查。
        assertTrue("源码根不存在：${src.absolutePath}", src.isDirectory)
        assertTrue("源码根下没有 kt 文件：${src.absolutePath}", sourceFiles().isNotEmpty())
    }

    /** AGP 的 JVM 单测工作目录是**模块目录**（`app/`），不是仓库根。 */
    private fun sourceRoot(): File =
        File(System.getProperty("user.dir"), "src/main/java")

    private fun sourceFiles(): List<File> =
        sourceRoot().walkTopDown().filter { it.extension == "kt" }.toList()

    /** 统一成 `/`：Windows 下 `File.path` 是反斜杠，白名单里的路径是正斜杠。 */
    private fun File.relativePath(): String =
        relativeTo(sourceRoot()).path.replace(File.separatorChar, '/')
}
