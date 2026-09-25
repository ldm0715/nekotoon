package com.nekotoon.app.ui.theme

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.emptyBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.nekotoon.app.data.prefs.DEFAULT_GLASS_BLUR_DP
import com.nekotoon.app.data.prefs.DEFAULT_GLASS_DISTORTION_DP
import kotlin.math.min

/**
 * 液态玻璃的当前配置。由 `NekoToonTheme` 从 DataStore 收好之后经 [LocalGlass] 下发。
 *
 * 默认关。玻璃每帧要做的事是「把源层录进一个离屏 `GraphicsLayer` → 挂 `RenderEffect`
 * （模糊 + AGSL 折射）→ 再叠底色和高光」，代价只应该由主动打开它的用户付。
 */
data class GlassConfig(
    val enabled: Boolean,
    val blurDp: Float,
    val distortionDp: Float,
) {
    companion object {
        val Disabled = GlassConfig(
            enabled = false,
            blurDp = DEFAULT_GLASS_BLUR_DP,
            distortionDp = DEFAULT_GLASS_DISTORTION_DP,
        )
    }
}

val LocalGlass = staticCompositionLocalOf { GlassConfig.Disabled }

/** 玻璃此刻是否真的会画：开关开着，且设备有 `RenderEffect`（Android 12 / API 31）。 */
@Composable
fun glassActive(): Boolean =
    LocalGlass.current.enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/**
 * 当前配色是不是浅色的。**从配色自己判断**，不用 `isSystemInDarkTheme()` ——
 * 那读的是**系统**的深浅色，而本 App 有自己的「主题模式」（跟随系统 / 始终浅色 / 始终暗色）。
 * 两者不一致时（用户在设置里把 App 钉成深色、系统还是浅色）会取错档。
 * 页面底在浅色下是 tone 95、深色下是 tone 6（见 `remapNeutrals`），阈值取中间即可。
 */
@Composable
internal fun isLightScheme(): Boolean =
    MaterialTheme.colorScheme.background.luminance() > 0.5f

/**
 * 交给 `Surface` 的底色：玻璃开着时必须是 `Transparent`。
 *
 * ## 为什么不能顺着 `Surface` 画底
 *
 * `Surface` 把它的 `background` 挂在**调用方传进去的 `modifier` 之内侧**，而
 * `appGlass` 是外侧的那个。绘制顺序是外→内，所以 `Surface` 的底色会画在**玻璃之上** ——
 * 玻璃那层 45% 底色与高光边会被一块不透明色整个盖住，看起来跟没开一样。
 *
 * 用法：`color = glassSolidColor(MaterialTheme.colorScheme.cardContainer)`。
 */
@Composable
fun glassSolidColor(solid: Color): Color = if (glassActive()) Color.Transparent else solid

/**
 * 交给 `Surface` 的描边：玻璃开着时一般要撤掉（玻璃的分界来自高光边与外阴影），
 * **但深色主题下必须留着**。
 *
 * ## 为什么深色下不能撤
 *
 * 玻璃那两条分界线在深色下**同时失效**：
 *
 * - 高光边是白 50% 的 `Plus` 叠加，而 `HighlightModifier` 的
 *   `strokeWidth = ceil(width.toPx()) * 2` 会把它量化成约 2px、再被 `clipOutline`
 *   裁掉外半边 —— 实际只剩约 1px。浅色下够用（还有外阴影），深色下就太弱。
 * - 外阴影是**黑**的（8% / 16%），压在深色页面上完全看不见。
 *
 * 两条都没了，深色下的玻璃面与页面底就读不出分界（表现就是「样式丢了」）。
 * 所以那一档留着原本那圈 `outlineVariant`。
 *
 * 用法：`border = glassSolidBorder(BorderStroke(Sizes.Stroke, ...))`。
 */
@Composable
fun glassSolidBorder(border: BorderStroke?): BorderStroke? =
    if (glassActive() && isLightScheme()) null else border

/**
 * 玻璃边饰的参照尺寸 —— **48dp，也就是下载页浮起舱那几枚圆钮的直径**（`Sizes.TouchTarget`）。
 *
 * ## 为什么按尺寸缩放
 *
 * 高光边 / 外阴影 / 内阴影在参照实现（AVBox）里是**绝对尺寸**（0.5dp / 8dp / 4dp），
 * 而那是按 48dp 以上的面调的。同样的绝对值套到 32dp 的工具条图标键上，
 * 边饰占短边的比例翻了 1.5 倍 —— 读出来就不是「玻璃的边」，而是**两个同心圆**
 * （高光边是描在轮廓上的一圈，内阴影是贴边往里一圈；面小到一定程度时它们各自成环）。
 *
 * 所以：**短边 ≥ 参照尺寸 → 原样用 AVBox 的数字**（那几处已经认可了），
 * 更小的面把边饰等比缩小。`Shadow` / `InnerShadow` 的 `offset` 默认都由 `radius` 派生，
 * 所以只缩 `radius` 就够了。
 */
private val GlassEdgeReference = Sizes.TouchTarget

/** 边饰的缩放系数。下限 0.5 免得太小的件完全看不出边；参照尺寸及以上恒为 1。 */
private fun edgeScale(minDimension: Dp): Float =
    (minDimension / GlassEdgeReference).coerceIn(0.5f, 1f)

/**
 * 玻璃**体**的不透明度。
 *
 * 体永远是半透明的 —— 不透明的那一档叫实心，不叫玻璃。AVBox 用的就是 0.45。
 */
private const val GLASS_BODY_ALPHA = 0.45f

/**
 * 玻璃底色里那层「配色」的强度。
 *
 * ## 为什么需要它
 *
 * 体色一般是**中性族**的槽位（`cardContainer` / `surfaceBright`），而 `remapNeutrals`
 * 把整个中性族钉在彩度 6 上 —— 于是换「配色风格」时玻璃纹丝不动，成了整套 UI 里
 * 唯一不带配色的面。项目里同一个坑有过先例，见 `SettingsValueBadge` 的 KDoc。
 *
 * ## 为什么用 `surfaceTint` 而不是容器色
 *
 * `surfaceTint` 就是配色的强调色（= `primary`），而且它**不是**底栏那块
 * 「选中 tab」指示器用的 `secondaryContainer` —— 否则两者同色，选中态会看不出来。
 * 用它的本义也正好是「给表面染色」（项目禁止的是 `tonalElevation` 暗中染它，不是禁它本身）。
 *
 * ⚠️ 这是整个实现里**唯一没有参照出处**的数字：AVBox 的玻璃底色是纯中性的。
 * 调它只影响玻璃的「配色味道」浓淡，不动别的。
 */
private const val GLASS_TINT_ALPHA = 0.10f


/**
 * 把一个面画成玻璃。**全 App 唯一的玻璃入口** —— 不要在任何页面里直接调 `drawBackdrop`。
 *
 * ## 三种落法
 *
 * - **有源层**（传 [backdrop]）：真模糊。玻璃底下必须真的压着会滚动的内容，否则没意义 ——
 *   源层由外层节点录（`Modifier.layerBackdrop(backdrop, band)`），只录玻璃所在的那一条带。
 * - **没源层**（[backdrop] 传 `null`）：浮在已经处理过的内容之上的小件走这条。
 * - **开关关着 / Android 12 以下**：原样退回落实心（[bodyColor] 不透明的那一档），
 *   也就是改造前的观感。
 *
 * ## 对齐 AVBox 的部分
 *
 * 四层合成顺序与参数（体色 `surfaceBright @45%`、`Highlight.Default`、外阴影 8dp
 * 黑 8%/16%、内阴影 4dp alpha 0.1）照抄 `AVBox/.../components/GlassTopBar.kt` 的
 * `glassSurface`，不自己调 —— 但**短边小于 [GlassEdgeReference] 时边饰等比缩小**
 * （理由见那边），体色也允许调用方换成强调色容器（见 [bodyColor]）。
 * 折射半径夹在短边的一半以内，否则 shader 会在边缘采到形状外面。
 *
 * ⚠️ **API 门槛**：模糊要 31、折射（AGSL）要 33。本项目 minSdk 26 —— 低于门槛时整块退成实心，
 * 不留「糊了一半」的中间态。
 *
 * ⚠️ **别把这个修饰符挂在 M3 的「可点击 `Surface`」上**（`Surface(onClick)`、`FilterChip`
 * 这类）：它们内部会插一个 `minimumInteractiveComponentSize()`，而它把
 * `max(内容, 48dp)` **报给上层** —— 玻璃在它之外量到 48dp、它自己的底色在它之内量到真实
 * 尺寸，短边小于 48dp 的面上会画出两个同心圆。见 `IconButtonSurface` / `FilterChipButton`。
 *
 * ⚠️ 这是「全项目零阴影」的**唯一例外**：玻璃自带外阴影与内阴影，
 * 见 `.claude/rules/ui-design.md`。
 *
 * ## ⚠️ 已知缺陷：滚动容器里的玻璃件在过滚动时丢边饰
 *
 * 滑到顶 / 底继续滑时，高光边 / 外阴影 / 内阴影会一起消失（玻璃的**体**还在）、停下才回来。
 * 病因是 Android 12+ 的下拉拉伸把滚动容器的内容录进一个 `RenderNode`，这次录制会
 * **丢掉玻璃里所有靠子图层画的部分**，而三条边饰各自录在一个私有 `GraphicsLayer` 里
 * （`libs/backdrop` 的三个节点）。
 *
 * **别再往「容器是哪个」和「图层复用」上查** —— 换滚动容器、给玻璃叠图层、
 * `CompositingStrategy.Offscreen` 拍平，三样都试过，全无效（拍平还会多一层糊底）。
 * 完整结论与唯一没试过的方向见 `.claude/rules/ui-design.md` §二。
 *
 * @param bodyColor 玻璃的**体色**。开关关着时它就是不透明的底；开着时压到
 *   [GLASS_BODY_ALPHA] 当玻璃的体。默认档是各处的抬升面（`cardContainer`）；
 *   传 `secondaryContainer` 这类**强调色容器**就得到「选中态的玻璃」——
 *   体色带配色，而高光边 / 内阴影 / 模糊全部照旧（筛选胶囊选中后就是这么画的）。
 * @param minDimension 这个面的短边。**只有小于 [GlassEdgeReference] 的面需要传**
 *   （如 32dp 的图标键）—— 不传就按 48dp 算，边饰用 AVBox 的原始数字。
 */
@Composable
fun Modifier.appGlass(
    shape: Shape,
    bodyColor: Color,
    backdrop: Backdrop? = null,
    minDimension: Dp = GlassEdgeReference,
): Modifier {
    if (!glassActive()) {
        return clip(shape).background(bodyColor)
    }
    val config = LocalGlass.current
    val density = LocalDensity.current
    val blurPx = with(density) { config.blurDp.dp.toPx() }
    val distortionPx = with(density) { config.distortionDp.dp.toPx() }
    val supportsLens = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    // 见 `isLightScheme` 的说明：不读系统、读配色自己。
    val isLightTheme = isLightScheme()
    val tintColor = MaterialTheme.colorScheme.surfaceTint.copy(alpha = GLASS_TINT_ALPHA)

    val edge = edgeScale(minDimension)
    val highlightWidth = 0.5.dp * edge

    // 源层。玻璃壳（调用方没给源层）落到 `emptyBackdrop()`。
    val source = backdrop ?: emptyBackdrop()

    // ⚠️ **这两个颜色必须在绘制期按快照状态读**（`rememberUpdatedState(...).value`），
    // 不能只用闭包捕获。
    //
    // 库里的四个节点只有 `DrawBackdropNode` 没有关掉 `shouldAutoInvalidate`（默认 true），
    // 也就是说**绘制期读状态是 Compose 保证的失效路径**：值一变，只失效**绘制**（不重组）。
    // 只捕获值的话，换了配色以后没有任何东西保证这一层会被重绘 —— 表现就是
    // 「玻璃还是旧色，点一下（涟漪触发了重绘）才变」。这是玻璃跟着配色走的唯一可靠办法。
    val bodyState = rememberUpdatedState(bodyColor)
    val tintState = rememberUpdatedState(tintColor)

    // ⚠️ 这里原来还有一句 `.graphicsLayer()`，`1b9e275` 加的，理由是「滚动时 Compose 平移的是
    // 已缓存的图层，三条边饰不在被复用的那一层里」。**那个理由是错的，已于 2026-09-25 删除。**
    // 真正的病因见函数 KDoc 的「已知缺陷」一节。
    return this
        .drawBackdrop(
        backdrop = source,
        shape = { shape },
        // ## 空源层（玻璃壳）只跑 `blur()`
        //
        // 三条效果里只有它是**必须**的，另两条在这个档上都是错的：
        //
        // - **`vibrancy()` 不能跑**：给源层加饱和在空源层上毫无意义，更关键的是它会先设上
        //   一个 `renderEffect`，于是紧接着的 `blur()` 会走
        //   `if (edgeTreatment != Clamp || renderEffect != null)` 那一支，把 **`padding`
        //   撑成模糊半径（默认 20dp）**。而 `padding` 决定源层被放大到「节点 + 2×padding」
        //   再整体画出来（见 `drawBackdropLayer`）—— 凭空多出一圈绘制范围。
        // - **`lens()` 不能跑**：折射是折射底下的内容，空源层没得可折；它还会再改一次 `padding`。
        // - **`blur()` 必须留着**：`updateEffects()` 是每次设一个新的 `RenderEffect`，
        //   而 `DrawBackdropNode` 自己的 `update()` 只在**尺寸变化**时重跑 effects ——
        //   所以换主题时玻璃能不能及时重绘，靠的就是这个新的 `RenderEffect`。
        //   少了它，玻璃要等下一次点击才变色（已经踩过两次）。
        effects = {
            if (source.isCoordinatesDependent) {
                vibrancy()
                blur(blurPx)
                if (supportsLens) {
                    val refraction = min(distortionPx, size.minDimension / 2f)
                    lens(refraction, refraction)
                }
            } else {
                blur(blurPx)
            }
        },
        highlight = {
            Highlight.Default.copy(width = highlightWidth, blurRadius = highlightWidth / 2f)
        },
        shadow = {
            Shadow(
                radius = 8.dp * edge,
                color = Color.Black.copy(if (isLightTheme) 0.08f else 0.16f),
            )
        },
        innerShadow = { InnerShadow(radius = 4.dp * edge, alpha = 0.1f) },
        // 体色铺一遍，再把配色的强调色淡淡叠一层 —— 换「配色风格」时玻璃才跟着走。
        // 取 `.value`（绘制期快照读）而不是闭包里的值，见 `bodyState` 的说明。
        onDrawSurface = {
            drawRect(bodyState.value.copy(alpha = GLASS_BODY_ALPHA))
            drawRect(tintState.value)
        },
    )
}

/**
 * 玻璃源层要比玻璃本身高出的一条余量。
 *
 * 用途是**给模糊留采样的边**：模糊半径最大 40dp、折射最大 30dp，源层只录玻璃那一格的话，
 * 边缘会采到形状外面，玻璃四边会出现一圈透明的硬边。照抄 AVBox 的 `GLASS_BACKDROP_BAND_MARGIN_DP`。
 */
val GlassBackdropBandMargin = 64.dp
