package com.nekotoon.app.data.prefs

import kotlinx.serialization.Serializable

/** AI 翻译显示语言（对齐官方 `mtr_cfg.lang`）。 */
enum class MtrLang(val wire: String, val label: String) {
    TW("tw", "繁体"),
    SC("sc", "简体"),
}

/** AI 翻译字体（对齐官方 `mtr_cfg.font`）。 */
enum class MtrFont(val wire: String, val label: String) {
    SYS("sys", "系统"),
    SERIF("serif", "明体"),
    ROUND("round", "圆体"),
}

/** AI 翻译气泡底色（对齐官方 `mtr_cfg.bg`）。 */
enum class MtrBg(val wire: String, val label: String) {
    SOLID("solid", "白底"),
    HALF("half", "半透明"),
}

/**
 * AI 翻译持久化配置（对齐官方 `mtr_cfg`）。
 * 全部五项随用户调整立刻落盘，阅读所有作品共用。
 */
@Serializable
data class MtrConfig(
    /** 是否显示译文叠加层（默认开启）。 */
    val on: Boolean = true,
    /** 默认简体（本应用为简体中文界面，可随时切换繁体）。 */
    val lang: MtrLang = MtrLang.SC,
    val font: MtrFont = MtrFont.SYS,
    val bg: MtrBg = MtrBg.SOLID,
    /** 字级倍率，范围 [MIN_SCALE]..[MAX_SCALE]。 */
    val scale: Float = DEFAULT_SCALE,
) {
    val isDefault: Boolean
        get() = on &&
            lang == MtrLang.SC &&
            font == MtrFont.SYS &&
            bg == MtrBg.SOLID &&
            scale == DEFAULT_SCALE

    /** 对应官方 `fontKey(cfg)`：系统字返回空串，其余返回字体文件名键。 */
    fun fontKey(): String = when (font) {
        MtrFont.SYS -> ""
        MtrFont.ROUND -> "round"
        MtrFont.SERIF -> if (lang == MtrLang.SC) "serif-sc" else "serif-tc"
    }

    fun clamped(): MtrConfig = copy(scale = scale.coerceIn(MIN_SCALE, MAX_SCALE))

    companion object {
        const val DEFAULT_SCALE = 1f
        const val MIN_SCALE = 0.6f
        const val MAX_SCALE = 1.6f
        /** 线性 10% 步进，避免乘法累积出现 99% 这类浮点偏差。 */
        const val SCALE_STEP = 0.1f

        fun stepScale(current: Float, deltaSteps: Int): Float {
            val pct = kotlin.math.round(current * 10f).toInt() + deltaSteps
            return (pct / 10f).coerceIn(MIN_SCALE, MAX_SCALE)
        }
    }
}

/**
 * AI 上色持久化配置（对齐官方 `mcolor_cfg`）。
 * 仅落盘开关（默认关闭看原图），档位 `style` 属于单本会话态，不落盘。
 */
@Serializable
data class McolorConfig(
    val on: Boolean = false,
)
