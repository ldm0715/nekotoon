package com.wnacgreader.app.data.download

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * `TreeStore` 的**唯一**能进 JVM 单测的部分。
 *
 * ⚠️ 别的都不测（没有 Robolectric，也不打算引）：那些逻辑要么是已经测过的纯函数
 * （`DownloadStorePureTest`），要么是 `DocumentsContract` 的直译 —— 后者只有真机能验。
 * 补一堆 mock 出来的 `ContentResolver` 只会给出**假信心**：它证明不了
 * `ExternalStorageProvider` 撞名时会静默改名，而那只在本轮最贵的那个坑上。
 */
class TreePathLabelTest {

    @Test
    fun `内部存储的路径把 primary 换成人话`() {
        assertEquals("内部存储 / Documents / wnacg", treePathLabel("primary:Documents/wnacg"))
    }

    @Test
    fun `只有一层目录也不多出分隔符`() {
        assertEquals("内部存储 / wnacg", treePathLabel("primary:wnacg"))
    }

    @Test
    fun `没选到具体目录时只剩卷名`() {
        assertEquals("内部存储", treePathLabel("primary:"))
    }

    @Test
    fun `SD 卡只能显示卷的 UUID`() {
        // ⚠️ 要拿卷的显示名得再查一次 root 文档（1 IPC）——
        // 为一个副标题不值，所以这里如实显示 UUID，不假装知道它叫什么。
        assertEquals("1234-5678 / Comic", treePathLabel("1234-5678:Comic"))
    }

    @Test
    fun `多余的斜杠不会产出空段`() {
        assertEquals("内部存储 / a / b", treePathLabel("primary:/a//b/"))
    }
}
