package com.nekotoon.app.data.prefs

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 搜索历史的合并规则。`SettingsStore` 自己没法单测（要 `Context`，本工程没有
 * Robolectric），所以规则全抽在 [mergeSearchHistory] / [removeFromSearchHistory] /
 * [decodeSearchHistory] 上，这里钉的就是它们。
 *
 * 每条用例都对应一个会**静默退化**的行为 —— 不写测试也不会报错，只是用户会发现
 * 「刚搜过的词不见了」或者「历史越来越长」，很难倒查到原因。
 */
class SearchHistoryTest {

    private val json = Json { ignoreUnknownKeys = true }

    /** 默认档的条数。上限那两条用例钉的是「默认档 = 20 条」这条行为。 */
    private val defaultCap = SearchHistoryLimit.DEFAULT.count

    // ---------- 顺序即新旧 ----------

    @Test
    fun `新词插到最前`() {
        assertEquals(listOf("c", "b", "a"), mergeSearchHistory(listOf("b", "a"), "c"))
    }

    @Test
    fun `重复搜索只保留一条并提到最前`() {
        // 点历史胶囊走的就是 search()，会把那个词再记一次 ——
        // 不去重的话越点越长，同一个词在列表里堆成一串。
        assertEquals(listOf("a", "b"), mergeSearchHistory(listOf("b", "a"), "a"))
    }

    @Test
    fun `输出顺序不被重排`() {
        // 防的是「顺手加个 sorted()」—— 一排序历史就退化成字典序，
        // 用户再也找不到刚搜过的那个词。
        val old = listOf("Zzz", "abc", "100", "護士")
        assertEquals(listOf("新词") + old, mergeSearchHistory(old, "新词"))
    }

    // ---------- 上限 ----------

    @Test
    fun `超过上限时丢掉最旧的`() {
        // index 0 最新，所以「词1」是这批里最新的、「词20」是最旧的
        val full = (1..defaultCap).map { "词$it" }
        val merged = mergeSearchHistory(full, "最新的")

        assertEquals(defaultCap, merged.size)
        assertEquals("最新的", merged.first())
        assertEquals("词19", merged.last()) // 最旧的「词20」被挤掉了
        assertEquals(false, merged.contains("词20"))
    }

    @Test
    fun `重复搜索不会把上限撑破`() {
        val full = (1..defaultCap).map { "词$it" }
        assertEquals(defaultCap, mergeSearchHistory(full, "词10").size)
    }

    // ---------- 保留档位 ----------

    @Test
    fun `档位字符串读不回来时落默认档`() {
        // 旧版本没有这个 key（null），或是以后删掉了某一档 —— 两种都不该把历史裁没。
        assertEquals(SearchHistoryLimit.DEFAULT, parseSearchHistoryLimit(null))
        assertEquals(SearchHistoryLimit.DEFAULT, parseSearchHistoryLimit("N99"))
        assertEquals(SearchHistoryLimit.N50, parseSearchHistoryLimit("N50"))
    }

    @Test
    fun `调小档位裁掉的是最早搜过的那些`() {
        // 写成 takeLast 就是把刚搜过的词全删了，这里钉住方向
        val full = (1..50).map { "词$it" } // index 0 最新
        assertEquals((1..20).map { "词$it" }, trimSearchHistory(full, 20))
    }

    @Test
    fun `调大档位不裁`() {
        val full = (1..20).map { "词$it" }
        assertEquals(full, trimSearchHistory(full, 50))
    }

    // ---------- 脏输入 ----------

    @Test
    fun `空串和纯空白不入库`() {
        val old = listOf("護士")
        assertEquals(old, mergeSearchHistory(old, ""))
        assertEquals(old, mergeSearchHistory(old, "   "))
    }

    @Test
    fun `入库前会 trim`() {
        // 输入框里前后带空格再回车是常事，不该因此产生第二条记录
        assertEquals(listOf("護士"), mergeSearchHistory(listOf("護士"), "  護士  "))
    }

    @Test
    fun `删不存在的词是安全的 no-op`() {
        val old = listOf("a", "b")
        assertEquals(old, removeFromSearchHistory(old, "c"))
    }

    @Test
    fun `删除只删指定的那一条`() {
        assertEquals(listOf("a", "c"), removeFromSearchHistory(listOf("a", "b", "c"), "b"))
    }

    // ---------- 落盘格式 ----------

    @Test
    fun `含逗号的关键词不会被拆开`() {
        // ★ 这条测试存在的唯一目的：防止有人把 JSON 换成 `joinToString(",")`
        //（`imgDomains` / `dohEndpoints` 那种做法）。搜索词里带逗号是常态，
        // 拼接再 split 会把一条撕成两条。
        val history = listOf("護士, 制服", "a,b,c", "普通")
        val decoded = decodeSearchHistory(json, encodeSearchHistory(json, history))

        assertEquals(history, decoded)
        assertEquals(3, decoded.size)
    }

    @Test
    fun `编码解码能往返中文和 emoji`() {
        val history = listOf("巨乳", "ネコ", "🐱 猫")
        assertEquals(history, decodeSearchHistory(json, encodeSearchHistory(json, history)))
    }

    @Test
    fun `没存过时返回空列表`() {
        assertEquals(emptyList<String>(), decodeSearchHistory(json, null))
    }

    @Test
    fun `损坏的 JSON 退回空列表而不是崩掉搜索页`() {
        assertEquals(emptyList<String>(), decodeSearchHistory(json, "{不是数组}"))
        assertEquals(emptyList<String>(), decodeSearchHistory(json, ""))
    }
}
