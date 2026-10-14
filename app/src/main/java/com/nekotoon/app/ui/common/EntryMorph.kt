package com.nekotoon.app.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import com.nekotoon.app.ui.theme.Motion
import kotlin.math.roundToInt

/**
 * 二级页的**封面形变**：点卡片上的封面 → 封面等比飞到详情页那张 126dp 封面上，
 * 页面同时淡入 / 淡出。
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
 * A 那条已经没有数据、飞不回去**。
 *
 * 现在每一层各有一条自己的腿（[Leg]），进栈 / 出栈。退回上一层时，外层那条的进度是
 * **原样恢复**出来的（不是重放），所以视觉上不会又飞一次。
 *
 * ## 动画为什么住在浮层里，而不是详情页里 ★★
 *
 * 进度早先交给**详情页那条路由动画**驱动。退场时详情页一旦被移出组合（回程还没跑完就被
 * 销毁）驱动它的动画就没了，封面腰斩 —— 表现是「回程有时有、有时没有」，**手势返回**
 * 比点按钮更容易撞上。现在动画由浮层自己跑，浮层挂在根节点上，不随任何二级页生死。
 */
class MorphFlight {

    /**
     * 一次飞行的全部数据。**每一层详情页各有一条。**
     *
     * ⚠️ **动画（[anim]）也逐条存，不是全栈共用一个。** 共用的话有个竞态：
     * 推进新一层的那一帧，写入用的还是**上一条腿残留的值**（上一层已经跑到 1.0），
     * 新腿会被瞬间写成「已落定」，于是不飞 —— 写早写晚看帧序，表现为**时好时坏、位置乱跳**。
     * 每条腿各带一个 `Animatable`，这个窗口就不存在了。2026-10-14 踩过。
     */
    private class Leg(
        val key: String,
        val coverUrl: String?,
        val albumId: Long,
        val from: Rect,
    ) {
        var to by mutableStateOf<Rect?>(null)
        var leaving by mutableStateOf(false)

        /** 这条腿自己的进度动画。`Animatable.value` 本身是可观察的。 */
        val anim = Animatable(0f)

        val progress: Float get() = anim.value
        val landed: Boolean get() = progress >= 1f
    }

    private val stack = mutableStateListOf<Leg>()

    /**
     * 每次**换了一条腿**（推入或弹出）自增。浮层拿它当 `LaunchedEffect` 的 key，
     * 保证一次飞行一条动画。
     */
    var token by mutableStateOf(0)
        private set

    private val current: Leg? get() = stack.lastOrNull()

    /** 正在飞的封面：`coverMorphKey(albumId)`。`null` = 没有形变在飞。 */
    val key: String? get() = current?.key

    /** 飞行中那张封面的图（**已经换过域名的**，同 `AlbumCover` 的口径）。 */
    val coverUrl: String? get() = current?.coverUrl

    val albumId: Long get() = current?.albumId ?: 0L

    /** 来源封面的屏幕矩形 —— 点击那一刻的快照。 */
    val from: Rect? get() = current?.from

    /** 目的封面的屏幕矩形。详情页布局完才有，所以一开始是 null。 */
    val to: Rect? get() = current?.to

    /** 0..1。**由浮层那条 `Animatable` 写**。 */
    val progress: Float get() = current?.progress ?: 0f

    val leaving: Boolean get() = current?.leaving ?: false

    /** 已经落到目的地 —— 交还给详情页那张真封面（它会跟着页面滚，浮层里那张不会）。 */
    val landed: Boolean get() = current?.landed ?: false

    val active: Boolean get() = current != null

    fun begin(key: String, coverUrl: String?, albumId: Long, from: Rect) {
        // 同一本再进一次（比如从推荐又点到同一本）先把旧的那条摘掉，免得栈里堆同 aid 的
        stack.removeAll { it.albumId == albumId }
        stack.add(Leg(key, coverUrl, albumId, from))
        token++
    }

    /**
     * 详情页那张封面报上自己的位置。
     *
     * ⚠️ **必须按 [albumId] 找自己那条腿，不能写栈顶。** 详情页会叠好几层，
     * 上层被推上来时下层的封面**还在组合里、还会报**；写栈顶的话，上层自己的落点
     * 还没报就被下层的坐标占了（`to` 只认第一次），于是封面朝着**另一层封面的位置**
     * 飞过去 —— 表现就是「乱飞」和「有时看着像没动画」。2026-10-14 踩过。
     *
     * ⚠️ 而且**只在还没记到时才写** —— 详情页会滚动，每滚一下位置都变，
     * 反复覆盖会让已经飞到一半的封面**跟着手指跑**。
     */
    fun arrive(albumId: Long, to: Rect) {
        stack.firstOrNull { it.albumId == albumId }?.let { if (it.to == null) it.to = to }
    }

    /**
     * 某一层宣布「我在退场」。
     *
     * ⚠️ 按 `aid` 找而不是改栈顶：**只有那一层自己的返回才算数**，
     * 栈顶可能是它上面那一层（详情被压在下面时路由状态也是 `PostExit`，那不是返回）。
     */
    fun setLeaving(albumId: Long, value: Boolean) {
        stack.firstOrNull { it.albumId == albumId }?.leaving = value
    }

    /** 浮层把当前这条腿的动画跑到头。 */
    suspend fun runCurrentLeg() {
        val leg = current ?: return
        if (leg.leaving) {
            leg.anim.animateTo(0f, Motion.entryMorph)
            end()
        } else if (leg.anim.value < 1f) {
            leg.anim.animateTo(1f, Motion.entryMorph)
        }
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

/** 形变来源与目的共用的 key。带 `albumId`，所以同一屏里几本作品互不干扰。 */
fun coverMorphKey(albumId: Long): String = "cover:$albumId"

/**
 * 封面被点时把「从哪儿起飞」交出去。**每一处会进详情页的封面都要调它。**
 *
 * ⚠️ **必须在导航之前调**（`takeCoverOff(...)` 然后 `onClick()`）。反过来详情页会先组合，
 * 那时 `from` 还是空的，封面会直接跳到终点、飞不起来。
 *
 * 接收者写成可空，是为了让调用点天然免掉一次判空：没有形变宿主（预览等）时整句是 no-op。
 */
fun MorphFlight?.takeCoverOff(rect: Rect?, coverUrl: String?, albumId: Long) {
    if (this == null || rect == null) return
    begin(coverMorphKey(albumId), coverUrl, albumId, rect)
}

/**
 * 当前的形变状态。**默认 `null`** —— 没有形变宿主时（预览、或某棵不该被影响的子树）
 * 所有相关逻辑自动退化成原样，页面一行都不用改。
 */
val LocalMorphFlight = compositionLocalOf<MorphFlight?> { null }

/**
 * 飞行的封面 + **驱动它的那条动画**。挂在 `AppNavHost` 根 `Box` 的**最后一个子节点**，
 * 压过整个 `NavHost`。
 *
 * 动画在这里跑（不是详情页里）：浮层活在根节点上，**不随二级页的生死**。
 *
 * ⚠️ 必须走 [AlbumCover]（工作场合模式的三条分支在里面，绕过去就是泄图）。
 * ⚠️ 里面套一层 `LocalMorphFlight provides null`：否则 `AlbumCover` 会按「key 命中」
 * 把自己藏掉，浮层上什么都不剩。
 */
@Composable
fun MorphFlightOverlay(flight: MorphFlight) {
    if (!flight.active) return

    // 换了一条腿（推入或弹出）就重跑一次。**进度不在这里写**，动画直接写在
    // 那条腿自己的 `Animatable` 上（见 `MorphFlight.runCurrentLeg`），所以没有
    // 「上一帧把新腿写成已落定」的窗口。
    LaunchedEffect(flight.token, flight.leaving) { flight.runCurrentLeg() }

    val progress = flight.progress
    // 已落定 → 停手，让详情页那张真封面露出来（它会跟着页面滚）
    if (progress >= 1f) return

    val from = flight.from ?: return
    if (from.width <= 0f || from.height <= 0f) return

    val rect = lerp(from, flight.to ?: from, progress.coerceIn(0f, 1f))
    val density = LocalDensity.current
    val width = with(density) { from.width.toDp() }
    val height = with(density) { from.height.toDp() }
    val scaleX = rect.width / from.width
    val scaleY = rect.height / from.height

    CompositionLocalProvider(LocalMorphFlight provides null) {
        AlbumCover(
            coverUrl = flight.coverUrl,
            albumId = flight.albumId,
            modifier = Modifier
                .offset { IntOffset(rect.left.roundToInt(), rect.top.roundToInt()) }
                .size(width = width, height = height)
                // 以**左上角**为原点缩放：绕中心缩的话落点会全错
                .graphicsLayer {
                    this.scaleX = scaleX
                    this.scaleY = scaleY
                    transformOrigin = TransformOrigin(0f, 0f)
                },
        )
    }
}
