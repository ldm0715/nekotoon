package com.wnacgreader.app.data.prefs

import kotlinx.serialization.Serializable

/**
 * 阅读器的**画面调节**。四项都是全局的（所有作品共用一套），和 [ReaderMode] / 高速模式同级。
 *
 * 之所以做成一个整体而不是四个 key：
 * 「重置」要能一次回到原样，而默认值必须得到**严格单位矩阵** ——
 * 没打开过这个面板的用户，画面一个像素都不该变。见 `ImageAdjust.toColorMatrix()`。
 *
 * ⚠️ 官方 App **没有**这套滤镜（核对过它的 i18n 键：只有阅读模式、翻页方向、
 * 自动滚动速度、音量键翻页，没有亮度/饱和度之类的条目）。所以这里的取值区间是
 * 本项目自定的，没有可对齐的外部规格。
 */
@Serializable
data class ImageAdjust(
    /** 灰度化比例。0 = 不灰，1 = 完全黑白。 */
    val grayscale: Float = GRAYSCALE_DEFAULT,
    /** 饱和度。1 = 原样，0 = 去色，2 = 浓艳。 */
    val saturation: Float = SATURATION_DEFAULT,
    /** 亮度，加性偏移。-0.5 = 压暗一半，0.5 = 提亮一半。 */
    val brightness: Float = BRIGHTNESS_DEFAULT,
    /** 对比度，绕中灰 128 缩放。1 = 原样。 */
    val contrast: Float = CONTRAST_DEFAULT,
) {
    /** 四项都在默认值上 = 不施加任何滤镜。 */
    val isDefault: Boolean
        get() = grayscale == GRAYSCALE_DEFAULT &&
            saturation == SATURATION_DEFAULT &&
            brightness == BRIGHTNESS_DEFAULT &&
            contrast == CONTRAST_DEFAULT

    companion object {
        const val GRAYSCALE_DEFAULT = 0f
        const val SATURATION_DEFAULT = 1f
        const val BRIGHTNESS_DEFAULT = 0f
        const val CONTRAST_DEFAULT = 1f

        val GRAYSCALE_RANGE = 0f..1f
        const val SATURATION_MIN = 0f
        const val SATURATION_MAX = 2f
        val BRIGHTNESS_RANGE = -0.5f..0.5f
        val CONTRAST_RANGE = 0.5f..2f
    }
}
