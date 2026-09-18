# 分类页：换条件被静默丢掉 + 点一级分类不该改条件

分类 tab 的两个问题，一个是有真 bug，一个是交互设计错了。

## 症状

1. 点二级子分类，**列表不变**，一直停在「全部分類」
2. 点一级分类（「同人誌」这种）会直接把列表刷成该分类

## 根因一：`AlbumsPager.refresh()` 把换条件的动作丢掉了

```kotlin
fun refresh() {
    if (_state.value.loading) return   // ← 元凶
    ...
}
```

用户的操作序列是：打开选择器 → 点一级分类「同人誌」展开子项 → 点子分类「漢化」。

点「同人誌」时（旧行为）已经发起了一次加载；紧接着点「漢化」，
`loading` 还是 `true` → **`refresh()` 直接 return**。
结果 `_selectedCateId` 变了、但列表根本不重拉，界面停在旧条件的结果上。

**请求被限速时必然撞上**：首屏迟迟不返回，`loading` 长时间为 `true`，
于是**怎么点都没反应** —— 这就是「一直都是全部分類」的由来。

> 顺带解释初始为什么是「全部分類」：服务端把 `{id: 0, name: "全部分類"}`
> 放在 `category_tree` 的树顶（`docs/api.md`），`cate_id=0` 就是不过滤。

### 改法

换成**版本号作废旧请求**，而不是「有请求在飞就 return」：

- `refresh()` 让 `generation` 自增，并**取消**首页面的在飞请求
- 每次加载记下发起时的 `gen`，返回时对不上就整段丢弃
- `CancellationException` 单独 catch 后重抛 —— 取消不是失败，
  写状态会把新条件的结果顶掉

`AlbumsPager` 是**首页 / 分类 / 搜索 / 排行四个页面共用**的，
所以那条早退影响的不止分类页。

新增 `AlbumsPagerTest` 钉住：上一个请求还挂在网络上时换条件，loader 必须被再次调用。

## 根因二：点一级分类等于改筛选条件

`CategoryColumns` 里：

```kotlin
if (node.subs.isEmpty()) onSelect(node.id, true)
else                     onSelect(node.id, false)   // ← 有子类也照样改条件
```

一级分类是个**分组**，不是可选项 —— 用户真正想要的是「同人誌 · 漢化」这种
带语言的二级条件。点它顺手改条件，只会让列表白刷一次、还看不出为什么。

### 改法

点左栏**只换右栏**，不动条件、不关弹层。**例外**是没有子项可展开的那些
（「全部分類」`id=0`，以及少数本身不带子项的一级分类）—— 它自己就是最终条件，
点了就选中并关闭，否则用户没有任何办法回到「全部分類」。

因为「不关弹层」这条路径没了，`onSelect` 的第二参数 `closeSheet` 也随之删掉。

## 顺带清掉的一处死状态

`BrowseViewModel` 暴露了 `selectedTop: StateFlow<CategoryNode?>`，但**没有任何 UI 读它**。
而 `loadTree()` 加载完还会 `selectTop(tree.first())` —— 既多余（`tree.first()` 就是
`{id:0, 全部分類}`，和 `_selectedCateId` 的初值 0 一样），又脆弱（依赖树的第一项恰好是全部分類）。

`selectedTop` / `selectTop` 一并删除，初始条件直接就是 `0`。

## 测试

73 条 JVM 单测通过（新增 `AlbumsPagerTest` 2 条）。
