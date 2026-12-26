package com.nekotoon.app.ui.common

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.vector.ImageVector
import coil3.PlatformContext
import coil3.compose.LocalPlatformContext
import coil3.decode.BitmapFactoryDecoder
import coil3.request.ImageRequest
import coil3.size.Scale
import coil3.size.Size
import com.nekotoon.app.data.net.ImageHostMapper
import com.nekotoon.app.data.prefs.WorkMode
import com.nekotoon.app.data.repo.McolorImage

/**
 * 当前工作场合模式。由 `AppNavHost` 从 DataStore 读取后提供。
 *
 * 默认值是 [WorkMode.MOSAIC]（安全那一侧）—— 万一哪处忘了提供，
 * 宁可糊掉也不要先亮原图。
 */
val LocalWorkMode = compositionLocalOf { WorkMode.MOSAIC }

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
 * - [WorkMode.OFF] → 按显示尺寸解码
 * - [WorkMode.MOSAIC] → 强制解码到 [MOSAIC_PIXELS]，再由 Compose 放大，形成马赛克
 * - [WorkMode.NO_IMAGES] → 返回 `null`，**不发起任何请求**
 *
 * [data] 是 `Any?` 而不是 `String?`：离线阅读时喂进来的是本地 `File`。
 *
 * ## 为什么 OFF 档也要构造 ImageRequest
 *
 * 以前 OFF 档直接 `return data`，让 Coil 自己去建请求 —— 那样就没有位置挂
 * [ImageRequest.Builder.diskCacheKey]。而**磁盘缓存的 key 必须由我们指定**：
 * 默认 key 是整个 URL，含易变域名与 `verify` 签名（6 小时轮换），
 * 等于每 6 小时把缓存全作废一次。见 [ImageHostMapper.cacheKey]。
 */
@Composable
fun workSafeImageModel(data: Any?): Any? {
    if (data == null) return null
    val mode = LocalWorkMode.current
    if (mode == WorkMode.NO_IMAGES) return null

    val context = LocalPlatformContext.current

    // ⚠️ **必须 `remember`。**
    //
    // 这个函数是在**组合期**求值的（它就是喂给 Coil 那个图片组件的 `model` 实参），
    // 而它所在的那个 item 在加载状态变化、图片淡入、滚动复用时**反复重组**。
    // 不加 `remember` 就是每次重组都走一遍 `ImageHostMapper.cacheKey`——
    // 里面是两次正则匹配，乘上可见项数、乘上重组次数，全是主线程开销。
    //
    // ⚠️ 别把这条写成「不 remember 会让 Coil 反复重发请求」——**不会**。
    // Coil 按请求对象的相等性判断要不要重开，而它是实现了 `equals`/`hashCode` 的
    // （`javap -p coil3.request.ImageRequest` 里能看到）。这里省下来的纯粹是主线程的
    // 分配与正则，不是网络。
    return remember(data, mode, context) { buildWorkSafeRequest(context, data, mode) }
}

/**
 * [workSafeImageModel] 的**非组合版**内核，两个调用方必须共用它：
 *
 * - `workSafeImageModel` —— 真正显示时的请求；
 * - 阅读器的**下一页预热**（`VerticalReader`）—— 提前把后两页解码进内存缓存。
 *
 * 预热能不能命中，取决于两边构造出的请求是否**等价**：Coil 的内存缓存按
 * `(data, size, extras)` 找条目，[size] 给 `null` 时让 Coil 自己按组件测量尺寸解析，
 * 预热时则必须由调用方显式传入**与显示尺寸一致**的值 —— 对不上就白预热。
 *
 * @return `null` = 该模式下不出图（[WorkMode.NO_IMAGES]）或没有数据，调用方直接跳过。
 */
fun buildWorkSafeRequest(
    context: PlatformContext,
    data: Any?,
    mode: WorkMode,
    size: Size? = null,
): ImageRequest? {
    if (data == null || mode == WorkMode.NO_IMAGES) return null

    val color = data as? McolorImage
    val builder = ImageRequest.Builder(context).data(color?.url ?: data)
    if (color != null) builder.diskCacheKey(color.cacheKey)

    // 只有远程 URL 需要稳定 key：本地 `File` 没有域名/签名问题，
    // 且给它一个拼出来的 key 反而可能和远程那条撞上。
    if (data is String) builder.diskCacheKey(ImageHostMapper.cacheKey(data))

    // ⚠️ **这一段不能省**：它把两种模式的内存缓存条目**明确分开**。
    //
    // 不加的话，「原图 → 马赛克」切过去之后封面**纹丝不动** —— 请求本身是对的
    // （实测日志里是新请求、带 `size=24×24 scale=FIT`），但 Coil 的内存缓存
    // 按 `(data, size)` 找条目，命中上一张按显示尺寸解码的位图就直接拿来画了，
    // 新的小图压根没被解出来。
    //
    // 注意这和「不要设 `memoryCacheKey`」**不冲突**：那条说的是别**取代**默认 key
    // （取代了两种模式就会共用一条），`Extras` 是**追加**在默认 key 后面的。
    builder.memoryCacheKeyExtras(buildMap {
        put("workMode", mode.name)
        if (color != null) put("mcolor", color.cacheKey)
    })

    if (mode == WorkMode.MOSAIC) {
        // 长边压到 24px；Scale.FIT 保持比例，不会被裁成方块
        builder.size(MOSAIC_PIXELS, MOSAIC_PIXELS).scale(Scale.FIT)

        // ⚠️ **马赛克档禁用动图解码器**，让 GIF / 动态 WebP 只出静态首帧。
        //
        // `decoderFactory` 是把它 `addFirst` 进这条请求的解码器链，只改优先级、
        // 不影响别的解码器，所以只作用在马赛克这一档。
        //
        // 两个理由：24px 的马赛克本来就读不出内容，动起来只会额外暴露「这是一张动图」；
        // 而且动图每出一帧都要重新解一次、再 invalidate 一次，是纯开销。
        // `BitmapFactoryDecoder` 对多帧格式取第一帧，正好是这里要的。
        builder.decoderFactory(BitmapFactoryDecoder.Factory())
    } else if (size != null) {
        // OFF 档且调用方给了尺寸（预热路径）：按显示尺寸解码。
        // 显示路径不传，让 Coil 按组件约束自己解析（两者解析出的尺寸必须一致，见上）。
        builder.size(size)
    }
    return builder.build()
}

// ⚠️ **只设 `diskCacheKey`，不设 `memoryCacheKey`。**
//
// Coil 的内存缓存存的是**按尺寸解码后的位图**，而同一张图在两种模式下的解码尺寸不同
// （马赛克 24px / 正常显示尺寸）。指定了 `memoryCacheKey` 就等于让两者共用一条内存条目，
// 结果是把 24px 的马赛克位图当成正常图放大渲染。
//
// 磁盘缓存存的是**原始编码字节**，与解码尺寸无关，所以指定磁盘 key 是安全的 ——
// 这也正是官方那套 `(子域名, 路径)` 标识想表达的东西。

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

/**
 * 简介这类**自由文本**在隐蔽模式下整块不出现。
 *
 * 为什么不复用 [maskedTitle]：标题遮成「作品 #id」还留下了一个可用信息（知道是哪一本），
 * 简介遮完就只剩一句废话，不如整块收起。
 *
 * 而它常常就是标题原文 —— 不收起等于标题白遮。这正是
 * [maskedTitle] 那段 KDoc 说的「只糊图不糊标题等于没做」的同一件事，
 * 只是漏在了旁边的正文里。
 */
fun freeTextSuppressed(mode: WorkMode): Boolean = mode != WorkMode.OFF

/** 只按模式判断要不要出图，给阅读器这类需要占位的地方用。 */
fun imagesSuppressed(mode: WorkMode): Boolean = mode == WorkMode.NO_IMAGES

// ---------- 显示级别的呈现 ----------
//
// 「名称 / 图标 / 下一档」三件事放一起，因为它们是同一档的三个侧面。
// ⚠️ 名称**只有这一份** —— 设置页的取值与首页那枚快捷切换键都读它。

/** 显示级别的名称。 */
val WorkMode.label: String
    get() = when (this) {
        WorkMode.OFF -> "正常"
        WorkMode.MOSAIC -> "马赛克"
        WorkMode.NO_IMAGES -> "不出图"
    }

/**
 * 首页那枚快捷切换键显示的图标 —— **画的是当前档，不是点下去会变的那一档**。
 *
 * 两个状态时才画「点下去会变成什么」（照 `ListToolbar` 的视图切换键）；这里有三档，
 * 用户推不出循环顺序，画目标档等于让他猜，所以改成画当前档、动作写进 `contentDescription`。
 *
 * 三枚图标要**一眼分得开**，所以没有全用眼睛那一族：正常是睁眼、不出图是划掉的眼，
 * 马赛克单独用模糊点阵 —— 它是三段里唯一「看得见但看不清」的一档，
 * 再画一只眼睛会被读成「另一种看不见」。
 */
val WorkMode.icon: ImageVector
    get() = when (this) {
        WorkMode.OFF -> Icons.Filled.Visibility
        WorkMode.MOSAIC -> Icons.Filled.BlurOn
        WorkMode.NO_IMAGES -> Icons.Filled.VisibilityOff
    }

/** 点一下切到的下一档。顺序即枚举声明顺序：正常 → 马赛克 → 不出图 → 正常。 */
fun WorkMode.next(): WorkMode = WorkMode.entries[(ordinal + 1) % WorkMode.entries.size]
