package com.nekotoon.app.ui.theme

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.emptyBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.nekotoon.app.data.prefs.DEFAULT_GLASS_BLUR_DP
import com.nekotoon.app.data.prefs.DEFAULT_GLASS_DISTORTION_DP
import com.nekotoon.app.data.prefs.DEFAULT_GLASS_TRANSLUCENCY
import com.nekotoon.app.data.prefs.GlassHighlight
import kotlin.math.min

/**
 * 液态玻璃的当前配置。由 `NekoToonTheme` 从 DataStore 收好之后经 [LocalGlass] 下发。
 *
 * 默认关。玻璃每帧要做的事是「把源层录进一个离屏 `GraphicsLayer` → 挂 `RenderEffect`
 * （模糊 + AGSL 折射）→ 再叠底色和高光」，代价只应该由主动打开它的用户付。
 *
 * @param translucency 玻璃**体**的浓淡，`0.5` 是恒等点。三个派生量照抄 AVBox 的
 *   `LiquidGlassConfig`。⚠️ 亮度 / 对比那两个系数 AVBox 自己承认是**估的、没有实测依据**
 *   （见 `data/prefs/SettingsStore.kt` 的 `DEFAULT_GLASS_TRANSLUCENCY`）。
 * @param dispersion 边缘色散。默认**关**（AVBox 默认开），理由见 `glassDispersion`。
 * @param highlight 方向性高光的作用范围。默认 [GlassHighlight.LARGE_ONLY]，见那边的说明。
 */
data class GlassConfig(
    val enabled: Boolean,
    val blurDp: Float,
    val distortionDp: Float,
    val translucency: Float,
    val highlight: GlassHighlight,
    val dispersion: Boolean,
) {
    /** 通透度 → 玻璃体的缩放。0 = 两倍浓、1 = 全透明。 */
    val containerAlphaScale: Float get() = 2f - translucency * 2f

    /** 通透度 → 采样内容的亮度补偿：越透越压暗，保住压在玻璃上的文字。 */
    val contentBrightness: Float get() = (0.5f - translucency) * 0.24f

    /** 通透度 → 采样内容的对比度补偿。 */
    val contentContrast: Float get() = 1f + (translucency - 0.5f) * 0.5f

    companion object {
        val Disabled = GlassConfig(
            enabled = false,
            blurDp = DEFAULT_GLASS_BLUR_DP,
            distortionDp = DEFAULT_GLASS_DISTORTION_DP,
            translucency = DEFAULT_GLASS_TRANSLUCENCY,
            highlight = GlassHighlight.LARGE_ONLY,
            dispersion = false,
        )
    }
}

/**
 * 玻璃配置。**用可追踪的 local，不用 `staticCompositionLocalOf`。**
 *
 * 静态 local 的变更是靠「provider 的内容整块重新执行」传下去的，而子组合
 * （pager 页、Lazy 列表项、`SubcomposeLayout`）不会跟着被重新执行 —— 表现就是
 * 「在主题页拖玻璃滑杆，底栏变了，首页里的按钮 / 标签还是旧样子，要等刷新」。
 * 可追踪的 local 按读取点逐个失效，与 `MaterialTheme.colorScheme` 同一套机制，
 * 子组合里的读者一样收得到。
 */
val LocalGlass = compositionLocalOf { GlassConfig.Disabled }

/**
 * [LocalGlass] 的绘制期视图。
 *
 * 玻璃真正读参数是在**绘制**里（`effects` / `onDrawSurface` 这些 lambda），而组合期
 * 捕获的值要等元素 `update()` 才会换新。库里只有 `DrawBackdropNode` 保留着
 * `shouldAutoInvalidate`（绘制期读状态只失效绘制，不重组），所以这里再下发一层
 * `State`：`NekoToonTheme` 每次组合把它写成当前值，绘制 lambda 一律读 `.value`。
 * 参数一变就失效绘制，不依赖上层再走一遍重组 —— 与体色 / 染层同一条理由。
 */
val LocalGlassState = staticCompositionLocalOf<State<GlassConfig>> {
    mutableStateOf(GlassConfig.Disabled)
}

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
 * 所以：**短边 ≥ 参照尺寸 → 原样用 AVBox 的数字**（那几处已经认可了），更小的面把边饰等比缩小。
 *
 * `Shadow` 的 `offset` 由 `radius` 派生（库里默认就是这么写的），所以只缩 `radius` 就够；
 * `InnerShadow` 传了显式的下缘 `offset`，它得跟着 `radius` 一起缩 —— `offset` 决定月牙的最大厚度。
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
 * 折射的衰减深度占位移量的比例。照抄 AVBox。
 *
 * `lens()` 的第一个参数是**衰减深度**、第二个才是**位移量**，传同一个值会让变形铺满整个
 * 控件（30dp 在 64dp 高的底栏上占 47%），只剩「整体糊」、读不出透镜环。所以只缩前者。
 */
private const val GLASS_REFRACTION_DEPTH_RATIO = 0.4f

/**
 * 方向性高光的强度与光源角度。照抄 AVBox —— 它称这一层是「立体感的主来源」。
 *
 * `-90` 是**正上方受光**（亮上缘、下缘无暗线）；库的默认 45 是「右下受光」。
 */
private const val GLASS_AMBIENT_INTENSITY = 0.55f
private const val GLASS_LIGHT_ANGLE = -90f

/** 文件级实例 —— `highlight()` 每次绘制都会求值，别在它里面新建。 */
private val GlassAmbientStyle = HighlightStyle.Ambient(
    intensity = GLASS_AMBIENT_INTENSITY,
    angle = GLASS_LIGHT_ANGLE,
)

/**
 * 浅色下小件的高光边：混合模式从 `Plus` 换成 `SrcOver`，颜色从白 50% 提到纯白。
 *
 * ⚠️ `Plus` 是和**画布上已有的像素**相加。滚动容器触底拉伸时，系统把内容录进一个
 * 透明底的离屏层再整体画回来，相加的对象从「页面底色」变成了「透明」，结果不同 ——
 * 真机诊断：Plus 色块平时看不见、只在拉伸时出现。`SrcOver` 与画布底无关，两条路径一致。
 *
 * ⚠️ 颜色必须同时提到纯白：浅色下这圈边能看见，靠的是白 50% `Plus` 把近白的体色**加爆到纯白**。
 * 只换混合模式、保留 50% 的话，`SrcOver` 只把体色往白推一半，那圈边就没了（踩过）。
 * 纯白 `SrcOver` 在受光处同样到顶，与原来的观感对得上。
 *
 * 深色下有 `glassSolidBorder` 那圈描边兜底，保留原样。
 */
private val GlassLightRimStyle = HighlightStyle.Default(
    color = Color.White,
    blendMode = BlendMode.SrcOver,
)

/** 方向性高光。亮上缘、下缘无暗线。 */
private fun AmbientHighlight(width: Dp) = Highlight.Ambient.copy(
    width = width,
    blurRadius = width / 2f,
    style = GlassAmbientStyle,
)

/**
 * 内阴影（「体积带」）的厚度与不透明度。照抄 AVBox。
 *
 * ⚠️ **这一档不要再往上调**。AVBox 的实机记录：黑度到 12% 时用户报「下半部分有很明显的
 * 偏色阴影」，根因是「黑压在半透明玻璃底上，玻璃自身的色相被压出来」，它降到这一档才修好。
 * 本项目比 AVBox 还多一层 [GLASS_TINT_ALPHA] 的染色，玻璃底本来带色，同一个黑度在这里
 * 更容易把底色带出来。
 */
private const val GLASS_THICKNESS_DP = 4f
private const val GLASS_THICKNESS_ALPHA = 0.3f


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
 * 四层合成顺序与参数照抄 `AVBox/.../components/GlassTopBar.kt` 的 `glassSurface`，不自己调：
 * 体色 `surfaceBright @45%`、外阴影 8dp 黑 8%/16%、内阴影 [GLASS_THICKNESS_DP]dp 翻下缘
 * `alpha` [GLASS_THICKNESS_ALPHA]、折射衰减深度取位移量的 [GLASS_REFRACTION_DEPTH_RATIO] 倍
 * 且开 `depthEffect`。**但有三处是按本项目的面调的，别「统一」回去**：
 *
 * - 短边小于 [GlassEdgeReference] 时边饰等比缩小（理由见那边）。
 * - 体色允许调用方换成强调色容器（见 [bodyColor]）。
 * - 方向性高光（[GlassAmbientStyle]）**只给有源层**，小件继续用 `Highlight.Default`（理由见
 *   `highlight` 参数处）。
 *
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
 * ## ⚠️ 浅色小件的高光边不用 `Plus`
 *
 * 触底拉伸时光圈消失的病因是混合模式，见 [GlassLightRimStyle]。不是子图层、不是模糊、
 * 不是裁剪（三样都在真机上逐一排除过）。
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
    val glassState = LocalGlassState.current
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
    // 真正的病因是高光边的 `Plus` 混合，见 [GlassLightRimStyle]。
    return this
        .drawBackdrop(
        backdrop = source,
        shape = { shape },
        // ## 空源层（玻璃壳）只跑 `blur()`
        //
        // 三条效果里只有它是**必须**的，另两条在这个档上都是错的：
        //
        // - **`colorControls()` 不能跑**：给源层加饱和在空源层上毫无意义，更关键的是它会先设上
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
            // 参数在绘制/失效重算时读快照，见 [LocalGlassState]。
            val config = glassState.value
            val blurPx = config.blurDp.dp.toPx()
            if (source.isCoordinatesDependent) {
                // 通透度那两个补偿量在恒等点（0.5）时是 `0f / 1f`，也就是 `vibrancy()` 的
                // 同一个矩阵 —— 所以这一支只负责把「越透越压暗采样内容」接上。
                colorControls(
                    brightness = config.contentBrightness,
                    contrast = config.contentContrast,
                    saturation = 1.5f,
                )
                blur(blurPx)
                if (supportsLens) {
                    val distortionPx = config.distortionDp.dp.toPx()
                    val refraction = min(distortionPx, size.minDimension / 2f)
                    // 只缩衰减深度。⚠️ 这会让 `lens()` 少减一截 `padding`（它做
                    // `padding -= refractionHeight`），源层绘制范围比改前大一圈
                    // （20 - 12 = 8dp）。有源层这一圈画的是同一份模糊内容、且被形状裁掉，
                    // 观感无差、边缘反而更干净 —— 与空源层那个「凭空多出绘制范围」的坑不同。
                    lens(
                        refraction * GLASS_REFRACTION_DEPTH_RATIO,
                        refraction,
                        depthEffect = true,
                        chromaticAberration = config.dispersion,
                    )
                }
            } else {
                blur(blurPx)
            }
        },
        highlight = {
            // 三档的取舍见 `GlassHighlight` —— 方向光那套数字是按 ≥48dp 的面调的，
            // 32dp 的玻璃壳上环宽 `0.5dp × edge` 之后只剩约 1px、受光段又只占环上约 1/4 周，
            // 方向在那里读不出来，只会比别处亮一点。判据与 `edgeScale` 同源。
            val directional = when (glassState.value.highlight) {
                GlassHighlight.SYMMETRIC -> false
                GlassHighlight.LARGE_ONLY -> source.isCoordinatesDependent
            }
            // 换 style 会一并换 `blendMode`（Default 是 `Plus`、Ambient 是 `SrcOver`），照搬 AVBox。
            if (directional) {
                AmbientHighlight(highlightWidth)
            } else {
                Highlight.Default.copy(
                    width = highlightWidth,
                    blurRadius = highlightWidth / 2f,
                    style = if (isLightTheme) GlassLightRimStyle else HighlightStyle.Default,
                )
            }
        },
        shadow = {
            Shadow(
                radius = 8.dp * edge,
                color = Color.Black.copy(if (isLightTheme) 0.08f else 0.16f),
            )
        },
        innerShadow = {
            InnerShadow(
                radius = GLASS_THICKNESS_DP.dp * edge,
                // 暗带翻到下缘。库里 `offset` 默认 = `+radius`，而 `InnerShadowNode` 是
                // 「填满形状 → translate(offset) → Clear 挖掉」，月牙落在平移的**反方向** ——
                // 默认值把暗带放在上缘，与本项目那条向下投的外阴影方向相反。
                // `offset` 跟 `radius` 一起缩：它决定月牙的最大厚度，绝对 4dp 在 32dp 面上
                // 占掉 1/8 高（64dp 面上只占 6%），会变成「上半部分整体发灰」。
                offset = DpOffset(0.dp, -GLASS_THICKNESS_DP.dp * edge),
                // `alpha` 是乘在 `color`（默认仅 `Black@0.15f`）之上的图层不透明度 ——
                // 原来的 0.1 实际只有 1.5% 黑，等于没画。
                alpha = GLASS_THICKNESS_ALPHA,
            )
        },
        // 体色铺一遍，再把配色的强调色淡淡叠一层 —— 换「配色风格」时玻璃才跟着走。
        // 两层都乘 `containerAlphaScale`：通透度调的是**体色**的浓淡，而染色本来就是体色的
        // 一部分（见 `GLASS_TINT_ALPHA`）。只缩前者的话，拉到 1 会剩一片 10% 的色斑 ——
        // 那不叫全透明。
        // 取 `.value`（绘制期快照读）而不是闭包里的值，见 `bodyState` 的说明。
        onDrawSurface = {
            // 通透度同样按绘制期快照读 —— 滑杆一变就重绘。
            val scale = glassState.value.containerAlphaScale
            drawRect(bodyState.value.copy(alpha = GLASS_BODY_ALPHA * scale))
            drawRect(tintState.value.copy(alpha = tintState.value.alpha * scale))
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
