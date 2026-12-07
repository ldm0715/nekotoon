package com.nekotoon.app.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** AI 翻译 / AI 上色的界面语义色（用于详情页、章节列表等非压图区域）。 */
data class AiColors(
    val translate: Color,
    val translateBg: Color,
    val color: Color,
    val colorBg: Color,
)

internal val LightAiColors = AiColors(
    translate = AiTranslateLight,
    translateBg = AiTranslateBgLight,
    color = AiColorLight,
    colorBg = AiColorBgLight,
)

internal val DarkAiColors = AiColors(
    translate = AiTranslateDark,
    translateBg = AiTranslateBgDark,
    color = AiColorDark,
    colorBg = AiColorBgDark,
)

val LocalAiColors = staticCompositionLocalOf { LightAiColors }
