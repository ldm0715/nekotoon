package com.wnacgreader.app.ui.common

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage

/** 封面槽位的三种状态。 */
private enum class CoverState { LOADING, LOADED, FAILED }

/**
 * 作品封面。**所有封面的唯一入口**。
 *
 * 之所以要包这一个组件，是因为封面牵扯到工作场合模式的三条分支，
 * 之前 `AlbumGrid` 和 `DownloadTab` 各写了一遍，任何一处写漏都会在
 * 安全模式泄露原图。收在一处之后，"用 [AlbumCover] 就自动合规"。
 *
 * 三条分支：
 * - [com.wnacgreader.app.data.prefs.WorkMode.NO_IMAGES] → 只画 `#id`，
 *   **不发任何请求**。刻意用文字而不是灰块，好跟"加载失败"区分开。
 * - [com.wnacgreader.app.data.prefs.WorkMode.MOSAIC] → 交给 [workSafeImageModel]，
 *   解码到 24px 再放大。注意原图字节仍会走网络并进 Coil 磁盘缓存。
 * - [com.wnacgreader.app.data.prefs.WorkMode.OFF] → 原图。
 *
 * ## 占位不是「一片灰」
 *
 * 底色是 [MaterialTheme.colorScheme.outlineVariant]，**不能改**：
 * `surfaceVariant` 在本主题里被让给了卡片色（浅色下是白），拿它当占位会看不见。
 *
 * 「避免一片灰方块」的正解是**往上面加内容**，分三态：
 * - 加载中 → 慢慢明灭的图片图标（读作"正在加载"）
 * - 加载失败 → 破图图标（读作"坏了"，和加载中一眼分得开）
 * - 成功 → 图片盖住一切
 *
 * ⚠️ [coverUrl] 必须是**换过域名的** URL（见 `coverUrl(...)`）——
 * 原始域名 `*.wnacg.download` 是 NXDOMAIN，直接用会全部加载失败。
 *
 * @param iconSize 占位图标的边长。100+dp 的网格卡片用默认值，
 *   56dp 的下载缩略图要调小。
 */
@Composable
fun AlbumCover(
    coverUrl: String?,
    albumId: Long,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    iconSize: Dp = 32.dp,
) {
    val mode = LocalWorkMode.current
    // coverUrl 变了就是另一张图，状态必须重置
    var state by remember(coverUrl) { mutableStateOf(CoverState.LOADING) }

    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.outlineVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (imagesSuppressed(mode)) {
            Text(
                text = "#$albumId",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            if (state != CoverState.LOADED) {
                PlaceholderIcon(
                    imageVector = when (state) {
                        CoverState.FAILED -> Icons.Outlined.BrokenImage
                        else -> Icons.Outlined.Image
                    },
                    size = iconSize,
                    // 只有加载中才明灭；失败是终态，继续闪会让人以为还在重试
                    pulsing = state == CoverState.LOADING,
                )
            }
            AsyncImage(
                // 工作场合模式决定原图 / 马赛克；NO_IMAGES 上面已经拦掉了
                model = workSafeImageModel(coverUrl),
                contentDescription = null,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize(),
                onSuccess = { state = CoverState.LOADED },
                onError = { state = CoverState.FAILED },
            )
        }
    }
}

@Composable
private fun PlaceholderIcon(
    imageVector: ImageVector,
    size: Dp,
    pulsing: Boolean,
) {
    val tint = MaterialTheme.colorScheme.onSurfaceVariant

    // ⚠️ rememberInfiniteTransition 要无条件调用路径一致 —— 这里靠 if/else 分成两条分支，
    // 是安全的：`pulsing` 在同一个组合位置上不会反复横跳（加载中 → 成功 后图标整个消失）。
    val alpha = if (pulsing) {
        val transition = rememberInfiniteTransition(label = "cover-placeholder")
        val animated by transition.animateFloat(
            initialValue = 0.2f,
            targetValue = 0.5f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "cover-placeholder-alpha",
        )
        animated
    } else {
        0.4f
    }

    Icon(
        imageVector = imageVector,
        contentDescription = null,
        tint = tint.copy(alpha = alpha),
        modifier = Modifier.size(size),
    )
}
