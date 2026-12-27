package com.nekotoon.app.ui.update

import com.nekotoon.app.ui.common.MdBlock
import com.nekotoon.app.ui.common.markdownBlocks
import com.nekotoon.app.ui.common.plainText

data class ReleaseSection(
    val version: String,
    val publishedAt: Long,
    val blocks: List<MdBlock>,
) {
    val summary = blocks.firstOrNull {
        it is MdBlock.Para || it is MdBlock.Bullet || it is MdBlock.Ordered || it is MdBlock.Quote
    }?.plainText()?.substringBefore('\n')?.trim().orEmpty()
}

/**
 * 弹层要渲染的更新说明：去掉正文开头那行**和弹层自己重复**的版本标题。
 *
 * 本项目的 release body 就是 `CHANGELOG.md` 那一段，而 CHANGELOG 的第一行必然是
 * `## 0.1.0 — 2026-09-21`。弹层把版本号和日期画在标题与胶囊上了，正文里再来一遍
 * 就是「新版本 · 2026-09-21」下面紧跟「0.1.0 — 2026-09-21」，谁也不看第二遍。
 *
 * ⚠️ 只在**真正认出来时才动手**：开头那块得是标题**且提到版本号**。认不出来就原样留着 ——
 * 说明少显示一截比多显示一截糟糕得多。
 *
 * ⚠️ **只掐头，不去尾。** 说明结尾写什么是发版的人自己的事（校验段、致谢、免责声明……），
 * 应用没有立场替他去猜哪一段「不该出现」。想让弹层短一点，就在写更新日志时写短一点 ——
 * 别在这里加规则。
 *
 * 纯函数，所以能在 JVM 单测里钉住（见 `ReleaseNotesTest`）。
 */
fun releaseNotesBlocks(notes: String, version: String): List<MdBlock> {
    val blocks = markdownBlocks(notes)
    if (blocks.isEmpty()) return blocks

    val isVersionHeading = version.isNotBlank() &&
        blocks.first().let { it is MdBlock.Heading && it.plainText().contains(version) }

    return if (isVersionHeading) blocks.drop(1) else blocks
}
