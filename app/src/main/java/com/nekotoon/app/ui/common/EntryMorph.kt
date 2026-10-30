package com.nekotoon.app.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.SpringSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.CleanChipCorner
import com.nekotoon.app.ui.theme.LocalUiStyle
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.cardContainer
import com.nekotoon.app.ui.theme.isClean
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

/**
 * 一级页进入二级页时，**来源元素长出/缩回**的那套动效。
 *
 * 目前两处：卡片封面 → 详情页封面；详情页的标签胶囊 → 搜索页的输入框。
 * 两者的共同点是「有一块东西从 A 的位置挪到 B 的位置，并且变形」。
 *
 * ## 为什么不用 Compose 的共享元素 ★
 *
 * 试过 `SharedTransitionLayout` + `sharedBounds`，**翻车了**（封面脱离容器乱飞）。
 * 那套要求**来源那端也参与「退出」**（官方两个样例里列表与详情都在同一个 `AnimatedContent` 内），
 * 而本项目的 tab 层是刻意留在 `NavHost` 之外、原地不动的。所以这里自己量矩形、自己画浮层。
 *
 * ## 为什么是一摞「腿」而不是一个槽 ★★
 *
 * 详情页可以叠好几层（详情 A → 底部推荐 → 详情 B）。早先飞行数据只有一个槽：
 * B 进场时把 A 的起点**覆盖**了，B 退回来飞行又整个收场 —— 于是**再按一次返回，
 * A 那条已经没有数据、飞不回去**。现在每一层各有一条自己的腿，进栈 / 出栈。
 *
 * 退回上一层时，外层那条的进度是**原样恢复**出来的（不是重放），所以视觉上不会又飞一次。
 *
 * ## 动画为什么住在浮层里，而不是目的地页面里 ★★
 *
 * 进度早先交给**目的地那条路由动画**驱动。退场时目的地一旦被移出组合（回程还没跑完就被
 * 销毁）驱动它的动画就没了，被腰斩 —— 表现是「回程有时有、有时没有」，**手势返回**
 * 比点按钮更容易撞上。现在动画由浮层自己跑，浮层挂在根节点上，不随任何二级页生死。
 */
class MorphFlight {

    /**
     * 一次飞行的全部数据。**每一层目的地各有一条。**
     *
     * ⚠️ **动画（[anim]）也逐条存，不是全栈共用一个。** 共用的话有个竞态：
     * 推进新一层的那一帧，写入用的还是**上一条腿残留的值**（上一层已经跑到 1.0），
     * 新腿会被瞬间写成「已落定」，于是不飞 —— 写早写晚看帧序，表现为**时好时坏、位置乱跳**。
     * 每条腿各带一个 `Animatable`，这个窗口就不存在了。2026-10-14 踩过。
     */
    private class Leg(
        val key: String,
        val content: MorphContent,
        val from: Rect,
    ) {
        var to by mutableStateOf<Rect?>(null)
        var leaving by mutableStateOf(false)

        /**
         * 已经落定（进度到 1）。
         *
         * ⚠️ **是个**粗粒度**的可观察量，故意和 [anim] 分开。** 读 `anim.value` 会每帧失效
         * （浮层在写它），而 `settled` 一次飞行只变两次 —— 浮层、"隐身"判断都读它，
         * 于是只有真正在变形的那一个元素跟着帧走，其余一律不动。
         */
        var settled by mutableStateOf(false)

        /** 这条腿自己的进度动画。`Animatable.value` 本身是可观察的。 */
        val anim = Animatable(0f)
    }

    private val stack = mutableStateListOf<Leg>()

    /** 上一次 [sync] 时导航栈里的 key，用来算出这一批被弹掉的是哪几项。 */
    private var knownKeys: List<String> = emptyList()

    /** 每次**换了一条腿**（推入或弹出）自增。浮层拿它当 `LaunchedEffect` 的 key。 */
    var token by mutableStateOf(0)
        private set

    private val current: Leg? get() = stack.lastOrNull()

    /** 当前这条腿的身份。`null` = 没有形变在飞。 */
    val key: String? get() = current?.key

    /** 当前这条腿飞的是什么（封面 / 标签）。 */
    val content: MorphContent? get() = current?.content

    /** 来源矩形 —— 点击那一刻的快照。 */
    val from: Rect? get() = current?.from

    /** 目的矩形。目的地布局完才有，所以一开始是 null。 */
    val to: Rect? get() = current?.to

    val leaving: Boolean get() = current?.leaving ?: false

    /** 已经落到目的地 —— 交还给目的地那个真元素。**粗粒度**，见 `Leg.settled`。 */
    val settled: Boolean get() = current?.settled ?: false

    val active: Boolean get() = current != null

    /**
     * 当前这条腿**此刻**的矩形：`lerp(from, to, progress)`。
     *
     * ⚠️ **只在 layout / draw 期的 lambda 里调它**（`Modifier.offset {}` / `layout {}` /
     * `graphicsLayer {}` / `drawBehind {}`）。在那里读状态只失效绘制或布局，**不触发重组**；
     * 拿到组合体里去读就等于每帧重建整条 modifier 链。本项目对"每帧都在变的值"的既有
     * 规矩就是这个（见 `HomeHeader`）。
     */
    fun rectNow(): Rect {
        val leg = current ?: return Rect.Zero
        return lerp(leg.from, leg.to ?: leg.from, leg.anim.value.coerceIn(0f, 1f))
    }

    /** 同上，进度本身。**同样只在 layout / draw 期的 lambda 里调。** */
    fun progressNow(): Float = current?.anim?.value?.coerceIn(0f, 1f) ?: 0f

    /**
     * 整页形变里**页面**那一层的透明度。
     *
     * ⚠️ **进入与退回不对称，这是有意的，别「统一」成一条。**
     * - 进入：`[0.2, 0.4]` 才淡入 —— 前 20% 窗口在长，页面还没出现
     * - 退回：一直不透明到 `0.6`，`[0.6, 0.8]` 才淡出 —— **这样你才看得见它缩回那一行**；
     *   对称的话进度才走到 0.2 页面就没了，后面那段收缩根本看不见
     *
     * 这一条出自参照实现 FlClash 的 `_fade`（`start = closing ? 0.6 : 0.2`）。
     * 那一行的「替身」取它的补（`1 - 本值`），两者交叉淡入淡出。
     */
    fun pageAlphaNow(): Float {
        val leg = current ?: return 1f
        val p = leg.anim.value
        return if (leg.leaving) {
            ((p - 0.6f) / 0.2f).coerceIn(0f, 1f)
        } else {
            ((p - 0.2f) / 0.2f).coerceIn(0f, 1f)
        }
    }

    /**
     * [to] 传了就**当场定下落点**，不用等目的地上报 —— 整页容器形变
     * （[MorphContent.Page]）的落点就是整屏，来源那边量得到。
     */
    fun begin(key: String, content: MorphContent, from: Rect, to: Rect? = null) {
        // ⚠️ 同一个 key **不再先删旧的**：同一本作品可以在栈里出现两次（详情 → 推荐 →
        //    又点回同一本）。删掉下面那条，那一页的返回就再也没有腿了。
        // 收回动画进行中又推入一条（在正要退场的页面上点了推荐）：那条已经没有对象可收，
        // 摘掉，免得它之后在别的页面上演一段无主的飞行。
        stack.lastOrNull()?.takeIf { it.leaving }?.let { stack.remove(it) }
        stack.add(Leg(key, content, from).also { it.to = to })
        token++
    }

    /**
     * 目的元素报上自己的位置。
     *
     * ⚠️ **必须按 [key] 找自己那条腿，不能写栈顶。** 页面会叠好几层，上层被推上来时
     * 下层的元素**还在组合里、还会报**；写栈顶的话，上层自己的落点还没报就被下层的坐标
     * 占了（`to` 只认第一次），于是朝着**另一个元素的位置**飞过去 —— 表现是「乱飞」。
     * 同一 key 出现两次时取**靠后**那条：正在报位置的是上层那一页。
     *
     * ⚠️ 而且**只在还没记到时才写** —— 页面的内容会滚动，位置一直在变，
     * 反复覆盖会让已经飞到一半的东西**跟着手指跑**。
     */
    fun arrive(key: String, to: Rect) {
        stack.lastOrNull { it.key == key }?.let { if (it.to == null) it.to = to }
    }

    /**
     * 跟导航栈对账：算出**这一批被弹掉的是哪几项**，让腿栈跟着收。
     *
     * ⚠️⚠️ **「该收回哪一条腿」只能从这里推出来，不能由页面自己的 `BackHandler` 宣布。**
     * 页面在退场动画里仍然在组合中、`BackHandler` 也还是 enabled；这时再按一次返回，
     * 被弹掉的是**下一层**，而那一层永远不会宣布自己「在退场」（它的 key 还不是栈顶）。
     * 腿栈于是比导航栈多一条，之后每一页的 key 都对不上，封面全部不飞，而且不会自愈。
     *
     * 判据是两次导航栈的**差**：去掉公共前缀后剩下的就是被弹掉的。只有最后那一条
     * （用户看得见的那一页）有动画可播；更早的几条页面早已不在屏幕上，直接摘掉。
     * 「被压在下面」不是弹出，所以不会像按 `PostExit` 判那样把被封面的标签误当成返回。
     *
     * @param navKeys 当前导航栈里每一项的形变 key，顺序与导航栈一致（没有形变的页面不传）。
     */
    fun sync(navKeys: List<String>) {
        val prev = knownKeys
        knownKeys = navKeys
        if (prev == navKeys) return
        var common = 0
        while (common < prev.size && common < navKeys.size && prev[common] == navKeys[common]) common++
        if (common == prev.size) return  // 只有压栈，没有弹出
        val popped = prev.subList(common, prev.size)
        for (i in 0 until popped.size - 1) drop(popped[i])
        val visible = popped.last()
        val top = stack.lastOrNull() ?: return
        if (top.key == visible) {
            if (!top.leaving) top.leaving = true
        } else {
            // 连按：它上面那条还在收，这一页的退场没人看得见，摘掉即可
            drop(visible)
        }
    }

    /** 摘掉**靠后**那条：同一 key 出现两次时，只有靠近栈顶的那条对应刚被弹掉的那一项。 */
    private fun drop(key: String) {
        val index = stack.indexOfLast { it.key == key }
        if (index >= 0) stack.removeAt(index)
    }

    /**
     * 这条腿走哪条 spec。两个维度：
     *
     * - [MorphContent.Page]（设置行 → 二级页）是**原地长大**，单独一档
     * - 其余是跨大半屏的位移，**退场比进场快** —— 用户按了返回就想操作了，见 [Motion.exitMorph]
     */
    private fun Leg.spec(leaving: Boolean): SpringSpec<Float> = when {
        content is MorphContent.Page -> Motion.sectionExpand
        leaving -> Motion.exitMorph
        else -> Motion.entryMorph
    }

    /** 浮层把当前这条腿的动画跑到头。 */
    suspend fun runCurrentLeg() {
        val leg = current ?: return
        val spec = leg.spec(leaving = leg.leaving)
        if (leg.leaving) {
            leg.settled = false
            leg.anim.animateTo(0f, spec)
            end()
            return
        }
        if (leg.anim.value >= 1f) {
            // 退回上一层时外层那条：进度原样恢复，**不重放**
            leg.settled = true
            return
        }
        // ⚠️ **等落点报上来再开跑。** 不等的话：进度从点下去就开始涨，而落点要等目的地
        //    布局完才有；那几帧里 `rectNow()` 只能返回 `from`（没有终点就没法插值），
        //    落点一到就被换成 `lerp(from, to, p)` —— 而 `p` 已经涨了一截，**尺寸瞬跳一下**。
        //    表现就是「大小的变形不顺滑」。`withTimeoutOrNull` 是兜底：
        //    落点一直不来（目的地没接上）也别卡住不走。
        withTimeoutOrNull(WaitingForTargetMillis) {
            snapshotFlow { leg.to }.first { it != null }
        }
        leg.anim.animateTo(1f, spec)
        leg.settled = true
    }

    /** 栈顶那条飞完了，出栈。浮层退回上一层（外层那条的进度原样恢复）。 */
    fun end() {
        if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
        token++
    }

    /** 一次清干净（「回到首页」那条路：落点在被弹掉的列表页上，飞过去没有意义）。 */
    fun clear() {
        stack.clear()
        token++
    }
}

/**
 * 飞行中画什么。
 *
 * 两者的画法**不一样**，不是配色差别 ——
 * [Cover] 来源与落点同是 3:4，等比缩放即可；[Tag] 来源是 32dp 的小胶囊、落点是通栏的
 * 输入框，宽高比差得远，只能**跟着矩形实时变形**（宽 / 高 / 圆角一起插值）。
 */
sealed interface MorphContent {
    data class Cover(val albumId: Long, val url: String?) : MorphContent
    data class Tag(val text: String) : MorphContent

    /**
     * **整页容器形变**：设置行 → 设置二级页。
     *
     * 这一档**浮层什么都不画** —— 飞的是页面自己（它把自己裁进一个逐帧长大的窗口里，
     * 见 `Modifier.sectionMorph`）。这是参照实现 FlClash 的 `OpenContainer` 那一版的形态：
     * 卡片被"撑大"成页面，而不是另画一个元素飞过去。
     *
     * 来源与落点的宽高比**完全不同**（一行很宽很扁、页面是竖的），所以这里也用不了
     * [Cover] 那种等比缩放。
     */
    data class Page(
        val title: String,
        val subtitle: String?,
        val valueText: String?,
        val icon: ImageVector?,
    ) : MorphContent
}

/** 设置二级页那条路的 key（参数是 `SettingsSection.id`）。 */
fun sectionMorphKey(sectionId: String): String = "section:$sectionId"

/**
 * 等落点上阤最多等多久（毫秒）。兜底用 —— 目的地没接上时也别把飞行卡死。
 */
private const val WaitingForTargetMillis = 250L

/** 封面那条路的 key。 */
fun coverMorphKey(albumId: Long): String = "cover:$albumId"

/** 标签那条路的 key。 */
fun tagMorphKey(text: String): String = "tag:$text"

/**
 * 元素被点时把「从哪儿起飞」交出去。
 *
 * ⚠️ **必须在导航之前调**（`takeOff(...)` 然后真正的 `onClick()`）。反过来目的地会先组合，
 * 那时 `from` 还是空的，东西会直接跳到终点、飞不起来。
 *
 * 接收者写成可空，是为了让调用点天然免掉一次判空：没有形变宿主（预览等）时整句是 no-op。
 */
fun MorphFlight?.takeOff(key: String, content: MorphContent?, rect: Rect?, to: Rect? = null) {
    if (this == null || content == null || rect == null) return
    begin(key, content, rect, to)
}

/** 封面那条路的薄包装 —— 调用点不用自己拼 key 和 content。 */
fun MorphFlight?.takeCoverOff(rect: Rect?, coverUrl: String?, albumId: Long) {
    takeOff(coverMorphKey(albumId), MorphContent.Cover(albumId, coverUrl), rect)
}

/**
 * 当前的形变状态。**默认 `null`** —— 没有形变宿主时（预览、或某棵不该被影响的子树）
 * 所有相关逻辑自动退化成原样，页面一行都不用改。
 */
val LocalMorphFlight = compositionLocalOf<MorphFlight?> { null }

/**
 * 飞行的东西 + **驱动它的那条动画**。挂在 `AppNavHost` 根 `Box` 的**最后一个子节点**，
 * 压过整个 `NavHost`。
 *
 * 动画在这里跑（不是目的地页面里）：浮层活在根节点上，**不随二级页的生死**。
 *
 * ⚠️ 封面那条必须走 [AlbumCover]（工作场合模式的三条分支在里面，绕过去就是泄图），
 * 且要套一层 `LocalMorphFlight provides null` —— 否则它会按「key 命中」把自己藏掉，
 * 浮层上什么都不剩。
 */
@Composable
fun MorphFlightOverlay(flight: MorphFlight) {
    // ⚠️ 这里读的全是**粗粒度**的量（`active` / `settled` / `from` / `content` 只在换腿时变）。
    // **不要在这里读 `progress`** —— 它是每帧都在变的，读了就等于每帧重建整条 modifier 链。
    // 逐帧的部分全在下面那些 lambda（layout / draw 期）里读，见 `MorphFlight.rectNow`。
    if (!flight.active) return

    // 换了一条腿（推入或弹出）就重跑一次。**进度不在这里写**，动画直接写在
    // 那条腿自己的 `Animatable` 上（见 `MorphFlight.runCurrentLeg`），所以没有
    // 「上一帧把新腿写成已落定」的窗口。
    LaunchedEffect(flight.token, flight.leaving) { flight.runCurrentLeg() }

    // ⚠️⚠️ **落定只停「画」，绝不停「驱动」。** 这一句必须在 `LaunchedEffect` 之后 ——
    // 早先把它和 `active` 合并成一句早退（`if (!active || settled) return`），
    // 结果落定后连 `LaunchedEffect` 都不再组合，**返回时没人接 `leaving`，收回动画直接消失**。
    if (flight.settled) return

    val from = flight.from ?: return
    if (from.width <= 0f || from.height <= 0f) return
    when (val content = flight.content ?: return) {
        is MorphContent.Cover -> CoverFlight(content, from, flight)
        is MorphContent.Tag -> TagFlight(content.text, from, flight)
        is MorphContent.Page -> SectionGhost(content, from, flight)
    }
}

/**
 * 整页形变里**那一行的替身**：按窗口宽度放大着画，被窗口裁住。
 *
 * ## 为什么非要有个替身
 *
 * 那一行**自己不画底** —— 底与圆角是外层 `SettingsCard` 的 `Surface` 给的
 * （见 `SettingsRowShell` 的 KDoc）。所以没法直接把它缩放（缩了字不缩底）。
 * 只能照它的样子**再画一份**。
 *
 * 这也是参照实现 FlClash 的做法：它把 `closedBuilder` 那个 widget **再渲染一遍**
 * 放在窗口里（`_RenderContainerTransition` 的 `_Slot.closed`），并按
 * `scale = rect.width / closedRect.width` 放大 —— **放大的是来源，不是页面**。
 *
 * ⚠️ 它画在**浮层**里（页面之上），所以透明度取页面那条的**补** —— 两者交叉淡入淡出，
 * 页面不透明之后它不会还压在页面上。
 *
 * ⚠️ 裁剪必须在外层（`drawWithContent` 写在 `graphicsLayer` **之前**）：写在里面的话
 * 裁剪框会跟着一起被放大，等于没裁。
 */
@Composable
private fun SectionGhost(content: MorphContent.Page, from: Rect, flight: MorphFlight) {
    val density = LocalDensity.current
    val width = with(density) { from.width.toDp() }
    val height = with(density) { from.height.toDp() }

    Surface(
        modifier = Modifier
            .size(width = width, height = height)
            .offset {
                val r = flight.rectNow()
                IntOffset(r.left.roundToInt(), r.top.roundToInt())
            }
            .drawWithContent {
                val r = flight.rectNow()
                val path = Path().apply {
                    addRoundRect(RoundRect(left = 0f, top = 0f, right = r.width, bottom = r.height))
                }
                clipPath(path) { this@drawWithContent.drawContent() }
            }
            .graphicsLayer {
                val r = flight.rectNow()
                val s = r.width / from.width
                scaleX = s
                scaleY = s
                // 绕左上角缩：绕中心的话它会从窗口里飘出去
                transformOrigin = TransformOrigin(0f, 0f)
                alpha = 1f - flight.pageAlphaNow()
            },
        // 底与圆角取分组卡那一档（那一行本身没有底，见上面的说明）。
        // 中间行的内圆角是 4dp、这里统一 28dp —— 起手那两帧几乎看不出来。
        shape = AppShapes.GroupCard,
        color = MaterialTheme.colorScheme.cardContainer,
    ) {
        SettingsRow(
            title = content.title,
            subtitle = content.subtitle,
            valueText = content.valueText,
            icon = content.icon,
            // ⚠️ 传空 lambda 而不是 null：这样才有那枚尖括号（真行上有），
            //    代价是这 0.5 秒里它自己可点 —— 点了什么也不做，但会吃掉那一下。
            onClick = {},
        )
    }
}

/**
 * 把整页裁进一个逐帧长大的窗口里 —— 设置行 → 设置二级页的「展开」。
 *
 * 用法是挂在**目的地页面自己**身上（`AppNav` 里那处），所以裁的是页面（含它的底），
 * 露出来的是下面没动过的 tab 层。
 *
 * ⚠️ **只在 `key` 命中的时候才裁**：这条路由还有别的入口（WebDAV 恢复页 / 选择备份目录
 * 是从 WebDAV 页进去的，没有来源行），那些情况下传进来的 `flight.key` 不是它，
 * 整个修饰符退化成什么都不做，页面照常出现。
 *
 * ⚠️ **不在这里做淡入** —— 那交给路由自己的 `fadeIn` / `fadeOut`（同一条弹簧），
 * 两处都做就会淡两遍。
 *
 * ⚠️ 窗口**不带圆角**（源那一行的圆角取决于它在分组卡里的位置：首尾 28dp、中间 4dp，
 * 这一层拿不到）。前段页面几乎全透明，看不出来；后段窗口已经很大，直角也不刺眼。
 */
fun Modifier.sectionMorph(flight: MorphFlight, key: String, fill: Color): Modifier = this
    // ⚠️⚠️ **这一层底是独立画在窗口上的，不在下面那个 alpha 里。**
    //    页面的淡入淡出是加在**整层**上的 —— 连它自己的底一起淡。少了这一笔，
    //    收回的后半段窗口里就是空的（页面透明、只剩左上角那点缩放中的东西），
    //    下边缘收没收回根本看不出来，读起来是「上面有收回、下面没有」。
    //    参照实现 FlClash 也是先 `canvas.drawRect(rect, color)` 铺一层底再画孩子。
    .drawBehind {
        // ⚠️ `settled` 也要早退 —— 理由见下面 `drawWithContent` 里那段（同一个判据）。
        if (flight.key != key || flight.settled) return@drawBehind
        val r = flight.rectNow()
        drawRect(
            color = fill,
            topLeft = Offset(r.left, r.top),
            size = Size(r.width, r.height),
        )
    }
    .graphicsLayer {
        // ⚠️ **这里只早退，不要「顺手」把属性归零。** 图层属性是持久的，提前返回等于保持
        //    上一帧的值 —— 而这**正是这里要的**：收起跑完、腿被弹掉之后 `flight.key`
        //    就成了 null，那一刻页面恰好停在「缩回那一行」的大小上，接着淡出正好收在那里。
        //    归零会让它跳回全屏再消失。
        if (flight.key != key) return@graphicsLayer
        // ⚠️ **页面不位移、不缩放。** 参照实现 FlClash 里被放大的是**来源**（那一行），
        //    页面只是被裁剪着露出来。
        //    ⚠️ 这里曾经把整页 `translationX/Y` 平移到窗口位置 —— 读起来是「整页从行的
        //    左上角飞进来」，而不是「那一行拉开露出这一页」。去掉平移之后，页面**原地不动**，
        //    动的只有下面那个裁剪框。
        alpha = flight.pageAlphaNow()
    }
    .drawWithContent {
        // ⚠️⚠️ **落定之后不再裁。** 落定意味着窗口已经长到整屏，再裁等于没裁；而 `rectNow()`
        //    给的是**进页面那一刻**量下的整屏矩形 —— 屏幕一转（横竖切换）它就过期了，
        //    页面会被整块裁进**旧方向**的那块矩形里，表现是二级页只剩一角可见、其余露底色
        //    （真机报障：横竖来回切，设置页的二级页整个「画面隔离」）。
        //    ⚠️ `MorphFlightOverlay` 早就有这条 `settled` 早退（落定后不再画替身），
        //    **这一处漏了同一条** —— 两处本来就是同一个判据，别只留一处。
        if (flight.key != key || flight.settled) {
            drawContent()
            return@drawWithContent
        }
        // 裁剪框用**页面的绝对坐标**（`rectNow` 本来就是屏幕坐标，而页面铺满屏幕）。
        // ⚠️ 这里必须是 `r.left/top` 而不是 `0f/0f` —— 配上「不平移」之后，窗口才是
        //    真的长在那一行的位置上（向上、向下各拉开一段），而不是从左上角展开。
        val r = flight.rectNow()
        val path = Path().apply {
            addRoundRect(
                RoundRect(left = r.left, top = r.top, right = r.right, bottom = r.bottom),
            )
        }
        clipPath(path) { this@drawWithContent.drawContent() }
    }

/** 封面：以**来源尺寸**画，再等比缩放平移过去（两边同是 3:4，不会变形）。 */
@Composable
private fun CoverFlight(content: MorphContent.Cover, from: Rect, flight: MorphFlight) {
    val density = LocalDensity.current
    val width = with(density) { from.width.toDp() }
    val height = with(density) { from.height.toDp() }

    CompositionLocalProvider(LocalMorphFlight provides null) {
        AlbumCover(
            coverUrl = content.url,
            albumId = content.albumId,
            // 尺寸钉死在**来源**尺寸；位移与缩放都在 lambda 里按当前矩形算 ——
            // 于是整段飞行只走 layout / draw，不重组。
            modifier = Modifier
                .size(width = width, height = height)
                .offset {
                    val r = flight.rectNow()
                    IntOffset(r.left.roundToInt(), r.top.roundToInt())
                }
                // 以**左上角**为原点缩放：绕中心缩的话落点会全错
                .graphicsLayer {
                    val r = flight.rectNow()
                    scaleX = r.width / from.width
                    scaleY = r.height / from.height
                    transformOrigin = TransformOrigin(0f, 0f)
                },
        )
    }
}

/**
 * 标签：**跟着矩形实时变形**（宽 / 高 / 圆角一起插值），不是缩放。
 *
 * 蓝本是被点的那个 `TagChip`（`AppShapes.Button` 胶囊 + `cardContainer` + `outlineVariant`），
 * 落点是搜索页的 `OutlinedTextField`（Material 6dp / 简洁 10dp、无底）。所以：
 * - 圆角从**来源高度的一半**（胶囊）插值到当前风格的 chip 圆角
 * - 底与描边在最后四分之一**淡掉** —— 输入框自己没有底，硬切会闪一下
 *
 * ⚠️ **尺寸是每帧变的**，所以尺寸走 `Modifier.layout`、底与描边走 `drawBehind`，
 * 两处都在 lambda 里读进度 —— 不重组，只走布局与绘制。
 *
 * ⚠️ 这里**不上液态玻璃**：飞行中每帧都在变尺寸，玻璃（体色 + 高光边 + 内外阴影）
 * 跟着每帧重算是纯浪费，而且它是全 App 最贵的一层绘制。玻璃开着时胶囊起止两帧会
 * 有一点观感差（源/目的都是玻璃壳），中途一致。
 */
@Composable
private fun TagFlight(text: String, from: Rect, flight: MorphFlight) {
    val density = LocalDensity.current
    val pillRadiusPx = from.height / 2f
    val chipCornerDp = if (LocalUiStyle.current.isClean) CleanChipCorner else AppShapes.ChipCorner
    val chipCornerPx = with(density) { chipCornerDp.toPx() }
    val strokePx = with(density) { Sizes.Stroke.toPx() }
    // 主题色在组合期取一次就够 —— 它们不逐帧变
    val bodyColor = MaterialTheme.colorScheme.cardContainer
    val lineColor = MaterialTheme.colorScheme.outlineVariant

    Box(
        modifier = Modifier
            .offset {
                val r = flight.rectNow()
                IntOffset(r.left.roundToInt(), r.top.roundToInt())
            }
            .layout { measurable, _ ->
                val r = flight.rectNow()
                val w = r.width.roundToInt().coerceAtLeast(0)
                val h = r.height.roundToInt().coerceAtLeast(0)
                val placeable = measurable.measure(Constraints.fixed(w, h))
                layout(w, h) { placeable.place(0, 0) }
            }
            .drawBehind {
                val p = flight.progressNow()
                val radius = pillRadiusPx + (chipCornerPx - pillRadiusPx) * p
                // 最后四分之一把底与描边淡掉，交给输入框自己
                val chrome = ((1f - p) / 0.25f).coerceIn(0f, 1f)
                if (chrome > 0f) {
                    drawRoundRect(
                        color = bodyColor,
                        cornerRadius = CornerRadius(radius),
                        alpha = chrome,
                    )
                    drawRoundRect(
                        color = lineColor,
                        topLeft = Offset(strokePx / 2, strokePx / 2),
                        size = Size(size.width - strokePx, size.height - strokePx),
                        cornerRadius = CornerRadius(radius),
                        alpha = chrome,
                        style = Stroke(width = strokePx),
                    )
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = text,
            // 文字与内边距都对齐被点的那个 `TagChip`（左右 [Spacing.md]）
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = Spacing.md),
        )
    }
}
