# 换显示级别后封面/页图不重画

## 症状

当前是**原图**档，去 设置 → 显示级别 切成**马赛克**，回到主页：

- **作品标题变了**（变成「作品 #id」）
- **封面图纹丝不动** —— 还是清晰的原图

## 排查（先分清是哪一半坏了）

标题和图片由**同一个** `LocalWorkMode` 在管，所以「标题变了、图没变」这一条直接把
问题切成了两半：**模式传下去了，坏在图片层**。

临时加了两行日志（已删）实测确认：

```
nav workMode=MOSAIC                     ← 顶部：值确实变了
ret mode=MOSAIC hc=… size=RealSizeResolver(size=Size(width=Pixels(px=24), …)) scale=FIT
ret mode=MOSAIC hc=… size=RealSizeResolver(size=Size(width=Pixels(px=24), …)) scale=FIT
…
```

也就是说：

- ✅ `LocalWorkMode` 完整传到了叶子（`AlbumCover` / `ReaderPageImage`）
- ✅ `workSafeImageModel` 为每一张图都建出了**正确的新请求**（24×24 + `Scale.FIT`）
- ❌ **Coil 收到了正确请求，却没把新图画出来**

> ⚠️ 这两行日志的教训值得记：**"切了没反应"不一定是"参数没传下去"。**
> 先找一对「同一个状态管着、但表现不同」的东西（这里是标题 vs 图），
> 一眼就能把范围砍一半，比通读代码快得多。

## 根因：内存缓存命中上一张原图

请求本身是对的，但 Coil 的内存缓存按 `(data, size, transformations, extras…)` 找条目，
这条路径上**两种模式落到了同一个条目**里 —— 于是它直接拿上一张按显示尺寸解码好的原图
画了出来，新的 24px 小图压根没被解出来。

（结论是从"请求正确 + 画面不变"推出来的，配合 `MemoryCacheService.newCacheKey`
里确实拼了 `Options.size` 这一点。**没有**逐字节验证 Coil 内部的 key 计算。）

## 改了什么

### 1. 两种模式的缓存条目**明确分开**

`workSafeImageModel` 里加：

```kotlin
builder.memoryCacheKeyExtras(mapOf("workMode" to mode.name))
```

> **这和项目原有的「不要设 `memoryCacheKey`」不冲突。**
> 那条说的是别**取代**默认 key —— 取代了两种模式就会共用一条内存条目，
> 把 24px 的马赛克位图当成正常图放大渲染（`WorkSafe.kt` 底部那段注释就是讲这个）。
> `memoryCacheKeyExtras` 是**追加**在默认 key 后面的，方向正好相反。

### 2. 换档时**重建**图片节点

`AlbumCover` 和 `ReaderPageImage` 的图片外面各包一层 `key(mode)`：

```kotlin
key(mode) {
    AsyncImage(model = workSafeImageModel(coverUrl), …)
}
```

不再指望 Coil 自己认出"这个请求变了、要重画"。显示级别是**低频操作**，
重建一次的代价无所谓；换来的是确定性。

**两处都要**：一个是让缓存别捣乱，一个是让渲染别偷懒。少任何一处都可能又出现
"请求对了但画面没动"。

## 别踩回去

1. **`memoryCacheKeyExtras` 那行不要删。** 删了就是两种模式共用缓存条目。
2. **`key(mode)` 不要"优化"掉** —— 它不是冗余，是这次修复的另一半。
3. **别把 `memoryCacheKeyExtras` 和 `memoryCacheKey` 搞混**，理由见上。
4. **新增展示图片的组件时，这两件事都要做**（走 `workSafeImageModel` + 外面包 `key(mode)`）。
   目前只有 `AlbumCover` 和 `ReaderPageImage` 两处 —— 而 `WorkSafeGuardTest`
   正好守着这个白名单，新增第三处会被它拦下来。

## 验收清单

**通过的样子：**

1. 原图档 → 切成马赛克 → 回主页：**封面立刻变成糊的**，标题是「作品 #id」。
2. 再切回原图：封面恢复清晰。
3. 同上走一遍**详情页**（大图 + 内容预览九宫格）和**书架**。
4. 阅读器里切一次显示级别 → 页图跟着变。
5. 切到「不出图」再切回来：图能正常恢复。

**失败的样子：**

- 标题变了但封面还是清晰的 → `memoryCacheKeyExtras` 或 `key(mode)` 被删了。
- 封面变成马赛克了，但第二次切回去要等很久 → 正常（要重新解码原图），不是 bug。
- 切换后封面**空白**且一直不恢复 → `key(mode)` 里重建时请求参数丢了。
