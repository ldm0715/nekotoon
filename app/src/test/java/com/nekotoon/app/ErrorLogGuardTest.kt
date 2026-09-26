package com.nekotoon.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 错误日志的**防滥用测试**。源码扫描，不是行为测试 —— 同 `WorkSafeGuardTest` 的方法论：
 * 「约定编译器不拦，所以把它变成可执行的」。
 *
 * 守四件事，每一条都对应一个真实的坏结果：
 * 1. `ErrorLog.record(` 只能出现在极少数地方 —— 它**同步写盘**，且判据是五问全过。
 * 2. `record` 的 `note` 不得拼作品字段 —— 那等于绕过工作场合模式。
 * 3. `data/log/` 里不得出现 `SimpleDateFormat` —— 同 `DateFormat.kt` 的既有禁令。
 * 4. `data/log/` 不得 import `ui/` —— 项目至今保持 `data/` 与 `di/` 零 `ui/` 依赖。
 */
class ErrorLogGuardTest {

    /**
     * 允许调 `ErrorLog.record` 的文件，**按文件名**。
     *
     * 这个白名单**每次变长都应该是一次经过思考的例外**（同
     * `WorkSafeGuardTest.asyncImageAllowed` 那句话）。现有的四条各有明确理由：
     * - `App.kt` —— 容器建不出来 = 全 App 不可用
     * - `AppContainer.kt` —— 启动副作用被 `runCatching` 静默吞掉的那几处
     * - `DownloadMigrationWorker.kt` —— 迁移失败走 `Result.failure`，不是未捕获异常
     * - `ErrorLog.kt` —— 它自己
     */
    private val recordAllowed = setOf(
        "App.kt",
        "AppContainer.kt",
        "DownloadMigrationWorker.kt",
        "ErrorLog.kt",
    )

    @Test
    fun `单测的工作目录下能定位到源码根`() {
        val src = sourceRoot()
        assertTrue("源码根不存在：${src.absolutePath}", src.isDirectory)
        assertTrue("源码根下没有 kt 文件：${src.absolutePath}", sourceFiles().isNotEmpty())
    }

    @Test
    fun `record 只能出现在白名单里`() {
        val offenders = sourceFiles()
            .filter { it.readText().contains("ErrorLog.record(") }
            .map { it.name }
            .filterNot { it in recordAllowed }
            .sorted()

        assertEquals(
            "错误日志是「没人看见的故障」的出口，不是所有故障的出口 —— " +
                "已经弹过 UI 的失败不缺出口，而它同步写盘。" +
                "加之前先过一遍判据：不可用 / 用户自己恢复不了 / 已被 runCatching 静默吞掉 / " +
                "不高频 / 有我们能改的东西。五问全「是」才记，然后再往这份白名单里加名字。",
            emptyList<String>(),
            offenders,
        )
    }

    @Test
    fun `record 的 note 不得拼作品字段`() {
        // 同一行、或紧接的三行之内（调用可能换行）
        val banned = Regex("""\b(album|aid|\.title|\.desc)\b""")
        val offenders = sourceFiles()
            .filter { it.name != "ErrorLog.kt" }
            .flatMap { file ->
                val lines = file.readLines()
                lines.indices.filter { lines[it].contains("ErrorLog.record(") }.mapNotNull { i ->
                    val window = lines.subList(i, minOf(i + 3, lines.size)).joinToString(" ")
                    if (banned.containsMatchIn(window)) "${file.name}: ${window.trim()}" else null
                }
            }

        assertEquals(
            "`note` 是自由文本通道，拼上作品字段就等于绕过工作场合模式。" +
                "它只允许是固定字面量或 `Throwable.message` —— 日志里不该出现任何业务信息。",
            emptyList<String>(),
            offenders,
        )
    }

    @Test
    fun `log 目录不得出现 SimpleDateFormat`() {
        val offenders = logFiles()
            .filter { it.readText().contains("SimpleDateFormat") }
            .map { it.name }

        assertEquals(
            "不给 Locale 的 `SimpleDateFormat` 会输出佛历 / 民国纪年，" +
                "也可能把数字换成本地字形。时间一律用 `java.time`，" +
                "且时区走参数（见 `ui/common/DateFormat.kt`）。",
            emptyList<String>(),
            offenders,
        )
    }

    @Test
    fun `log 层不得依赖 ui 层`() {
        val offenders = logFiles()
            .filter { it.readText().contains("import com.nekotoon.app.ui.") }
            .map { it.name }

        assertEquals(
            "`data/` 与 `di/` 至今零 `ui/` import，分层靠的就是这条。" +
                "要在 data 层用到 ui 的东西（比如 `maskedTitle`），" +
                "照 `AppContainer` 的做法从 `App.kt` 以 lambda 注入。",
            emptyList<String>(),
            offenders,
        )
    }

    // ---------- 扫描基建 ----------

    /** AGP 的 JVM 单测工作目录是**模块目录**（`app/`），不是仓库根。 */
    private fun sourceRoot(): File = File(System.getProperty("user.dir"), "src/main/java")

    private fun sourceFiles(): List<File> =
        sourceRoot().walkTopDown().filter { it.extension == "kt" }.toList()

    private fun logFiles(): List<File> =
        File(sourceRoot(), "com/nekotoon/app/data/log").walkTopDown()
            .filter { it.extension == "kt" }
            .toList()
}
