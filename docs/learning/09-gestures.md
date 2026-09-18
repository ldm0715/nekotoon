# 09 · 手势

> 这一篇讲一个**让整个阅读器滑不动**的坑，以及 Compose 事件机制的底层逻辑。

## 一、先理解：一个触摸事件经过了什么

### 触摸事件的三个阶段

```
手指按下
   ↓
① 分发（Dispatch）  —— 从外到内，找到"谁被点到了"
   ↓
② 处理（Consume）   —— 命中的节点决定"这个事件我要不要"
   ↓
③ 冒泡（Bubble）    —— 如果没人消费，事件向上冒给父节点
```

**关键概念是「消费（consume）」**：一个节点处理完事件后**标记它已被消费**，
父节点就知道「这个事件已经有人管了，我不用再处理」。

### 为什么要有「消费」

否则一次滑动会同时被多个组件响应：图片想拖动，列表想滚动，两者打架。

举例：`Button` 里的 `Text` 和 `Button` 都会收到点击事件。
如果没人消费，点一下按钮可能会触发好几层逻辑。

`detectTapGestures` 内部就有一行 `down.consume()` ——
这就是为什么点按钮不会同时触发父容器的点击。

---

## 二、Compose 里的 `pointerInput`

处理手势要加 `Modifier.pointerInput`：

```kotlin
Modifier.pointerInput(Unit) {
    // 这个 lambda 是 suspend 的，运行在一个专门的协程里
    detectTapGestures(onTap = { offset -> ... })
}
```

**第一个参数是 key**：key 变了会**取消旧的手势处理、重新启动**。
写 `Unit` 表示「一直不重启」。

```kotlin
Modifier.pointerInput(Unit) { ... }        // 只初始化一次
Modifier.pointerInput(zoomState) { ... }   // zoomState 变了就重启
```

> ⚠️ 如果 Lambda 里用到了外部变量但 key 是 `Unit`，那个变量会被**闭包捕获**，
> 永远是最初那个值。注意区分「捕获引用」和「捕获值」——
> Kotlin 捕获的是变量本身，所以如果是 `var` 或者对象属性，读到的是最新的。

---

## 三、常用手势检测器

### `detectTapGestures` —— 点击类

```kotlin
detectTapGestures(
    onPress = { offset -> ... },        // 按下
    onTap = { offset -> ... },          // 单击
    onDoubleTap = { offset -> ... },    // 双击
    onLongPress = { offset -> ... },    // 长按
    onPress = { ... }
)
```

**`onDoubleTap` 存在时，`onTap` 会延迟到确认「不是双击」之后才触发** ——
这是库内部处理的，不用自己写定时器。

### `detectDragGestures` —— 拖动

```kotlin
detectDragGestures { change, dragAmount ->
    offset += dragAmount
    change.consume()
}
```

### `detectTransformGestures` —— 缩放 + 旋转 + 平移

```kotlin
detectTransformGestures { centroid, pan, zoom, rotation ->
    scale *= zoom
    offset += pan
}
```

---

## 四、★ 本项目踩的坑：`detectTransformGestures` 吞掉单指拖动

### 现象

阅读器里：

- **双指缩放是好的**（能放大、能缩小）
- **但上下滚动、左右翻页完全没反应**

看起来像「翻页坏了」，其实两者是同一个原因。

### 原因

`detectTransformGestures` 内部逻辑（简化）：

```kotlin
awaitEachGesture {
    awaitFirstDown(requireUnconsumed = false)
    do {
        val event = awaitPointerEvent()
        val zoomChange = event.calculateZoom()
        val panChange = event.calculatePan()      // ← 单指拖动也算 pan！
        if (pastTouchSlop) {
            onGesture(centroid, panChange, zoomChange, rotationChange)
            event.changes.forEach { if (it.positionChanged()) it.consume() }   // ← 消费掉了
        }
    } while (...)
}
```

**问题在 `calculatePan()`：单指拖动也会产生 pan 变化。**
所以手指一滑，它就认为「用户要拖动这张图」，然后 `consume()` 掉事件。

外层 `LazyColumn` / `HorizontalPager` 收到的是**已被消费**的事件 → 不滚动。

### 修法：只在必要时消费 ★

自己写手势循环，**消费规则改成有条件的**：

```kotlin
// 本项目 ui/reader/ZoomablePage.kt
private suspend fun PointerInputScope.pinchAndPan(...) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        var event: PointerEvent
        do {
            event = awaitPointerEvent()

            val pressedCount = event.changes.count { it.pressed }
            val handling = pressedCount >= 2 || zoom.scale > 1f
            if (!handling) continue        // ★ 单指未放大 —— 让事件流过去

            // 到这里才真的处理，才消费
            val zoomChange = event.calculateZoom()
            val panChange = event.calculatePan()
            ...
            event.changes.forEach { if (it.position != it.previousPosition) it.consume() }
        } while (event.changes.any { it.pressed })
    }
}
```

最终的规则：

| 手势 | 行为 |
|---|---|
| 单指 + 未放大 | **完全不消费** → 外层正常滚动/翻页 |
| 双指 | 缩放 + 平移，消费 |
| 已放大 + 单指 | 拖动图片，消费 |

> **通用原则**：处理手势时，**在你真正决定要接管之前不要消费事件**。
> 消费是「我负责了，别人别管」的意思，早消费会剥夺外层组件的正常行为。

### 配套：放大时锁住外层滚动

光「不消费」还不够 —— 放大之后用户单指拖动想移动图片，
但外层列表也会跟着滚。所以要显式锁住：

```kotlin
LazyColumn(
    userScrollEnabled = !zoomed,      // 有页面被放大时禁用滚动
) { ... }

// 缩放的页面通过回调把状态传上去
ZoomablePage(onZoomChanged = { zoomed = it })
```

---

## 五、自己写手势循环：`awaitEachGesture` 的作用

```kotlin
awaitEachGesture {
    // 这里是「一次完整手势」的作用域：
    // 从第一根手指按下开始，到所有手指抬起结束
}
```

它和 `awaitPointerEventScope` 的区别：`awaitEachGesture` 自动处理
「上一轮手势结束后重新等下一次」，不用自己写循环。

### 一次手势里的常用动作

```kotlin
awaitEachGesture {
    // 等第一根手指按下（requireUnconsumed=false 表示"别人消费过的我也要"）
    val down = awaitFirstDown(requireUnconsumed = false)

    do {
        val event = awaitPointerEvent()        // 等下一个事件

        // 计算这一帧的缩放/平移量
        val zoom = event.calculateZoom()       // 单指时恒为 1.0
        val pan = event.calculatePan()         // 单指时也有值

        // 指针数量
        val count = event.changes.count { it.pressed }

        // 判断手指是否移动了
        it.position != it.previousPosition

        // 消费事件
        it.consume()

    } while (event.changes.any { it.pressed })    // 还有手指按着就继续
}
```

### 关于 `requireUnconsumed`

```kotlin
awaitFirstDown()                            // 默认 true：别人消费过我就要
awaitFirstDown(requireUnconsumed = false)   // 消费过我也要
```

**什么时候需要 `false`**：同一个节点上有**多个** `pointerInput` 时。
本项目 `ZoomablePage` 上挂了两个：

```kotlin
.pointerInput(Unit) { pinchAndPan(...) }        // 缩放
.pointerInput(Unit) { detectTapGestures(...) }  // 点击
```

而 `detectTapGestures` 会 `consume()` 掉 down 事件。
如果缩放的那个用默认的 `requireUnconsumed = true`，它就永远收不到 down，
整个缩放失效。

**所以这里必须写 `requireUnconsumed = false`。**

---

## 六、按位置区分点击区域

阅读器需要「点左边上一页、点右边下一页、点中间切换控制栏」：

```kotlin
detectTapGestures(
    onTap = { position ->
        if (zoom.isZoomed) return@detectTapGestures   // 放大时不翻页
        val third = size.width / 3f
        when {
            position.x < third -> onClickLeft()
            position.x > third * 2 -> onClickRight()
            else -> onClickCenter()
        }
    },
)
```

- `position` 是相对这个组件的坐标
- `size` 是这个组件的尺寸（`IntSize`）
- `size.width / 3f` 要转成 `Float` 才能和 `position.x` 比

> **放大状态下不响应点击翻页** —— 那时用户的意图是看细节，不是翻页。
> 这类「模式相关的行为」值得显式写出来。

---

## 七、`Modifier` 上挂手势的顺序

```kotlin
Modifier
    .graphicsLayer { ... }              // 变换（缩放/平移）
    .pointerInput(Unit) { pinchAndPan(...) }
    .pointerInput(Unit) { detectTapGestures(...) }
```

⚠️ **`graphicsLayer` 放在 `pointerInput` 之前**。

因为 `pointerInput` 的坐标是**它自己所在层的坐标**。
如果 `graphicsLayer` 在前面，手势坐标会被变换矩阵影响；
放在后面则不受影响。本项目需要「缩放后的图上也能正确响应手势」，
所以让 `graphicsLayer` 先应用。

---

## 八、本项目里的位置

| 文件 | 看什么 |
|---|---|
| `ui/reader/ZoomablePage.kt` | 完整的自定义手势循环、`ZoomState`、点击区域 |
| `ui/reader/ReaderScreen.kt` | `userScrollEnabled = !zoomed` 的锁定逻辑 |
| `ui/nav/PageChrome.kt` | `blockTouches()`：「条件性**增删修饰符**，不是条件性生效」的范例 |
| `ui/common/GestureIsolation.kt` | 让**一块区域**独吞横向手势（嵌套滚动 + 指针两层一起堵） |
| `ui/common/TabPager.kt` | 页内 tab 的「点 / 滑」双向同步，以及「路过 ≠ 访问」 |

> 📌 横向手势在两个可滚容器之间怎么仲裁、以及为什么「只堵嵌套滚动」会漏掉一半，
> 见 [03 · 布局与列表](03-layout-and-lists.md) 的「横滑 pager 套横向列表：手势归谁」。

## 延伸

- [Compose 手势](https://developer.android.com/develop/ui/compose/touch-input/pointer-input/understand-gestures)
- [指针输入与事件传播](https://developer.android.com/develop/ui/compose/touch-input/pointer-input)
