package com.nekotoon.app.ui.reader

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import com.nekotoon.app.ui.theme.Sizes

/**
 * 压在页图上的文字与图标：**白填充 + 深描边**，无底。
 *
 * ## 为什么必须描边
 *
 * 页图的底色不可控 —— 漫画多是白页，也有整页黑或大片网点。任何单一颜色都会在某类页上糊掉：
 * 白字糊在白页上，深字糊在暗页上。描边把字形的**边界**钉住，底色怎么变都读得出 ——
 * 就是视频播放器字幕那一套。
 *
 * 走固定黑白而不是主题色，同 `AlbumCover` 叠加物那一条：它压的是图片，明暗主题下应当一致。
 *
 * ## 图标为什么不用同样的办法
 *
 * `TextStyle.drawStyle` 只对**文字**有效，`Icon` 没有对应的入口。这里用四向偏移各画一遍
 * 当作描边 —— 电池这类轴对齐的矩形轮廓，四个方向足够盖住全部边缘。
 */
private val OVERLAY_FILL = Color.White
private val OVERLAY_OUTLINE = Color.Black.copy(alpha = 0.7f)

/** 描边宽度。取 `Sizes.Stroke`(1dp) —— 与浮起面那一圈描边同一个口径。 */
private val outlineWidth get() = Sizes.Stroke

/** 描边层与填充层**度量必须完全一致**，否则两层会错位 —— 所以两份样式只差颜色与 drawStyle。 */
@Composable
internal fun OutlinedText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
    /** 填充层的透明度。默认实心；要「淡」就压低它 —— **别去动描边**，那是可读性的来源。 */
    fillAlpha: Float = 1f,
) {
    val strokeWidth = with(LocalDensity.current) { outlineWidth.toPx() }
    Box(modifier) {
        Text(
            text = text,
            style = style.copy(
                color = OVERLAY_OUTLINE,
                drawStyle = Stroke(
                    width = strokeWidth,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            ),
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = text,
            style = style.copy(color = OVERLAY_FILL.copy(alpha = fillAlpha)),
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 带描边的图标。
 *
 * @param rotation 顺时针角度。用于**没有横排素材**的图标 —— 见 [BATTERY_ROTATION]。
 */
@Composable
internal fun OutlinedIcon(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    rotation: Float = 0f,
) {
    val halo = with(LocalDensity.current) { outlineWidth.toPx() }
    val haloOffsets = remember(halo) {
        listOf(
            Offset(-halo, 0f),
            Offset(halo, 0f),
            Offset(0f, -halo),
            Offset(0f, halo),
        )
    }

    Box(modifier.rotate(rotation)) {
        haloOffsets.forEach { shift ->
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = OVERLAY_OUTLINE,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = shift.x
                        translationY = shift.y
                    },
            )
        }
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = OVERLAY_FILL,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/**
 * 电池图标顺时针转 90°。
 *
 * ⚠️ Material 图标库（`material-icons-extended` 1.7.8）里的电池**全是竖排的**
 * （`BatteryFull` / `Battery0Bar`..`Battery6Bar` 都实测过，正极在顶），没有横排素材。
 * 转 90° 之后正极朝右，就是系统状态栏那个样子。
 */
internal const val BATTERY_ROTATION = 90f
