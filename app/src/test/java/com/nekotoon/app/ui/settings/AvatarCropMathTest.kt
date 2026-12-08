package com.nekotoon.app.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class AvatarCropMathTest {

    @Test
    fun baseCropScaleCoversShorterEdge() {
        // 横图 1000x500 放进 200px 裁剪框，按短边 500 放大到 200 -> 0.4
        assertEquals(0.4f, baseCropScale(1000, 500, 200f), 1e-5f)
        // 竖图 400x800 放进 200px 裁剪框，按短边 400 缩放到 200 -> 0.5
        assertEquals(0.5f, baseCropScale(400, 800, 200f), 1e-5f)
    }

    @Test
    fun centerCropWithoutPanOrZoomMatchesCenterSquare() {
        val landscape = computeSourceCropRect(
            imgWidth = 1000,
            imgHeight = 500,
            cropSizePx = 200f,
            scale = 1f,
            offsetX = 0f,
            offsetY = 0f,
        )
        assertEquals(CropRect(left = 250, top = 0, size = 500), landscape)

        val portrait = computeSourceCropRect(
            imgWidth = 600,
            imgHeight = 1000,
            cropSizePx = 300f,
            scale = 1f,
            offsetX = 0f,
            offsetY = 0f,
        )
        assertEquals(CropRect(left = 0, top = 200, size = 600), portrait)
    }

    @Test
    fun panClampsToImageEdgesWithoutBlackBorders() {
        // 1000x500，scale=1 时 drawW=400, drawH=200，最大横向位移 = (400-200)/2 = 100，纵向 = 0
        val (rx, ry) = clampCropOffset(
            offsetX = 999f,
            offsetY = 999f,
            imgWidth = 1000,
            imgHeight = 500,
            cropSizePx = 200f,
            scale = 1f,
        )
        assertEquals(100f, rx, 1e-4f)
        assertEquals(0f, ry, 1e-4f)

        // 图片向右拖到最极限（offsetX = +100）时，裁剪框落在原图最左侧 [0, 500)
        val leftEdge = computeSourceCropRect(
            imgWidth = 1000,
            imgHeight = 500,
            cropSizePx = 200f,
            scale = 1f,
            offsetX = 999f,
            offsetY = 0f,
        )
        assertEquals(CropRect(left = 0, top = 0, size = 500), leftEdge)

        // 图片向左拖到最极限（offsetX = -100）时，裁剪框落在原图最右侧 [500, 1000)
        val rightEdge = computeSourceCropRect(
            imgWidth = 1000,
            imgHeight = 500,
            cropSizePx = 200f,
            scale = 1f,
            offsetX = -999f,
            offsetY = 0f,
        )
        assertEquals(CropRect(left = 500, top = 0, size = 500), rightEdge)
    }

    @Test
    fun zoomReducesSourceCropSquareProportionally() {
        // 1000x1000 方图放大 2 倍并居中 -> 裁中心 500x500（[250, 750)）
        val zoomed = computeSourceCropRect(
            imgWidth = 1000,
            imgHeight = 1000,
            cropSizePx = 300f,
            scale = 2f,
            offsetX = 0f,
            offsetY = 0f,
        )
        assertEquals(CropRect(left = 250, top = 250, size = 500), zoomed)
    }
}
