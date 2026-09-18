# Android 开发学习笔记

> 这套文档是**在 wnacgReader 这个项目里实际用到的** Android 开发知识。
> 不是通用教程 —— 每个概念都会指到本项目的具体文件，说明它在哪儿、为什么这么用。
>
> 面向**第一次写 Android 应用**的人。

## 怎么读

不必按顺序从头读到尾。按你的目的挑：

### 第一组：先把项目跑起来（建议按顺序）

| # | 文档 | 一句话 |
|---|---|---|
| 01 | [构建系统](01-build-system.md) | JDK / Gradle / AGP / Android SDK 各是什么，谁管谁；为什么需要 wrapper |
| 02 | [Compose 基础](02-compose-basics.md) | 声明式 UI、`@Composable`、重组、状态与 `remember`，**`remember` 缓存派生值的陷阱** |

### 第二组：理解界面是怎么搭出来的

| # | 文档 | 一句话 |
|---|---|---|
| 03 | [布局与列表](03-layout-and-lists.md) | Modifier 链、常用布局、`LazyColumn`/`Grid`/`Pager`，嵌套滚动容器的崩溃陷阱，以及「下拉刷新要求内容可滚动」 |
| 04 | [主题与 Material 3](04-theme.md) | ColorScheme、Shapes、**为什么有些组件不听你的主题（M3 token 体系）**、`CompositionLocal` |
| 05 | [导航与 ViewModel](05-navigation-and-viewmodel.md) | 页面怎么跳、路由怎么定义、ViewModel 是什么、为什么需要 Factory、**多个页面共享一个 VM** |

### 第三组：数据从哪来、怎么流到界面

| # | 文档 | 一句话 |
|---|---|---|
| 06 | [协程与状态流](06-async-state.md) | `suspend`、`StateFlow`、`collectAsStateWithLifecycle`、为什么不能阻塞主线程 |
| 07 | [网络](07-networking.md) | OkHttp / Retrofit / 拦截器 / 自定义 DNS，为什么不能用 HTTP 状态码判断业务错误，**什么时候该重试（一个会自锁的设计）** |
| 08 | [图片加载](08-images.md) | Coil、请求尺寸为什么至关重要、内存/磁盘缓存 |

### 第四组：平台与交互细节

| # | 文档 | 一句话 |
|---|---|---|
| 09 | [手势](09-gestures.md) | 指针事件、事件冒泡与 `consume()` —— 一个让阅读器整个滑不动的坑 |
| 11 | [Android 平台](11-platform.md) | Activity、Manifest、edge-to-edge、系统栏图标 |
| 12 | [测试与调试](12-testing-debugging.md) | JVM 单测、adb / logcat、**怎么证明「什么都没发生」**、**调试本身会触发服务端限速**、反编译看库的真实 API |

### 第五组：把数据留下来、把任务放到后台

| # | 文档 | 一句话 |
|---|---|---|
| 10 | [本地存储](10-storage.md) | DataStore Preferences、大文件放哪、备份排除 |
| 13 | [Room 数据库](13-room.md) | Entity / DAO / Migration、KSP 注解处理、SQLite 版本坑 |
| 14 | [后台任务与 WorkManager](14-background-work.md) | 可保证完成的后台任务、WorkerFactory 注入、断点续传的粒度 |

## 约定

- 文档里的代码都来自本项目，但**刻意做了删减**，只留跟知识点相关的部分
- 标 ★ 的是**踩过坑**的地方，通常是「按直觉写会出错」
- 每篇结尾有「本项目里的位置」，列出相关源文件

## 相关文档

- [`../implementation-plan.md`](../implementation-plan.md) —— 项目当前的架构与技术选型
- [`../changes/`](../changes/README.md) —— 每次改动做了什么、为什么
