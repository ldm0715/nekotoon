# 详情页「回到首页」按钮

## 做了什么

详情页顶栏加一个 🏠 图标，一步退回首页。

## 为什么需要

详情页可以被**叠很多层**：

- 点了「热门推荐」再点推荐，就是 详情 → 详情 → 详情 …
- 从标签点进搜索、从搜索点进详情，也会叠；
- 从书架/下载/浏览记录点进来的，弹回 tab 层时露出的是**那个 tab**，不是首页。

这些情况下连按返回键爬回首页要好几次，而且用户根本不知道自己叠了几层。

## 实现要点

`AppNav.kt` 里那个 lambda 做了两件事，**缺一不可**：

```kotlin
onBackToHome = {
    scope.launch { pagerState.animateScrollToPage(HOME_PAGE) }  // ① tab 层切回首页
    navController.popBackStack(Routes.SHELL, inclusive = false) // ② 一次弹掉所有二级页
},
```

- **① 不能省。** tab 层（`HorizontalPager`）在 `NavHost` **之下**、不属于导航栈，
  所以 `popBackStack` 只弹二级页、不碰 tab。只做 ② 的话，从书架点进详情再点 🏠，
  落回的还是书架。
- **② 的语义正好是「全清」。** `Routes.SHELL` 是 `startDestination`（一个全屏透明的空壳），
  `inclusive = false` 就是「压在它之上的全弹掉」，不管叠了几层。
- 用 `animateScrollToPage` 而不是 `scrollToPage`：pager 在 `NavHost` 之下、始终在组合里，
  二级页出场的那 240ms 里会被看见，瞬移会像画面被切了一下。同 `BackHandler` 里那处的做法。

**按钮无条件显示**，和同排的下载/收藏不一样 —— 后两个要等详情读出来才能构造记录，
而 🏠 的用途是「从任意深度一次出来」，详情**没**加载出来时（转圈 / 报错）恰恰是最想
一键脱身的时候，这时候把它藏掉等于没有。

## 别踩回去

1. **别把它做成「只 pop 一层」**，那就和返回键没区别了。要点是 `popBackStack(SHELL)` 的全清语义。
2. **别只做 pop 不做 pager 切换**，理由见上。
3. **别顺手把按钮塞进 `state.detail?.let { … }`** —— 那是详情加载完才显示的块。
4. 它**只加在详情页**。搜索页、阅读器目前没有这个按钮，需要的话再单独加，
   不要为了复用把 `AppTopBar` 改成多 leading 槽位。

## 验收清单

**通过的样子**

- 详情页顶栏右上角有一个 🏠，在**加载中和报错态也在**。
- 首页 → 点作品 → 详情 → 点推荐 → 详情 → 点 🏠 → **直接回到首页**（一次点击，不是两次）。
- 书架 tab → 点作品 → 详情 → 点 🏠 → 回到**首页**（不是书架）。
- 点 🏠 时 tab 层是滑过去的，不是瞬移。

**失败的样子**

| 现象 | 大概是什么 |
|---|---|
| 点 🏠 回到上一个 tab（书架/下载），不是首页 | 漏了 `animateScrollToPage(HOME_PAGE)` |
| 只退了一层 | 用了 `popBackStack()` 而不是 `popBackStack(SHELL, inclusive = false)` |
| 详情转圈 / 报错时看不到 🏠 | 按钮被写进了 `state.detail?.let { … }` |
| 点 🏠 时 tab 层画面被切了一下 | 用了 `scrollToPage` 而不是 `animateScrollToPage` |
