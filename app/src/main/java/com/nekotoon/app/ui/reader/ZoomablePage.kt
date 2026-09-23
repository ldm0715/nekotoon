package com.nekotoon.app.ui.reader

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import com.nekotoon.app.data.repo.ReaderPage
import com.nekotoon.app.ui.common.LocalWorkMode
import com.nekotoon.app.ui.common.imagesSuppressed
import kotlin.math.abs
import kotlin.math.max

private const val MAX_SCALE = 4f

/** 缩放状态。放大后要把外层滚动 / 翻页锁住，否则手势会打架。 */
class ZoomState {
    var scale by mutableFloatStateOf(1f)
    var offset by mutableStateOf(Offset.Zero)
    val isZoomed: Boolean get() = scale > 1.01f

    fun reset() {
        scale = 1f
        offset = Offset.Zero
    }

    /** 夹住平移范围，别让图被拖出屏幕外面。 */
    fun clampOffset(containerWidth: Float, containerHeight: Float) {
        val maxX = max(0f, (containerWidth * (scale - 1f)) / 2f)
        val maxY = max(0f, (containerHeight * (scale - 1f)) / 2f)
        offset = Offset(offset.x.coerceIn(-maxX, maxX), offset.y.coerceIn(-maxY, maxY))
    }
}

/**
 * 一屏内容的**手势与缩放容器**：双指缩放、双击缩放、放大后拖动，以及左 / 中 / 右三个点击区。
 *
 * 抽出来是因为一屏不一定是一页 —— 双页模式下是并排的两页。
 * 「一屏一个 [ZoomState]、一层 `graphicsLayer`、一次 [ZoomState.clampOffset]」
 * 这件事必须发生在**整体**上：两页各自缩放的话，夹取范围会按半屏算，
 * 放大后图像会互相错位。所以容器只认 `modifier` 给的尺寸，内容由 `content` 决定。
 *
 * [modifier] 负责占位尺寸：
 * - 上下滚动模式传 `aspectRatio(w/h)` —— 图片没到之前就有正确高度，列表不跳
 * - 左右翻页 / 双页模式传 `fillMaxSize()` —— 一屏一单元，页图在里面 `Fit`
 *
 * ## ⚠️ 这里**不能用 `BoxWithConstraints`**
 *
 * 它曾经是 `BoxWithConstraints`，只为了把容器宽高喂给 [ZoomState.clampOffset]。
 * 但 `BoxWithConstraints` 是 `SubcomposeLayout` —— 在 `LazyColumn` / `HorizontalPager`
 * 的 item 里，它的**子组合发生在 measure 阶段**，也就是每滚进一页就要在当帧
 * 同步组合一次整页内容（`AsyncImage`、文本、动画全在里面）。快速滑动时这笔钱
 * 每页都要付，表现就是「滑快了就卡」。
 *
 * 而那两个数根本不用它来取：`PointerInputScope` 自带 [PointerInputScope.size]，
 * 同文件的 `onTap` 早就在用 `size.width` 分左中右三个点击区了。
 */
@Composable
fun ZoomableBox(
    zoom: ZoomState,
    onClickLeft: () -> Unit,
    onClickRight: () -> Unit,
    onClickCenter: () -> Unit,
    onZoomChanged: (ZoomState) -> Unit,
    modifier: Modifier = Modifier,
    /** `false` = 这一页不允许手势缩放，只剩滚动 / 翻页。见 `ReaderBottomPanel` 的开关。 */
    zoomEnabled: Boolean = true,
    /**
     * 系统背光的拖动控制器（见 `ReaderBrightness.kt`）。`null` = 不信这一页的手势。
     *
     * 亮度手势**寄生在这一层**、不另挂浮层，理由见 [pinchAndPan]。
     */
    brightness: BrightnessController? = null,
    /**
     * 长按这一页。参数是**长按点在本节点内的横向比例**（0..1），`null` = 不接这个手势。
     *
     * 为什么传比例而不是 `Offset`：双页模式一屏两张图，必须知道用户按的是**哪半张**，
     * 而这一层的本地坐标要换算到整页宽度才可用。比例天然免坐标，也免得调用方再去量宽度
     * （`BoxWithConstraints` 在这个位置是禁用的，见类注释）。
     */
    onLongPress: ((Float) -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    // ⚠️ **必须走 `rememberUpdatedState`**：下面那个 `pointerInput` 的 key 只有 `zoomEnabled`，
    // 而列表项是按 `key = page.index` + `contentType` **复用**的 —— 节点不重启，闭包就会
    // 攥着第一次组合时那个 `page`。表现是「长按第 8 页，存下来的却是第 1 页」。
    val longPress = rememberUpdatedState(onLongPress)

    Box(
        modifier = modifier.background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        val animatedScale by animateFloatAsState(zoom.scale, label = "scale")

        // 关掉缩放时把缩放状态**真值**也归零。`ZoomState` 是每个 item 自己的
        // `remember`，上一轮放大过的话里面还留着 scale = 2f：只强制渲染归 1 倍
        // （下面两行）不够 —— 开关再打开时，`pinchAndPan` 的 `handling` 看的是
        // `zoom.isZoomed`，会照着残值吃掉所有单指拖动，外层锁却已经解开了，
        // 结果就是「图又变回放大的、而且整本划不动」。
        LaunchedEffect(zoomEnabled) { if (!zoomEnabled) zoom.reset() }

        // 渲染层的双保险：开关关闭的瞬间（effect 还没跑到）也按 1 倍画。
        val scale = if (zoomEnabled) animatedScale else 1f
        val pan = if (zoomEnabled) zoom.offset else Offset.Zero

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = pan.x
                    translationY = pan.y
                }
                // ⚠️ 条件性地**增删修饰符**，不是让它条件性生效 —— 永远挂着的 pointerInput
                // 节点仍然是命中测试的候选（同 `blockTouches` 的教训）。
                // 关掉缩放但还接了亮度时这一层仍然要挂：那一支在 `pinchAndPan` 里。
                .then(
                    if (zoomEnabled || brightness != null) {
                        Modifier.pointerInput(Unit) { pinchAndPan(zoom, onZoomChanged, brightness) }
                    } else {
                        Modifier
                    },
                )
                .pointerInput(zoomEnabled) {
                    detectTapGestures(
                        // 只有开着缩放才注册双击。顺带一个好处：注册了 `onDoubleTap` 之后
                        // 单击要等一个 doubleTapTimeout（~300ms）才回调，关掉缩放正好
                        // 把这个延迟也去掉 —— 「点一下收菜单」立刻生效。
                        onDoubleTap = if (zoomEnabled) {
                            {
                                if (zoom.isZoomed) zoom.reset() else zoom.scale = 2f
                                onZoomChanged(zoom)
                            }
                        } else {
                            null
                        },
                        onTap = { position ->
                            if (zoom.isZoomed) return@detectTapGestures
                            val third = size.width / 3f
                            when {
                                position.x < third -> onClickLeft()
                                position.x > third * 2 -> onClickRight()
                                else -> onClickCenter()
                            }
                        },
                        // 长按：见 [onLongPress]。传比例而不是坐标，双页靠它分左右半张。
                        //
                        // ⚠️ 加 `onLongPress` **不会**给单击带来任何额外延迟 —— 它与
                        // `onDoubleTap` 那条路不同：抬手就走 `LongPressResult.Released`
                        // 立刻回调（`TapGestureDetector.kt` 的 `waitForLongPress` 是事件驱动的，
                        // `withTimeout(longPressTimeoutMillis)` 只是「手指一直不抬」的兜底上界）。
                        // 上面那句「单击要等 ~300ms」的成因**只有 `onDoubleTap`**。
                        // 长按成功后它会 `consumeUntilUp()` 并 return，所以不会顺手翻一页。
                        onLongPress = if (onLongPress == null) {
                            null
                        } else {
                            { position ->
                                if (size.width > 0f) {
                                    longPress.value?.invoke(position.x / size.width)
                                }
                            }
                        },
                    )
                },
            content = content,
        )
    }
}

/**
 * 单页：按 [ReaderPage.width] / [ReaderPage.height] 预分配占位（避免加载完布局跳动）。
 *
 * [onClickLeft] / [onClickRight] / [onClickCenter] 对应三个点击区域。
 * 放大状态下**不响应点击翻页** —— 那时候用户的意图是看细节，不是翻页。
 */
@Composable
fun ZoomablePage(
    page: ReaderPage,
    highSpeed: Boolean,
    zoom: ZoomState,
    onClickLeft: () -> Unit,
    onClickRight: () -> Unit,
    onClickCenter: () -> Unit,
    /**
     * `isZoomed` 变化时回调，**把 [ZoomState] 本身交出去**。
     *
     * 交出实例而不是一个布尔，是因为上下滚动模式要「浮起」当前页：浮层是另一个组合出来的
     * 节点，必须和列表项**共享同一个 [ZoomState]** 才能接着用户正在进行的那次捏合，
     * 而不是从头开始。见 `ReaderScreen` 里 `floating` 的说明。
     */
    onZoomChanged: (ZoomState) -> Unit,
    /** 重拉 `act=pages`。一页的所有图片域名都失败时由用户触发。 */
    onReload: () -> Unit,
    modifier: Modifier = Modifier,
    fillHeight: Boolean = false,
    colorFilter: ColorFilter? = null,
    /** `false` = 不允许手势缩放，见 `ReaderBottomPanel` 的开关。 */
    zoomEnabled: Boolean = true,
    /** 系统背光的拖动控制器，见 [ZoomableBox]。 */
    brightness: BrightnessController? = null,
    /** 长按这一页，见 [ZoomableBox]。 */
    onLongPress: ((Float) -> Unit)? = null,
) {
    val aspect = if (page.width > 0 && page.height > 0) {
        page.width.toFloat() / page.height.toFloat()
    } else {
        0.72f
    }

    ZoomableBox(
        zoom = zoom,
        onClickLeft = onClickLeft,
        onClickRight = onClickRight,
        onClickCenter = onClickCenter,
        onZoomChanged = onZoomChanged,
        zoomEnabled = zoomEnabled,
        brightness = brightness,
        onLongPress = onLongPress,
        modifier = modifier
            .fillMaxWidth()
            .then(if (fillHeight) Modifier.fillMaxSize() else Modifier.aspectRatio(aspect)),
    ) {
        PageSlot(page = page, highSpeed = highSpeed, onReload = onReload, colorFilter = colorFilter)
    }
}

/**
 * 双页：一屏并排两页，**共用同一个 [ZoomState]**，缩放 / 拖动作用在整个跨页上。
 *
 * [right] 为 null 时（首屏独占、或页数为奇数的末屏）另一格放等宽 `Spacer`，
 * 让单独那一页保持**半宽贴边** —— 与成对时的版面一致，翻页时图像不会突然变大。
 * 居中的话单页会比相邻屏大一倍，翻页时很跳。
 *
 * ⚠️ `left` / `right` 指的是**页序**（`firstPageOfSpread` / `secondPageOfSpread`），
 * 不是屏幕左右 —— 屏幕左右由 [rtl] 决定。`PageSpread.kt` 那条「页号怎么配对」的
 * 不变量与方向无关，两边不要互相污染。
 */
@Composable
fun ZoomableSpread(
    left: ReaderPage,
    right: ReaderPage?,
    highSpeed: Boolean,
    zoom: ZoomState,
    onClickLeft: () -> Unit,
    onClickRight: () -> Unit,
    onClickCenter: () -> Unit,
    onZoomChanged: (ZoomState) -> Unit,
    onReload: () -> Unit,
    modifier: Modifier = Modifier,
    colorFilter: ColorFilter? = null,
    /** `false` = 不允许手势缩放，见 `ReaderBottomPanel` 的开关。 */
    zoomEnabled: Boolean = true,
    /** 从右往左：同一屏里**页号大的在左边**。见 `ReaderDirection`。 */
    rtl: Boolean = false,
    /** 系统背光的拖动控制器，见 [ZoomableBox]。 */
    brightness: BrightnessController? = null,
    /**
     * 长按这一屏。参数是横向比例 —— 调用方靠它区分按的是**左边还是右边**那一页
     * （屏幕左右与 [rtl] 有关，见调用点）。
     */
    onLongPress: ((Float) -> Unit)? = null,
) {
    ZoomableBox(
        zoom = zoom,
        onClickLeft = onClickLeft,
        onClickRight = onClickRight,
        onClickCenter = onClickCenter,
        onZoomChanged = onZoomChanged,
        zoomEnabled = zoomEnabled,
        brightness = brightness,
        onLongPress = onLongPress,
        modifier = modifier.fillMaxSize(),
    ) {
        Row(Modifier.fillMaxSize()) {
            // 先画的那一格在**左边**。RTL 下同屏页号大的在左，所以顺序反过来。
            // 缺页时那一格留空，单页于是贴边站：从左往右贴左，从右往左贴右。
            val halves = if (rtl) listOf(right, left) else listOf(left, right)
            halves.forEach { page ->
                if (page == null) {
                    Spacer(Modifier.weight(1f).fillMaxSize())
                } else {
                    PageSlot(
                        page = page,
                        highSpeed = highSpeed,
                        onReload = onReload,
                        colorFilter = colorFilter,
                        modifier = Modifier.weight(1f).fillMaxSize(),
                    )
                }
            }
        }
    }
}

/**
 * 一页的内容本身 —— 页码占位或真正的页图。
 *
 * 占位分支在这里而不是在 [ZoomableBox] 里：双页模式下**左右各判各的**，
 * 两半都走同一段逻辑，不需要在外面复制一遍。
 */
@Composable
private fun PageSlot(
    page: ReaderPage,
    highSpeed: Boolean,
    onReload: () -> Unit,
    colorFilter: ColorFilter?,
    modifier: Modifier = Modifier,
) {
    if (imagesSuppressed(LocalWorkMode.current)) {
        // 工作场合模式下「不出图」—— 完全不发请求，只给页码占位
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = "第 ${page.displayNumber} 页",
                color = Color.White.copy(alpha = 0.6f),
            )
        }
    } else {
        // 失败重试 + 等待提示都在里面；**不换图片域名**（域名由设置页决定）
        PageImage(
            page = page,
            highSpeed = highSpeed,
            onReload = onReload,
            colorFilter = colorFilter,
            modifier = modifier,
        )
    }
}

/**
 * 尾页：纯黑 + 居中一行「已经是最后一张了」。
 *
 * ## 它不只是个装饰 ★
 *
 * 上下滚动模式用 `listState.firstVisibleItemIndex` 当页码，而它的定义是
 * 「视口**顶部**落在哪一项」。末页（≈1500px）比视口（≈2400px）矮，于是滚到底时
 * 视口顶部**还落在倒数第二页里**，进度条最多只能报到 `N-1 / N` —— 永远差一页。
 *
 * 加一项垫在后面就能修，但**高度必须够**：设末页高 `H`、视口高 `V`、尾页高 `S`，
 * 滚到底时视口顶部的位置是 `内容总高 + S − V`，要它落进末页需要 `S ≥ V − H`。
 * 只按「和图片一样高」做（`S = H`）在宽扁的末页上会失效（`H < V/2` 时 `H < V − H`）。
 * 所以调用方传的高度是 `max(页高, 视口高)` —— 一定成立。
 *
 * 左右翻页的两种模式没有这个问题（`pagerState.currentPage` 是准的），尾页在那里
 * 纯粹是「到头了」的视觉交代。
 */
@Composable
fun ReaderEndPage(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        // 颜色与 `PageSlot` 的页码占位一致（黑底上的浅灰）
        Text(
            text = "已经是最后一张了",
            color = Color.White.copy(alpha = 0.6f),
        )
    }
}

/**
 * 缩放 / 拖动 / 亮度，**只在必要时消费事件**。
 *
 * ⚠️ 这里不能直接用 `detectTransformGestures` —— 它把单指拖动也当成 pan，
 * 一过触摸阈值就 `consume()` 掉事件，外层的 `LazyColumn` / `HorizontalPager`
 * 拿到的是已消费的事件，**整本漫画就滚不动也翻不了页**。
 *
 * 所以规则是：
 * - 单指 + 未放大 + **不在左侧窄条** → 完全不消费，交给外层滚动 / 翻页
 * - 左侧窄条内的竖直拖动 → 调系统背光，消费（见下）
 * - 双指 → 缩放 + 平移，消费
 * - 已放大后的单指 → 拖动图片，消费（此时外层也被 `userScrollEnabled=false` 锁住）
 *
 * ## 亮度手势为什么长在这一层、不另挂一层浮层
 *
 * 两个都不能选的做法：
 * 1. 与内容层**平级**的浮层 —— Compose 的命中测试遇到顶层兄弟节点命中就停、不再往下走
 *    （`ReaderChrome.kt` 记过这个坑），左侧那 1/4 的**单击翻页**会一起消失，得自己重做一遍点击分区。
 * 2. 挂在根节点用 `PointerEventPass.Initial` 抢先消费 —— 依赖「Initial 通道的消费对 Main 通道
 *    可见」这层跨通道假设，没必要赌。
 *
 * 长在这里则是**已被本项目验证过**的机制：Main 通道按**子 → 父**派发，这一层（叶子）消费 MOVE
 * 必定先于祖先 `LazyColumn` / `HorizontalPager` 的 `DragGestureNode`（就是文档里
 * 「每帧消费 MOVE 会让它转入 `AwaitGesturePickup`」那一条）。顺带把同一层的
 * `detectTapGestures` 也取消了 —— 拖着调亮度不会顺手翻一页。
 *
 * ⚠️ 只消费 MOVE，**绝不消费 DOWN** —— 从窄条里起手的单击必须照常翻页。
 *
 * 夹取范围直接用 [PointerInputScope.size]（这个节点自己的测量尺寸，不受
 * `graphicsLayer` 的变换影响，正是 [ZoomState.clampOffset] 要的那个坐标系）。
 * **不要为了拿这两个数再套一层 `BoxWithConstraints`** —— 见 [ZoomableBox] 的说明。
 *
 * ⚠️ `size` 必须**在手势里现读**，不能在 `awaitEachGesture` 之前先存成局部变量：
 * `pointerInput` 的块在节点 attach 时就启动，那时可能还没测量过，`size` 会是 0。
 * 读在这里则一定是量过的 —— 没有布局就不会有指针事件落到这个节点上。
 */
private suspend fun PointerInputScope.pinchAndPan(
    zoom: ZoomState,
    onZoomChanged: (ZoomState) -> Unit,
    brightness: BrightnessController?,
) {
    awaitEachGesture {
        // requireUnconsumed = false：点击手势会先 consume 掉 down，这里仍要能收到
        val down = awaitFirstDown(requireUnconsumed = false)

        // 亮度只由**起手点**决定要不要参与，与后面几帧无关，所以这里先定死。
        val onBrightnessStrip = brightness != null &&
            down.position.x <= size.width * BRIGHTNESS_STRIP_FRACTION
        val slop = viewConfiguration.touchSlop
        // 0 = 还没定，1 = 接管了，2 = 让给别人（横向拖动 / 双指）。
        var brightnessDrag = 0

        var event: PointerEvent
        do {
            event = awaitPointerEvent()

            val pressedCount = event.changes.count { it.pressed }
            val twoFingers = pressedCount >= 2

            if (onBrightnessStrip && brightnessDrag != 2) {
                val change = event.changes.firstOrNull { it.id == down.id }
                if (change != null && change.pressed) {
                    val dy = change.position.y - down.position.y
                    val dx = change.position.x - down.position.x
                    if (brightnessDrag == 0) {
                        // 纵向先过阈值 = 调亮度；横向先过 = 翻页 / 切屏的手势，
                        // 那这一整个手势都不再碰亮度（双指同理）。
                        brightnessDrag = when {
                            twoFingers -> 2
                            abs(dy) > slop && abs(dy) > abs(dx) -> 1
                            abs(dx) > slop -> 2
                            else -> 0
                        }
                        if (brightnessDrag == 1) brightness?.begin()
                    }
                    if (brightnessDrag == 1) {
                        brightness?.drag(dy, size.height.toFloat())
                        change.consume()
                        continue
                    }
                }
            }

            // ⚠️ 「要不要吃单指拖动」和「往上汇报的 isZoomed」**必须是同一个判据**。
            // 一度写成 `scale > 1f` 配 `isZoomed = scale > 1.01f`，两者差一点点 ——
            // 捏合收尾时 scale 落在 (1, 1.01] 是完全正常的，那会变成
            // 「外层滚动已经解锁（userScrollEnabled = true）、但这一页仍然吃掉所有
            // 单指拖动」：整本划不动，而屏幕上又看不出任何缩放。
            // 现在两边都直接读 `zoom.isZoomed`，**只此一处判据**。
            val handling = twoFingers || zoom.isZoomed
            if (!handling) continue        // 单指未放大 —— 让事件流过去

            val zoomChange = event.calculateZoom()
            val panChange = event.calculatePan()
            val wasZoomed = zoom.isZoomed

            zoom.scale = (zoom.scale * zoomChange).coerceIn(1f, MAX_SCALE)
            // 没到缩放阈值就直接归位到**恰好 1f**，别留一个小数点后两位的残值
            if (!zoom.isZoomed) zoom.scale = 1f

            if (!zoom.isZoomed) {
                zoom.offset = Offset.Zero
            } else {
                zoom.offset += panChange
                zoom.clampOffset(size.width.toFloat(), size.height.toFloat())
            }
            if (wasZoomed != zoom.isZoomed) onZoomChanged(zoom)

            // 只消费真正动过的指针，别把静止的也吃掉
            event.changes.forEach { if (it.position != it.previousPosition) it.consume() }
        } while (event.changes.any { it.pressed })

        if (brightnessDrag == 1) brightness?.end()
    }
}
