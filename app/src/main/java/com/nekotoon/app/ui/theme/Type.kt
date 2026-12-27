package com.nekotoon.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.nekotoon.app.R

private val Base = Typography()

/** NekoToon Serif 的可变字重范围为 550 到 850。 */
private fun serif(weight: FontWeight, axis: Int) = Font(
    R.font.nekotoon_serif,
    weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(axis)),
)

private val NekoToonSerif = FontFamily(
    serif(FontWeight.Normal, 630),
    serif(FontWeight.Medium, 700),
    serif(FontWeight.SemiBold, 775),
    serif(FontWeight.Bold, 850),
)

/** 全局基础字号与行高。页面统一通过 MaterialTheme.typography 取用。 */
object FontSizes {
    val DisplayTitle = 28.sp
    val DisplayTitleLine = 36.sp

    val PageTitle = 20.sp
    val PageTitleLine = 28.sp

    val CardTitle = 16.sp
    val CardTitleLine = 22.sp

    val SectionTitle = 15.sp
    val SectionTitleLine = 21.sp

    val TabLabel = 13.sp
    val TabLabelLine = 18.sp

    val BodyLarge = 15.sp
    val BodyLargeLine = 22.sp

    val BodyMedium = 13.5.sp
    val BodyMediumLine = 19.sp

    val BodySmall = 12.sp
    val BodySmallLine = 16.sp

    val ButtonLabel = 13.5.sp
    val ButtonLabelLine = 18.sp

    val PillLabel = 11.5.sp
    val PillLabelLine = 15.sp

    val BadgeLabel = 10.sp
    val BadgeLabelLine = 14.sp
}

private fun TextStyle.cjk(family: FontFamily?) = copy(
    letterSpacing = 0.sp,
    fontFamily = family,
)

private fun appTypography(family: FontFamily?) = Typography(
    displayLarge = Base.displayLarge.cjk(family),
    displayMedium = Base.displayMedium.cjk(family),
    displaySmall = Base.displaySmall.cjk(family),

    headlineLarge = Base.headlineLarge.cjk(family),
    headlineMedium = TextStyle(
        fontSize = FontSizes.DisplayTitle,
        lineHeight = FontSizes.DisplayTitleLine,
        fontWeight = FontWeight.Bold,
        fontFamily = family,
    ),
    headlineSmall = TextStyle(
        fontSize = FontSizes.PageTitle,
        lineHeight = FontSizes.PageTitleLine,
        fontWeight = FontWeight.SemiBold,
        fontFamily = family,
    ),

    titleLarge = TextStyle(
        fontSize = FontSizes.CardTitle,
        lineHeight = FontSizes.CardTitleLine,
        fontWeight = FontWeight.SemiBold,
        fontFamily = family,
    ),
    titleMedium = TextStyle(
        fontSize = FontSizes.SectionTitle,
        lineHeight = FontSizes.SectionTitleLine,
        fontWeight = FontWeight.SemiBold,
        fontFamily = family,
    ),
    titleSmall = TextStyle(
        fontSize = FontSizes.TabLabel,
        lineHeight = FontSizes.TabLabelLine,
        fontWeight = FontWeight.Medium,
        fontFamily = family,
    ),

    bodyLarge = TextStyle(
        fontSize = FontSizes.BodyLarge,
        lineHeight = FontSizes.BodyLargeLine,
        fontFamily = family,
    ),
    bodyMedium = TextStyle(
        fontSize = FontSizes.BodyMedium,
        lineHeight = FontSizes.BodyMediumLine,
        fontFamily = family,
    ),
    bodySmall = TextStyle(
        fontSize = FontSizes.BodySmall,
        lineHeight = FontSizes.BodySmallLine,
        fontFamily = family,
    ),

    labelLarge = TextStyle(
        fontSize = FontSizes.ButtonLabel,
        lineHeight = FontSizes.ButtonLabelLine,
        fontWeight = FontWeight.Medium,
        fontFamily = family,
    ),
    labelMedium = TextStyle(
        fontSize = FontSizes.PillLabel,
        lineHeight = FontSizes.PillLabelLine,
        fontWeight = FontWeight.Medium,
        fontFamily = family,
    ),
    labelSmall = TextStyle(
        fontSize = FontSizes.BadgeLabel,
        lineHeight = FontSizes.BadgeLabelLine,
        fontWeight = FontWeight.Medium,
        fontFamily = family,
    ),
)

/** 默认使用内置 NekoToon Serif。 */
val AppTypography = appTypography(NekoToonSerif)

/** 跟随系统字体那一套。设置里关掉「应用内置字体」时用。 */
val SystemTypography = appTypography(null)
