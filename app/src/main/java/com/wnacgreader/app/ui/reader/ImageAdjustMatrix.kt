package com.wnacgreader.app.ui.reader

import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import com.wnacgreader.app.data.prefs.ImageAdjust

/**
 * [ImageAdjust] → 一条 4×5 颜色矩阵。
 *
 * ## 合成顺序：先饱和度/灰度，再对比度与亮度
 *
 * 1. **灰度 = 把饱和度压到 0**。灰度 50% 等价于「饱和度 × 0.5」，
 *    所以两项合成一个标量就够了，不需要两条矩阵相乘：
 *    `sat = saturation × (1 - grayscale)`。`setToSaturation(0)` 出来的就是
 *    标准亮度权重（0.213 / 0.715 / 0.072）的灰度矩阵。
 * 2. **对比度绕中灰 128 缩放 + 亮度加性偏移**，合在同一个偏移列里：
 *    `out = (in - 128) × c + 128 + b` ⟹ 缩放 c、偏移 `128(1-c) + b`。
 *
 * ## 为什么不直接用 `ColorMatrix.timesAssign`
 *
 * 它的结合顺序看代码不直观（偏移列是「加上去」而不是「乘进去」），
 * 排错时很难判断到底是顺序错了还是公式错了。这里直接改对角线、直接写偏移列 ——
 * 因为 `setToSaturation` 产出的矩阵**每行和为 1**，「饱和度矩阵 × 各通道同标量缩放」
 * 就等于「把前三行的 RGB 系数整体乘上那个标量」，偏移列不吃饱和度的影响。
 *
 * 推导见 `ImageAdjustMatrixTest`（默认值必须得到严格单位矩阵）。
 */
fun ImageAdjust.toColorMatrix(): ColorMatrix {
    val saturationWithGrayscale = (saturation * (1f - grayscale)).coerceIn(0f, 2f)
    val matrix = ColorMatrix().apply { setToSaturation(saturationWithGrayscale) }

    val offset = 128f * (1f - contrast) + brightness * 255f
    for (row in 0..2) {
        for (column in 0..3) {
            matrix[row, column] = matrix[row, column] * contrast
        }
        matrix[row, 4] = offset
    }
    return matrix
}

/**
 * 喂给页图的图片 composable 的 `colorFilter` 参数的那一个。
 *
 * ⚠️ 调用方必须 `remember(adjust) { ... }` —— 每帧新建一个
 * `ColorMatrixColorFilter` 会让 Coil 认为绘制参数变了而重复失效重绘。
 */
fun ImageAdjust.toColorFilter(): ColorFilter = ColorFilter.colorMatrix(toColorMatrix())
