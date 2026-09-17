# Phase 0–3 落地

> 2026-09-17 · 从空目录做到「能浏览、能搜索、能完整读一本漫画」

## 范围

| 阶段 | 内容 |
|---|---|
| Phase 0 | 工程骨架、Gradle wrapper、Version Catalog |
| Phase 1 | DoH / 线路池 / 图片域名替换 / Retrofit / 统一错误处理 |
| Phase 2 | 首页 / 分类 / 搜索 / 排行 / 详情 |
| Phase 3 | 阅读器（双模式 / 缩放 / 点击区域 / 高速模式） |

代码量：约 4400 行 Kotlin。

---

## 一、工程与构建

- 单模块 `app/`，包名 `com.wnacgreader.app`
- `minSdk 26` / `targetSdk 36` / `compileSdk 36` / `buildToolsVersion "36.0.0"`
- Gradle wrapper **8.14.3**，`distributionUrl` 指向腾讯镜像
- **AGP 8.13.2** / **Kotlin 2.3.21** / Compose BOM **2026.06.01**
- 依赖用 Version Catalog（`gradle/libs.versions.toml`）集中管理
- 仓库顺序：阿里云镜像在前，`google()` / `mavenCentral()` 在后
- 依赖注入用**手写 `AppContainer`**，不用 Hilt —— 避免 KSP 注解处理
  给首次 CLI 构建引入失败面

### 三个「不能升到最新」的坑 ★

AAR metadata 里的 `minCompileSdk` / `minAgpVersion` 卡住的，实测值：

| 库 | 最新版要求 | 本项目能用的最高 |
|---|---|---|
| `androidx.compose.foundation` | 1.12.0 要求 **compileSdk 37 + AGP 9.1** | BOM `2026.06.01`（foundation 1.11.4） |
| `io.coil-kt.coil3` | 3.6.0+ 要求 compileSdk 37 | **3.5.0** |
| `com.squareup.okhttp3` | 5.5.0 要求 compileSdk 37 | **5.4.0** |

**排查方法**（比反复试构建快得多）：直接读 AAR 里的
`META-INF/com/android/build/gradle/aar-metadata.properties`，里面有
`minCompileSdk` 和 `minAgpVersion`。

⚠️ **KMP 库要看 `-android` 变体**（`foundation-android`、`coil-compose-android`）——
主构件的 `.aar` 里没有这个文件，会误判成「没要求」。

想升级这三者，必须整体迁到 **AGP 9.x + compileSdk 37**（需装 `platforms;android-37.0`），
Kotlin / KSP 也要一起动。

### 其它构建坑

- **`material3` 1.4 起不再传递依赖图标库**，但 `NavigationBarItem` 必须有 icon。
  只加 `material-icons-core`（BOM 管版本），**不要** `material-icons-extended`（多 ~10MB）。
- `packaging { resources.excludes }` 要排掉 `META-INF` 下的重复 license 文件，否则打包失败。
- 本机 `dl.google.com` 时通时断，镜像优先是必要的。
- **`src/android` 之外的 `app/src/main/res` 目录布局**：没有 `mipmap`，
  `AndroidManifest` 刻意不写 `android:icon`，用系统默认图标。

### 环境

见 [`../implementation-plan.md`](../implementation-plan.md) 的「前置条件」一节。
关键一条：**AGP 8.x 不认 `android-36.1` 这个目录名**，只找 `platforms/android-36`，
找不到直接构建失败且**不会自动下载**（没有 cmdline-tools 时）。

---

## 二、网络层

### 2.1 DoH —— 原计划的前提被实测推翻 ★

原计划写的是「必须内置 DoH 才能稳定可用」，**不成立**：

| 端点 | 结果 |
|---|---|
| `1.1.1.1` / `8.8.8.8` / `dns.google` | ❌ **全部超时** |
| `dns.alidns.com` / `doh.pub` / `doh.360.cn` | ✅ 可达 |
| 系统 DNS 解析 `api.wnacg*.date` / `qy0.ru` | ✅ 正常 |
| 干净解析器（alidns DoH）解析 `img5.wnacg.download` | ❌ **NXDOMAIN（rcode=3）** |

关键在最后一条：`*.wnacg.download` **不是被污染成假 IP，而是在 DNS 里根本不存在** ——
DoH 也拿不到任何东西。而真正要用的域名，系统 DNS 就能解析。

**所以 `DohDns` 的顺序反过来了：系统 DNS 优先，DoH 逐个端点兜底。**

实现要点：

- 用 RFC 8484 的 **DNS wire format**（`application/dns-message`），不依赖某家的 JSON 方言
- 端点可运行时替换（存 DataStore）
- 结果带 TTL 缓存
- 解析 DoH 端点自身用**独立的 bootstrap client**（不挂 `DohDns`），否则死循环
- 同一份 `DohDns` 同时挂在 API 的 OkHttpClient **和** Coil 的 ImageLoader 上

### 2.2 图片域名替换 —— 规则修正 ★

原计划只说了「替换 host」，**实际规则是：换基域、保留 subdomain**。

```
//img5.wnacg.download/data/3849/90/001.webp?verify=…
  └sub┘└──── base ────┘
→ https://img5.qy0.ru/data/3849/90/001.webp?verify=…      ✅ 200 / 572788B
→ https://img1.wnimg1.cfd/data/3849/90/001.webp?verify=…  ✅ 同样 572788B
```

⚠️ `app_config.domains.img` 里是**裸域名**，**不能直接当 host 用** ——
裸 `wnimg1.cfd` 解析失败。必须拼成 `{原subdomain}.{裸域名}`。

⚠️ **绝不从 URL 里正则抠页号** —— 页号位数不固定
（`aid=385414` 是 `0001.webp`，`aid=384990` 是 `001.webp`），页号一律用数组下标。

### 2.3 线路管理

- 4 条本地种子 ∪ 服务端下发，去重后并发探测 RTT，选最快，失败切下一条
- 冷启动顺序：种子 → 探测 → 连上 → `app_config` → 合并 → 重新探测 → 持久化
- `app_config` 的 `payload` 是**一个 JSON 字符串**，需要二次解析
- `ApiException` **故意不继承 `IOException`** ★ ——
  线路切换靠捕获 `IOException` 判定「这条线路坏了」，业务错误换线路也没用，
  不该触发切换。Retrofit 的 `HttpException` 同理（表示 action 不存在，多半是参数名写错）。

### 2.4 限速

上游在 Cloudflare 后面，速率限制**未验证**（`reader-api.md` §10 有意不做压测），
按保守值实现：API 全局并发 ≤ 4、同域名间隔 ≥ 200ms；图片并发 ≤ 4、不做同域名间隔。

---

## 三、浏览与详情

- 首页 `/` 分类 `/` 列表 `/` 搜索 `/` 排行榜 `/` 详情
- 分页加载、加载态、错误态（带重试）
- Coil 接入，走同一个 OkHttpClient（复用 DoH 与线路逻辑），封面过 `ImageHostMapper`
- **搜索参数是 `kw` 不是 `q`**，响应体里的 `"q":""` 是误导字段
- **`albums` 不支持排序**，接口固定按最新优先
- **`ranking` 的 `type` 传错会静默回退**，不报错 —— 所以 UI 只允许枚举值
- 分类**动态取树**，不写死 ID 表

---

## 四、阅读器

- 两种模式，**共享同一个页索引**，切换时位置保持
- 上下滚动用 `LazyColumn`，左右翻页用 `HorizontalPager`
- 双指缩放、双击缩放、放大后拖动；放大时锁住外层滚动
- 点击区域（左/中/右）：左右翻页模式下生效；上下滚动模式只有中间切换控制条
- 原图 / `lq` 低画质切换（高速模式）
- 每页按 `w`/`h` 预分配占位，Coil 拿到精确目标尺寸后下采样
- **每次进阅读器都重拉 `act=pages`** —— `verify` 按天轮换，URL 不可长期缓存；
  图片文件本身可以缓存

---

## 五、验证

### 已用 JVM 单测覆盖（18 个用例，全部通过）

不需要设备就能验的部分优先写：

- 图片域名替换的**全部边界**：subdomain 保留、裸域名拼接、3/4 位页号不被改写、
  verify 原样保留、已换过的 URL 不重复替换、候选列表生成
- `kw` 参数不会被写成 `q`
- 信封 `code != 0` 抛 `ApiException`

### 真机验证（OPPO PKG110）

决定性证据（logcat，`tag=Http`）：

```
--> GET https://api.wnacgapp1.date/?ctl=api&act=detail&aid=385414   <-- 200
--> GET https://api.wnacgapp1.date/?ctl=api&act=pages&aid=385414    <-- 200
--> GET https://webp.qy0.ru/data/3854/14/0001.webp.w1280.webp?verify=…
    <-- 200 (519ms, 136188-byte body)
```

- 4 条种子线路并发探测，**全部 200**
- 探测到 `wnapi3/4/5` 三条**服务端下发的线路** → 证明 `app_config` 二次解析打通
- 图片从**替换后的域名**（`qy0.ru`）拉取成功，字节数真实 → 证明 `ImageHostMapper` 打通
- 页面按 1→13 顺序几张几张地加载，并发受限 → 懒加载生效

### 回归基准样本

| aid | 特点 |
|---|---|
| `385414` | 67 页，页号 **4 位**，`tags` 为空 |
| `384990` | **495 页**，页号 **3 位**，`tags` 有值 —— 同时覆盖长列表与页号位数两个边界 |

---

## 六、这个阶段没做的

- Phase 4 书架与进度、Phase 5 线路设置 UI、Phase 6 下载离线
- 应用图标
- 阅读器手势的人工确认（在下一个改动里修了，见 [ui-and-ia-refactor](ui-and-ia-refactor.md)）
