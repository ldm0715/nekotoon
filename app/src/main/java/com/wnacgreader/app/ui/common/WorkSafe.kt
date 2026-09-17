package com.wnacgreader.app.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.size.Scale
import com.wnacgreader.app.data.prefs.WorkMode

/**
 * 当前工作场合模式。由 `AppNavHost` 从 DataStore 读取后提供。
 *
 * 默认值是 [WorkMode.MOSAIC]（安全那一侧）—— 万一哪处忘了提供，
 * 宁可糊掉也不要先亮原图。
 */
val LocalWorkMode = compositionLocalOf { WorkMode.MOSAIC }

/**
 * 当前可用的图片域名（**有序**，用户固定的排第一）。由 `AppNavHost` 提供。
 *
 * 提供给阅读器的**域名降级链**用：一页图加载失败时按这个顺序换域名重试，
 * 而不是盯着一个域名死等。用 CompositionLocal 是因为它要穿透
 * ReaderScreen → VerticalReader/HorizontalReader → ZoomablePage → PageImage 四层，
 * 逐层传参纯属噪声。
 */
val LocalImgDomains = compositionLocalOf { emptyList<String>() }

/**
 * 图片马赛克模式下解码到的像素上限。
 *
 * 24px 长边放大到几百 dp 显示，**信息是真的被销毁了**，不是高斯模糊那种
 * 「抹一层但形状和色块还在」—— 后者对漫画这种高对比线稿往往还是能看出内容。
 */
private const val MOSAIC_PIXELS = 24

/**
 * 按当前工作模式构造 Coil 的 model。
 *
 * - [WorkMode.OFF] → 直接把 model 交给 Coil，按显示尺寸解码
 * - [WorkMode.MOSAIC] → 强制解码到 [MOSAIC_PIXELS]，再由 Compose 放大，形成马赛克
 * - [WorkMode.NO_IMAGES] → 返回 `null`，**不发起任何请求**
 *
 * [data] 是 `Any?` 而不是 `String?`：离线阅读时喂进来的是本地 `File`。
 * 现有的 `String` 调用点不受影响。
 *
 * ⚠️ 注意 [WorkMode.MOSAIC] **不阻止下载** —— 原图字节仍会走网络并写进
 * Coil 的磁盘缓存，只是不按原样渲染。要完全不落地只能用 [WorkMode.NO_IMAGES]。
 */
@Composable
fun workSafeImageModel(data: Any?): Any? {
    if (data == null) return null
    val mode = LocalWorkMode.current
    if (mode == WorkMode.NO_IMAGES) return null
    if (mode == WorkMode.OFF) return data

    val context = LocalPlatformContext.current
    return ImageRequest.Builder(context)
        .data(data)
        // 长边压到 24px；Scale.FIT 保持比例，不会被裁成方块
        .size(MOSAIC_PIXELS, MOSAIC_PIXELS)
        .scale(Scale.FIT)
        .build()
}

/**
 * 标题脱敏。
 *
 * 这类作品的**标题本身就是最露骨的部分**，只糊图不糊标题等于没做 ——
 * 一行大字卡在封面下面，比图还显眼。
 *
 * 保留 id，因为测试时你需要知道这是哪一本；id 本身不含任何敏感信息。
 */
fun maskedTitle(title: String, albumId: Long, mode: WorkMode): String =
    if (mode == WorkMode.OFF || albumId <= 0L) title else "作品 #$albumId"

/** 只按模式判断要不要出图，给阅读器这类需要占位的地方用。 */
fun imagesSuppressed(mode: WorkMode): Boolean = mode == WorkMode.NO_IMAGES
