package com.nekotoon.app.ui.theme

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nekotoon.app.data.prefs.UiStyle

/**
 * 圆角尺度。**收紧过一轮** —— 之前 `extraSmall` 和 `small` 都是 12dp、
 * 卡片 20dp，chip / 按钮 / 输入框 / 卡片全挤在 12–20dp 这一小段里，
 * 所有东西看起来都是同一个圆润度的胶囊，界面没有结构层次。
 *
 * 现在按**元素尺寸**拉开：越小越方（标签 6dp），越大越圆（弹层 20dp）。
 *
 * ⚠️ 「简洁」档换**两样**：曲率换成连续曲率，档位也比 Material 大一档
 * （卡 12→20、分组卡 28→22、弹层 20→30、封面 8→18、小矩形 6→10）。
 * 数值取自 NeriPlayer 的 `CleanTheme.kt` / `NeriDesign.kt`，不是自己拍的。
 */
object AppShapes {

    /**
     * [Chip] 的圆角值，**单独开一个 `Dp`**。
     *
     * `RoundedCornerShape` 本身没法插值，而标签形变要逐帧把圆角从「胶囊」算到这一档
     * （见 `EntryMorph.TagFlight`）—— 那边需要的是数值不是形状，所以这里留一份单一来源。
     */
    internal val ChipCorner = 6.dp
    /**
     * 小圆角底（6dp）。**只给「一块带底色的矩形」用** —— 提示条、`Markdown` 的代码块底、
     * 存储占用条、主题色板预览块、设置行的取值药丸。
     *
     * ⚠️ 按钮与小胶囊**不取它**，那些走 [Button]（胶囊形）。
     */
    val Chip: Shape
        @Composable
        @ReadOnlyComposable
        get() = LocalAppShapes.current.chip

    /** 封面图。比卡片圆角小一点，免得出血后在卡片内显得"圆得不一样"。 */
    val Cover: Shape
        @Composable
        @ReadOnlyComposable
        get() = LocalAppShapes.current.cover

    /**
     * 按钮 / 小胶囊。**胶囊形**（两端各半圆）。
     *
     * 全 App 的按钮包装件（`PrimaryButton` 那几个）与所有能被点的小件
     * （工具条筛选 chip、读数胶囊、搜索历史、详情页标签、列表行尾按钮、区块标题行的「更多 / 展开」）
     * 都取它 —— 界面里「能被点的东西」只有这一种圆角。
     *
     * ⚠️ 曾经是 6dp（[Chip] 同值），理由是「一屏十几行的行尾按钮圆角一大就抢焦点」。
     * 那条理由现在由**尺寸**承担（行尾按钮 32dp 高、标签 12sp），形状上就不该再分两套 ——
     * 一屏里方角的按钮和半圆的胶囊混着，读起来是两种语言。
     */
    val Button: Shape
        @Composable
        @ReadOnlyComposable
        get() = LocalAppShapes.current.button

    /** 卡片。原来是 20dp。 */
    val Card: Shape
        @Composable
        @ReadOnlyComposable
        get() = LocalAppShapes.current.card

    /**
     * **设置分组卡**。**直接取自 AVBox 的 `SettingsCard`**（`RoundedCornerShape(28.dp)`）。
     *
     * ⚠️ 分组卡和内容卡（`AlbumCard` 那些）**故意不同值**，别去「统一」它们：
     * 设置行高 64dp、一屏只有七八行，圆角大才显得松弛；作品卡片要在一屏里
     * 塞下十几个封面，同样的大圆角会把封面边角吃掉太多。
     *
     * ⚠️ **不要为了"看起来小一点"去缩它** —— 缩过一次（24dp），连同行高、圆底
     * 一起缩，比例没变所以什么都没解决。「看起来偏大」的真正原因是系统字号
     * （`font_scale`），见 `docs/changes/ui-refresh.md`。
     */
    val GroupCard: Shape
        @Composable
        @ReadOnlyComposable
        get() = LocalAppShapes.current.groupCard

    /** 设置分组卡的外圆角半径（与 [GroupCard] 同源，供 `SettingsCard` 拼接四角圆角）。 */
    val GroupCardCorner: Dp
        @Composable
        @ReadOnlyComposable
        get() = LocalAppShapes.current.groupCardCorner

    /** 设置分组卡内部相邻行之间的近直角半径，靠 `Spacing.hairline` 分隔。 */
    val GroupCardInnerCorner: Dp = 4.dp

    /** 底部弹层 / 对话框。原来是 24dp —— 与 Button(10) / Card(12) 差距过大，收到 20。 */
    val Sheet: Shape
        @Composable
        @ReadOnlyComposable
        get() = LocalAppShapes.current.sheet

    /**
     * 按**短边**取一档圆角，照搬 FlClash 0.9.0 的 `AppCorner.fit`（`lib/common/shape.dart`）：
     * 取 `短边 / 3` 容得下的**最大**一档。
     *
     * ⚠️ 这张梯子（28 / 24 / 20 / 16 / 8 / 4）是**参照实现自己的**，与上面那几个值无关。
     * 目前唯一的用途是主题页缩略图里那些按比例缩放的方块（`ThemePreview.kt`）——
     * 方块小圆角就小、方块大圆角就大，**不要拿它当本项目自己的圆角尺度**。
     */
    internal fun fitCorner(shortestSide: Dp): Dp {
        val limit = shortestSide / 3
        return when {
            limit >= 28.dp -> 28.dp
            limit >= 24.dp -> 24.dp
            limit >= 20.dp -> 20.dp
            limit >= 16.dp -> 16.dp
            limit >= 8.dp -> 8.dp
            limit >= 4.dp -> 4.dp
            else -> 0.dp
        }
    }
}

/** 同一组半径的两套曲率。按钮在两档里都是胶囊 —— 半圆上换曲率看不出来。 */
internal data class AppShapeSet(
    val chip: CornerBasedShape,
    val cover: CornerBasedShape,
    val button: CornerBasedShape,
    val card: CornerBasedShape,
    val groupCard: CornerBasedShape,
    val groupCardCorner: Dp,
    val sheet: CornerBasedShape,
)

private val CoverCorner = 12.dp
private val CardCorner = 16.dp
private val GroupCardCorner = 24.dp
private val SheetCorner = 28.dp

/** 简洁档圆角档位（Editorial Glass 连续曲率）。 */
internal val CleanChipCorner = 10.dp
internal val CleanCoverCorner = 12.dp
internal val CleanCardCorner = 16.dp
private val CleanGroupCardCorner = 24.dp
internal val CleanSheetCorner = 28.dp

private val MaterialShapeSet = AppShapeSet(
    chip = RoundedCornerShape(AppShapes.ChipCorner),
    cover = RoundedCornerShape(CoverCorner),
    button = RoundedCornerShape(percent = 50),
    card = RoundedCornerShape(CardCorner),
    groupCard = RoundedCornerShape(GroupCardCorner),
    groupCardCorner = GroupCardCorner,
    sheet = RoundedCornerShape(SheetCorner),
)

private val CleanShapeSet = AppShapeSet(
    chip = ContinuousRoundedCornerShape(CleanChipCorner),
    cover = ContinuousRoundedCornerShape(CleanCoverCorner),
    button = RoundedCornerShape(percent = 50),
    card = ContinuousRoundedCornerShape(CleanCardCorner),
    groupCard = ContinuousRoundedCornerShape(CleanGroupCardCorner),
    groupCardCorner = CleanGroupCardCorner,
    sheet = ContinuousRoundedCornerShape(CleanSheetCorner),
)

internal val LocalAppShapes = staticCompositionLocalOf { MaterialShapeSet }

internal fun appShapeSet(style: UiStyle): AppShapeSet =
    if (style.isClean) CleanShapeSet else MaterialShapeSet

/**
 * 按当前风格给一组半径选曲率。给 **`AppShapes` 之外**、但仍要跟随风格的形状用
 * （目前只有 `SettingsCard` 的分组卡 —— 它是唯一一处自己算四角圆角的地方）。
 */
@Composable
@ReadOnlyComposable
internal fun styleRoundedShape(
    topStart: Dp = 0.dp,
    topEnd: Dp = 0.dp,
    bottomEnd: Dp = 0.dp,
    bottomStart: Dp = 0.dp,
): CornerBasedShape = if (LocalUiStyle.current.isClean) {
    ContinuousRoundedCornerShape(topStart, topEnd, bottomEnd, bottomStart)
} else {
    RoundedCornerShape(topStart, topEnd, bottomEnd, bottomStart)
}

/**
 * 映射到 Material3 的 `Shapes` 槽位，让**用默认形状的 M3 组件**自动跟上：
 * `OutlinedTextField` 取 `extraSmall`，`Chip` 取 `small`，`Card` 取 `medium`，
 * `AlertDialog` / `ModalBottomSheet` 取 `extraLarge`。
 *
 * ⚠️ **`Button` / `OutlinedButton` / `TextButton` 不在其列** ——
 * 它们的形状来自 `ButtonDefaults.shape`（`ShapeDefaults.Full`，一个胶囊），
 * 跟 `Shapes` 没关系。所以评审说的「描边胶囊按钮」改 `Shapes` 是改不掉的，
 * 必须走 [com.nekotoon.app.ui.common.PrimaryButton] 这类包装件。
 *
 * ⚠️ `extraSmall` 单独留在 [AppShapes.Chip]（6dp）：它那一档是 `OutlinedTextField`
 * （搜索框 / 分组搜索框）—— 输入框是「一块能往里打字的矩形」，不跟着按钮走胶囊。
 */
internal fun appM3Shapes(style: UiStyle): Shapes {
    val set = appShapeSet(style)
    return Shapes(
        extraSmall = set.chip,
        small = set.chip,
        medium = set.card,
        large = set.button,
        extraLarge = set.sheet,
    )
}
