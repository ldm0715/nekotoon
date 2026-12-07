package com.nekotoon.app.ui.reader

import com.nekotoon.app.data.api.dto.MtrBox
import com.nekotoon.app.data.api.dto.MtrPageData
import com.nekotoon.app.data.prefs.MtrConfig
import com.nekotoon.app.data.prefs.MtrLang
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/** 排版完成后的单个气泡（全部采用与官方一致的逻辑 dp 坐标，原点为图片显示区左上角）。 */
data class LaidOutBubble(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
    val vertical: Boolean,
    val fontSize: Float,
    val lines: List<String>,
    val textColorHex: String,
)

/** 图片在容器内按 `ContentScale.Fit` 落位后的实际渲染区域（dp 坐标）。 */
data class FittedImageRect(
    val offsetX: Float,
    val offsetY: Float,
    val width: Float,
    val height: Float,
)

/** 竖排单个字形的微调动作（对齐官方 `Vertical` 组件）。 */
enum class VerticalCharTransform {
    NONE,
    ROTATE_90,
    SHIFT_PUNCT,
}

/** 对齐官方 `APP_METRIC` 与 `layoutBox` 的纯 Kotlin 排版计算。 */
object MtrLayout {

    const val LINE_HEIGHT_RATIO = 1.2f
    const val VERTICAL_ADVANCE_RATIO = 1.04f
    const val HORIZONTAL_ADVANCE_RATIO = 1.0f
    const val BUBBLE_PADDING = 2f
    const val BUBBLE_EXPAND_PAD = 6f
    const val MIN_FONT_SIZE = 6f
    const val BASE_MAX_FONT_SIZE = 40f

    private const val MAX_LINES_SEARCH = 12
    private const val GAIN_THRESHOLD = 1.04f
    private const val PHRASE_PREFER_RATIO = 0.85f

    private const val KINSOKU = "，。、！？；：」』）…～〜—－♥♡★☆♪,.!?;:)"
    private const val ROTATE_CHARS = "～〜~—－-…‥「」『』（）()《》〈〉【】ー"
    private const val SHIFT_CHARS = "、。，．,."

    /** 计算 `ContentScale.Fit` 在容器 `(containerW, containerH)` 内的居中落位。 */
    fun fitRect(
        containerW: Float,
        containerH: Float,
        natW: Int,
        natH: Int,
    ): FittedImageRect? {
        if (containerW <= 0f || containerH <= 0f || natW <= 0 || natH <= 0) return null
        val scale = min(containerW / natW.toFloat(), containerH / natH.toFloat())
        val rw = natW * scale
        val rh = natH * scale
        return FittedImageRect(
            offsetX = (containerW - rw) / 2f,
            offsetY = (containerH - rh) / 2f,
            width = rw,
            height = rh,
        )
    }

    /** 排版整页的全部有效气泡。 */
    fun layoutPage(
        page: MtrPageData,
        rw: Float,
        rh: Float,
        config: MtrConfig,
    ): List<LaidOutBubble> {
        if (rw <= 0f || rh <= 0f || page.boxes.isEmpty()) return emptyList()
        return page.boxes.mapNotNull { box -> layoutBox(box, rw, rh, config) }
    }

    /** 排版单个气泡（全部参数与官方 `layoutBox` + 外扩逻辑一致）。 */
    fun layoutBox(
        box: MtrBox,
        rw: Float,
        rh: Float,
        config: MtrConfig,
    ): LaidOutBubble? {
        if (box.skip) return null
        val text = selectText(box, config.lang).trim()
        if (text.isEmpty()) return null

        val w0 = box.w * rw
        val h0 = box.h * rh
        if (w0 <= 1f || h0 <= 1f) return null
        val px = box.x * rw
        val py = box.y * rh

        val availW = max(1f, w0 - BUBBLE_PADDING * 2f)
        val availH = max(1f, h0 - BUBBLE_PADDING * 2f)
        val v = box.v
        val mainAxis = if (v) availH else availW
        val crossAxis = if (v) availW else availH
        val adv = if (v) VERTICAL_ADVANCE_RATIO else HORIZONTAL_ADVANCE_RATIO
        val lh = LINE_HEIGHT_RATIO

        val totalLen = codePointCount(text)
        val phrases = selectPhrases(box, config.lang)
        val tokens = selectTokens(box, config.lang).ifEmpty { splitCodePoints(text) }

        val phrasePack = if (phrases.isNotEmpty()) {
            bestPack(phrases, totalLen, mainAxis, crossAxis, adv, lh, strict = true)
        } else {
            null
        }
        val tokenPack = bestPack(tokens, totalLen, mainAxis, crossAxis, adv, lh, strict = false)
            ?: PackResult(listOf(text), MIN_FONT_SIZE)

        val chosen = if (phrasePack != null && phrasePack.fs >= tokenPack.fs * PHRASE_PREFER_RATIO) {
            phrasePack
        } else {
            tokenPack
        }

        val scale = config.scale.coerceIn(MtrConfig.MIN_SCALE, MtrConfig.MAX_SCALE)
        val scaledFs = chosen.fs * if (scale < 1f) scale else 1f
        val fs = max(MIN_FONT_SIZE, min(scaledFs, BASE_MAX_FONT_SIZE * scale))

        val maxColChars = chosen.lines.maxOf { codePointCount(it) }
        val mainPx = maxColChars * fs * adv
        val crossPx = chosen.lines.size * fs * lh

        val needW = min(rw, max(w0, (if (v) crossPx else mainPx) + BUBBLE_EXPAND_PAD))
        val needH = min(rh, max(h0, (if (v) mainPx else crossPx) + BUBBLE_EXPAND_PAD))

        val left = if (needW > w0) {
            (px + w0 / 2f - needW / 2f).coerceIn(0f, max(0f, rw - needW))
        } else {
            px.coerceIn(0f, max(0f, rw - w0))
        }
        val top = if (needH > h0) {
            (py + h0 / 2f - needH / 2f).coerceIn(0f, max(0f, rh - needH))
        } else {
            py.coerceIn(0f, max(0f, rh - h0))
        }

        return LaidOutBubble(
            left = left,
            top = top,
            width = needW,
            height = needH,
            vertical = v,
            fontSize = fs,
            lines = chosen.lines,
            textColorHex = box.c.trim(),
        )
    }

    /** 竖排单字变换分类。 */
    fun verticalTransformOf(glyph: String): VerticalCharTransform {
        if (glyph.length != 1) return VerticalCharTransform.NONE
        val ch = glyph[0]
        return when {
            ROTATE_CHARS.indexOf(ch) >= 0 -> VerticalCharTransform.ROTATE_90
            SHIFT_CHARS.indexOf(ch) >= 0 -> VerticalCharTransform.SHIFT_PUNCT
            else -> VerticalCharTransform.NONE
        }
    }

    /** 解析气泡自定义色值（支持 `#RGB` / `#RRGGBB` / `#AARRGGBB`）；非法回落默认深灰 `#111111`。 */
    fun parseTextColorArgb(hex: String): Int {
        val trimmed = hex.trim()
        if (!trimmed.startsWith("#")) return DEFAULT_TEXT_ARGB
        val raw = trimmed.substring(1)
        val parsed = when (raw.length) {
            3 -> {
                val r = raw[0].digitToIntOrNull(16)
                val g = raw[1].digitToIntOrNull(16)
                val b = raw[2].digitToIntOrNull(16)
                if (r != null && g != null && b != null) {
                    (0xFF shl 24) or ((r * 17) shl 16) or ((g * 17) shl 8) or (b * 17)
                } else {
                    null
                }
            }
            6 -> raw.toLongOrNull(16)?.let { (0xFF000000L or it).toInt() }
            8 -> raw.toLongOrNull(16)?.toInt()
            else -> null
        }
        return parsed ?: DEFAULT_TEXT_ARGB
    }

    const val DEFAULT_TEXT_ARGB = 0xFF111111.toInt()

    /** 按 Unicode code point 切分为单字列表（不拆代理对）。 */
    fun splitCodePoints(text: String): List<String> {
        val result = ArrayList<String>(text.length)
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val step = Character.charCount(cp)
            result.add(text.substring(i, i + step))
            i += step
        }
        return result
    }

    internal data class PackResult(val lines: List<String>, val fs: Float)

    internal fun bestPack(
        items: List<String>,
        totalLen: Int,
        mainAxis: Float,
        crossAxis: Float,
        adv: Float,
        lh: Float,
        strict: Boolean,
    ): PackResult? {
        val maxN = min(MAX_LINES_SEARCH, max(1, totalLen))
        var best: PackResult? = null
        for (n in 1..maxN) {
            var lo = max(1, ceil(totalLen.toDouble() / n).toInt())
            var hi = max(lo, totalLen)
            var found: List<String>? = null
            while (lo <= hi) {
                val mid = (lo + hi) ushr 1
                val lines = pack(items, mid, strict)
                if (lines != null && lines.size <= n) {
                    found = lines
                    hi = mid - 1
                } else {
                    lo = mid + 1
                }
            }
            if (found != null && found.isNotEmpty()) {
                val maxL = found.maxOf { codePointCount(it) }.coerceAtLeast(1)
                val fs = min(mainAxis / (maxL * adv), crossAxis / (found.size * lh))
                if (best == null || fs > best.fs * GAIN_THRESHOLD) {
                    best = PackResult(found, fs)
                }
            }
        }
        return best
    }

    internal fun pack(items: List<String>, cap: Int, strict: Boolean): List<String>? {
        if (cap <= 0) return null
        val lines = ArrayList<String>()
        val cur = StringBuilder()
        var curLen = 0

        for (raw in items) {
            if (raw.isEmpty()) continue
            val itemLen = codePointCount(raw)
            if (itemLen <= cap) {
                if (curLen > 0 && curLen + itemLen > cap) {
                    lines.add(cur.toString())
                    cur.setLength(0)
                    curLen = 0
                }
                cur.append(raw)
                curLen += itemLen
            } else {
                if (strict) return null
                if (curLen > 0) {
                    lines.add(cur.toString())
                    cur.setLength(0)
                    curLen = 0
                }
                val glyphs = splitCodePoints(raw)
                var pos = 0
                while (pos < glyphs.size) {
                    var end = min(pos + cap, glyphs.size)
                    // 行首禁则：下一行首位落到标点上时把切点左移，至少留 1 字
                    while (end < glyphs.size && end - pos > 1 && isKinsoku(glyphs[end])) {
                        end -= 1
                    }
                    lines.add(glyphs.subList(pos, end).joinToString(""))
                    pos = end
                }
            }
        }
        if (curLen > 0) lines.add(cur.toString())
        return lines
    }

    private fun isKinsoku(glyph: String): Boolean =
        glyph.length == 1 && KINSOKU.indexOf(glyph[0]) >= 0

    private fun codePointCount(s: String): Int = s.codePointCount(0, s.length)

    private fun selectText(box: MtrBox, lang: MtrLang): String =
        if (lang == MtrLang.SC) box.zs.ifBlank { box.zh } else box.zh.ifBlank { box.zs }

    private fun selectPhrases(box: MtrBox, lang: MtrLang): List<String> =
        if (lang == MtrLang.SC) box.ps.ifEmpty { box.pt } else box.pt.ifEmpty { box.ps }

    private fun selectTokens(box: MtrBox, lang: MtrLang): List<String> =
        if (lang == MtrLang.SC) box.tks.ifEmpty { box.tk } else box.tk.ifEmpty { box.tks }
}
