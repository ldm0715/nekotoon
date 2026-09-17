# 07 · 网络

> 这个项目的网络层有几处「和普通调 REST API 不一样」的地方，
> 都是因为上游的接口设计比较特殊。

## 一、三个层次

```
Retrofit          声明式接口 —— "我要调这个 URL，返回这个类型"
   ↓
OkHttp            实际的 HTTP 客户端 —— 连接、请求、响应
   ↓
Interceptor       拦截器 —— 在请求发出前 / 响应回来后插入逻辑
```

**Retrofit 本身不做网络请求**，它只是把「接口方法调用」翻译成 OkHttp 的请求。
所以配置超时、加拦截器、换 DNS 都是 OkHttp 的事。

---

## 二、OkHttp 基础

```kotlin
val client = OkHttpClient.Builder()
    .connectTimeout(10, TimeUnit.SECONDS)   // 建立连接的超时
    .readTimeout(20, TimeUnit.SECONDS)      // 等待数据的超时
    .writeTimeout(20, TimeUnit.SECONDS)
    .retryOnConnectionFailure(true)         // 连接失败时自动重试（换 IP 等）
    .build()
```

### 同步 vs 异步

```kotlin
// 同步（阻塞当前线程）—— 必须在 IO 线程调用
client.newCall(request).execute().use { response -> ... }

// 异步（回调）—— Retrofit 的 suspend 函数内部用的是这种
client.newCall(request).enqueue(callback)
```

> ⚠️ `.use { }` 是 Kotlin 的**自动关闭**语法，等价于 try-with-resources。
> OkHttp 的 `Response` 必须关闭，否则连接池会泄漏。

本项目在 `LineManager`、`DownloadRepo`（逐页下载）和 `ImageDomainProbe`
里用同步版（包在 `withContext(Dispatchers.IO)` 里），
其余场景走 Retrofit 的 `suspend` 函数。

---

## 三、Retrofit —— 把 HTTP 变成函数调用

### 接口定义

```kotlin
interface WnacgService {
    @GET
    suspend fun home(@Url url: String): ApiEnvelope<HomeData>

    @GET
    suspend fun detail(@Url url: String): ApiEnvelope<AlbumDetail>
}
```

- `@GET` 表示这是个 GET 请求
- `@Url` 表示「完整 URL 由参数给出」
- 返回值就是反序列化后的对象

### ★ 为什么全部用 `@Url` 而不是 `@GET("path")`

普通的 Retrofit 写法是：

```kotlin
// 普通写法：baseUrl 在 Retrofit 上固定
Retrofit.Builder().baseUrl("https://api.example.com/").build()

@GET("users/{id}")
suspend fun user(@Path("id") id: Int): User
```

**但本项目的线路不只一条**（内置 4 条种子 + 服务端下发的），请求要能在它们之间切换。
如果 baseUrl 固定，就得**每条线路建一个 Retrofit 实例**。

改用 `@Url` 之后：

```kotlin
// 一个 Retrofit 实例服务所有线路，只是 URL 前缀不同
baseUrl("https://localhost/")    // 占位，实际不用

@GET
suspend fun home(@Url url: String): ApiEnvelope<HomeData>
```

调用方自己拼出完整 URL：

```kotlin
lines.withLine { base ->                       // base 是当前线路
    service.home(apiUrl(base, "home"))         // 拼出完整 URL
}
```

**这是个很实用的模式：当请求的目标地址是动态的，用 `@Url` 而不是多个 Retrofit 实例。**

---

## 四、拦截器（Interceptor）

拦截器可以**在请求发出前、响应返回后**插入逻辑。

```kotlin
class MyInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()

        // 请求发出前：可以改请求
        val newRequest = request.newBuilder()
            .header("User-Agent", "wnacgReader")
            .build()

        val response = chain.proceed(newRequest)

        // 响应返回后：可以改响应
        return response
    }
}

client.newBuilder().addInterceptor(MyInterceptor()).build()
```

**`chain.proceed()` 是分界线**：它之前是「请求阶段」，之后是「响应阶段」。

### 本项目用拦截器做了两件事

**1. 日志（调试用）**

```kotlin
private fun logger() = HttpLoggingInterceptor { Log.d("Http", it) }
    .apply { level = HttpLoggingInterceptor.Level.BASIC }
```

输出：

```
D Http: --> GET https://api.wnacgapp1.date/?ctl=api&act=home
D Http: <-- 200 https://api.wnacgapp1.date/?ctl=api&act=home (491ms, unknown-length body)
```

> ⚠️ **本项目踩的坑**：图片客户端一开始**漏挂了日志拦截器**，
> 所以 logcat 里只看得到 API 请求，看不到图片请求 —— 排查「图片到底加载了没」时
> 完全没有依据。补上之后每张图都有两行日志，包括真实字节数。

**2. 限速**

```kotlin
// 本项目 data/net/HttpClients.kt（有删减）
private class ThrottleInterceptor(
    private val minIntervalMillis: Long,
    maxConcurrent: Int,
) : Interceptor {
    private val permits = Semaphore(maxConcurrent)
    private val lastRequestAt = ConcurrentHashMap<String, Long>()

    override fun intercept(chain: Interceptor.Chain): Response {
        permits.acquire()                       // 占一个并发名额
        try {
            if (minIntervalMillis > 0) throttle(chain.request().url.host)
            return chain.proceed(chain.request())
        } finally {
            permits.release()
        }
    }

    private fun throttle(host: String) {
        synchronized(lastRequestAt) {
            val now = System.currentTimeMillis()
            val wait = minIntervalMillis - (now - (lastRequestAt[host] ?: 0L))
            if (wait > 0) Thread.sleep(wait)
            lastRequestAt[host] = System.currentTimeMillis()
        }
    }
}
```

**为什么需要**：上游在 Cloudflare 后面，速率限制**没有验证过**（不做压测）。
API 侧按保守值实现：**全局并发 ≤ 4、同域名间隔 ≥ 200ms**。

**注意三个客户端用的参数不一样**：

```kotlin
HttpClients.api(dohDns, debugLogging = true)       // 并发 4，同域间隔 200ms
HttpClients.image(dohDns, debugLogging = true)     // 并发 3，无间隔
HttpClients.download(dohDns)                       // 并发 2，同域间隔 200ms
```

图片一次要拉几十上百张，再加 200ms 间隔会慢得没法用 —— 它的节流靠**逐页退避**
（[`RetryBackoff`](../../app/src/main/java/com/wnacgreader/app/data/net/RetryBackoff.kt)，
2/4/8/16/30s）而不是间隔。**同一条规则不能无脑套到所有请求上。**

> 并发 3 不是随手定的：2026-09-18 从官方 APK 里反编译出官方阅读器的图片并发默认值
> 就是 3，下载并发默认 2（和本项目本来就一致）。提取过程与其余参数见
> [`rate-limit.md`](../rate-limit.md)。

⚠️ 顺带记住 `ThrottleInterceptor` 的间隔是**按 host 记**的（`lastRequestAt` 是一张
`host → 时间戳` 的表）。这是对的 —— 限速保护的是上游某个域，不是「本 App 的请求」。
但要知道它的含义：**换了 host 就等于换了名额**。

---

## 五、自定义 DNS ★

`Dns` 是 OkHttp 的一个接口，管「域名 → IP」的解析。默认用系统 DNS。

```kotlin
class DohDns(...) : Dns {
    override fun lookup(hostname: String): List<InetAddress> { ... }
}
```

### 为什么本项目需要自定义

上游的图片域名 `*.wnacg.download` 在本机网络下**解析不了**，
而官方 App 用 DoH（DNS over HTTPS）绕开。所以本项目也实现了 DoH。

### ★ 但实测结论和预期相反

| 端点 | 结果 |
|---|---|
| `1.1.1.1` / `8.8.8.8` / `dns.google` | ❌ **全部超时** |
| `dns.alidns.com` / `doh.pub` | ✅ 可达 |
| 系统 DNS 解析 API 域名 | ✅ 正常 |
| 干净解析器解析 `img5.wnacg.download` | ❌ **NXDOMAIN（域名根本不存在）** |

关键在最后一条：那个域名**不是被污染成假 IP，而是 DNS 里根本没有**。
所以 DoH 也救不了它 —— 真正解决问题的是**把 URL 换成用户选的那个图片域名**
（`ImageHostMapper.map()`，见 08）。

**结论：DoH 降级为「异常网络的兜底」，顺序反成「系统 DNS 优先」。**

### 两个实现要点

**1. DoH 端点自身必须用系统 DNS 解析，否则死循环**

```kotlin
// 引导客户端：不挂 DohDns，用系统 DNS
fun bootstrap(): OkHttpClient = OkHttpClient.Builder().build()

// 真正用的客户端：挂 DohDns
val dohDns = DohDns(bootstrapClient)
val apiClient = HttpClients.api(dohDns, ...)
```

**2. 解析结果要缓存**

```kotlin
private class Entry(val addresses: List<InetAddress>, val expiresAt: Long)
private val cache = ConcurrentHashMap<String, Entry>()
```

不缓存的话每次请求都要多打一次 DoH。

---

## 六、★ 业务错误不在 HTTP 状态码里

**这是本项目最需要注意的一点。**

上游接口**永远返回 HTTP 200**，错误信息在响应体的 `code` 字段里：

```jsonc
// 成功
{ "code": 0, "data": { ... } }

// 作品不存在
{ "code": 404, "msg": "作品不存在" }
```

所以**不能用 HTTP 状态码判断业务成败**：

```kotlin
// ❌ 永远进不了这个分支
if (response.code == 404) { showNotFound() }

// ✅ 看 body 里的 code
if (envelope.code != 0) { ... }
```

本项目用**统一解包函数**处理：

```kotlin
// 本项目 data/api/ApiUrls.kt
fun <T> ApiEnvelope<T>.unwrap(): T {
    if (code != 0) throw ApiException(code, msg)
    return data ?: throw ApiException(code, "响应缺少 data 字段")
}
```

调用处就变得很干净：

```kotlin
suspend fun home(): HomeData = lines.withLine { base ->
    service.home(apiUrl(base, "home")).unwrap()     // 非 0 就抛异常
}
```

### 两种 404 要区分开 ★

| 情况 | 表现 | 含义 |
|---|---|---|
| **业务 404** | HTTP **200**，body 里 `code: 404` | 作品不存在 |
| **HTTP 404** | 真正的 HTTP 404 + openresty 的 HTML | **action 不存在**，通常是参数名写错 |

第二种是真正的 HTTP 错误，Retrofit 会抛 `HttpException`，走不到 `unwrap()`。
本项目最典型的例子：**搜索参数是 `kw` 不是 `q`**，用 `q` 就是 HTTP 404。

---

## 七、★ `ApiException` 为什么故意不继承 `IOException`

```kotlin
class ApiException(
    val code: Int,
    val serverMsg: String?,
) : Exception(...)      // ← 注意：不是 IOException
```

`IOException` 代表**「网络这条链路出问题了」** —— 连不上、超时、DNS 解析失败。
业务错误不是这个：服务端好好地回了一个合法响应，只是内容说「不行」。

**区分开之后，上层才能写出正确的处理策略：**

| 异常 | 含义 | 该怎么办 |
|---|---|---|
| `IOException` | 链路问题 | 换时间 / 换线路重试有意义 |
| `ApiException` | 服务端明确回绝 | 重试多少次都一样，得改请求本身 |
| `HttpException`（HTTP 404） | action / 参数写错了 | 同上 |

本项目里这个区分是**线路探测**在用的（`data/net/LineManager.kt`，有删减）：

```kotlin
private suspend fun probe(base: String): ProbeResult = withContext(Dispatchers.IO) {
    try {
        ...
    } catch (e: IOException) {          // ← 只接住「链路问题」
        ProbeResult(Line(base), null)   // 链路不通 → 这条线路标记为不可达
    }
}
```

**如果 `ApiException` 继承了 `IOException`**，上面这个 `catch` 会把
`code=429`（被限速）也吞掉、标记成「线路不可达」—— 但线路**是好的**，
是出口 IP 被限了。两者对用户的含义完全相反（见下一节）。

> **通用原则**：用异常类型表达「错误的性质」，让上层能据此选择处理策略。

> ⚠️ 本节原先举的例子是「`withLine` 靠异常类型决定换不换线路」。
> 那个失败重试已经删掉了（它会放大请求，见下一节），
> 但**异常类型的区分仍然保留** —— 理由变成了上面这一条。

---

## 八、★ 什么时候该重试 —— 一个会自锁的设计

重试的前提是「重试**有可能**成功」。但还有一条更容易被忽略的：

> **不要用「上次成功了没有」当作「要不要再试一次」的判据。**

### 本项目真实踩到的

设置页原先在 `init` 里无条件探测全部线路：

```kotlin
// ✗ 改之前
container.lineManager.bootstrapIfNeeded()
container.lineManager.refresh()          // 一次 8~10 个请求
```

第一次修的时候改成「只在从没探测过时测」：

```kotlin
// ✗ 还是错的
if (container.lineManager.neverProbed()) container.lineManager.refresh()

// neverProbed() 的实现是「持久化的 knownLines 是否为空」
// 而 knownLines 只在 refresh() **成功**时才写入
```

于是出口 IP 一旦被限速：

```
探测全部失败 → knownLines 仍是空 → 判据认为「没测过」→ 下次进来再探一轮
     ↑                                                          │
     └──────────────── 继续被限速 ←──────────────────────────────┘
```

**自己把自己锁死，等多久都出不来。** 而且用户越是着急、越是反复进设置页看，
打得越多、越出不来。

### 判据应该是什么

| 判据 | 会不会自锁 |
|---|---|
| 上次**成功**了没有 | ★ 会。持续失败时永远重试 |
| 上次**尝试**距今多久 | 不会（按时间封顶） |
| 用户有没有主动要求 | 不会（唯一真正安全的） |
| 退了第几次 | 不会，但要有上限 |

本项目的最终解法是第三种：**全 App 没有任何自动探测点**，
唯一的触发源是设置页顶栏的 ↻（外加首次安装用写死的默认值，零请求）。

### 顺带：重试还会「放大」

旧实现里 `withLine` 在失败时会**依次重试所有线路**：

```kotlin
// ✗ 一次失败 → 最多 N 个请求
for (base in orderedBases()) {
    try { return block(base) } catch (e: IOException) { /* 换下一条 */ }
}
```

被限速时这是火上浇油 —— 你正被限速，它却把一次请求乘上线路数。
现在改成失败就失败，换线路的唯一入口是设置页。

### 还有一条：别把「限速」当成「成功」

接口恒返回 HTTP 200、错误写在 body 的 `code` 里（见上面 §六）。
线路探测原先只看 `response.isSuccessful`，于是 `code=429` 的响应被判定为**探测成功**。

更糟的是 —— **限速回复通常比正常响应还快**（服务端直接拒掉，没走后面的逻辑），
于是它会在排序里排到最前面，被选成「最快线路」。

结果：**所有线路都显示很快，但什么都拉不到。**

```kotlin
// ✓ 修法：判 body 的 code
if (apiBodyCode(body) == RATE_LIMITED_CODE) {
    return ProbeResult(Line(base), null, throttled = true)   // 结果作废
}
```

### 「全被限速」和「线路全不可达」要分开报

两者在代码里长得一样（都是 `isReachable == false`），但对用户的意义**完全相反**：

- 线路不可达 → 该去换线路
- 被限速 → **换线路一点用都没有**，该换网络或等一会儿

报同一句话会把用户引到完全错误的方向。本项目限速时会明说
「不是线路问题，换个网络或稍后再试」。

### 怎么区分是自己被限速还是服务挂了

限速是**按出口 IP** 的，所以：

1. 从**另一台设备 / 另一个网络**打同一个 URL
2. 换个网络（WiFi → 流量）再试

⚠️ 注意「另一台设备」必须**真的在不同网络**。
本项目查这个时，电脑在 `172.22.x`、手机在 `172.26.x` —— **不在同一网段**，
所以「电脑能通」只能说明服务活着，**不能证明手机那条出口 IP 没被限**。
差点据此给出错误结论。

> 公共 WiFi / 校园网的出口 IP 是很多人共用的。这种场景下 429 很可能
> **不是你打的**，而是同一个出口下别人在刷，你被连坐了 —— 那它什么时候
> 解除就完全不由你控制，换网络是最快的出路。

---

## 九、DTO 与序列化

### DTO 是什么

**Data Transfer Object** —— 只用来承接接口返回的数据类，不做业务逻辑。

```kotlin
@Serializable
data class ApiEnvelope<T>(
    val code: Int,
    val msg: String? = null,
    val data: T? = null,
)
```

- `@Serializable` 是 kotlinx.serialization 的注解
- **所有可选字段都给默认值**，服务端少返回一个字段不会崩

### `Json` 的配置

```kotlin
val json = Json {
    ignoreUnknownKeys = true    // 服务端多返回字段 → 忽略，不报错
    coerceInputValues = true    // 类型不对时用默认值
    explicitNulls = false
}
```

**`ignoreUnknownKeys = true` 几乎是必须的** —— 服务端加个字段就会让所有旧版本
客户端崩溃的话，谁都受不了。

### ★ 二次解析

本项目有个特殊情况：`app_config` 接口的 `data.payload` 是**一个 JSON 字符串**
（字符串里套着 JSON），要解析两次：

```jsonc
{
  "code": 0,
  "data": {
    "payload": "{\"version\":{...},\"domains\":{...}}",   // ← 这是个字符串
    "sig": "fdb03cdb…"
  }
}
```

```kotlin
// 第一次：解外层信封
val envelope = json.decodeFromString<ApiEnvelope<AppConfigData>>(body)
// 第二次：把 payload 字符串当 JSON 再解一次
val payload = envelope.data?.let { json.decodeFromString<AppConfigPayload>(it.payload) }
```

> 遇到这种设计，先在接口文档里标清楚，否则接手的人一定会踩。

---

## 十、本项目的网络层结构

```
data/api/
├── WnacgService.kt      Retrofit 接口（全用 @Url）
├── ApiUrls.kt           URL 拼接 + unwrap() 解包
├── ApiException.kt      业务异常
└── dto/                 数据类

data/net/
├── DohDns.kt            自定义 Dns，系统 DNS 优先 + DoH 兜底
├── HttpClients.kt       OkHttp 客户端工厂 + 限速拦截器
├── LineManager.kt       线路池、探测、持久化（**没有失败切换**，见本篇 §八）
├── ImageHostMapper.kt   图片域名替换 + 缓存 key（见 08）
├── ImageDomainProbe.kt  各图片域名的 TTFB 测速（只给设置页用）
├── RetryBackoff.kt      页级退避公式 2/4/8/16/30s（阅读器与下载共用）
└── RequestCounter.kt    只记数的请求统计，logcat tag `ReqCount`

data/repo/
├── BrowseRepo.kt        浏览相关接口
├── ReaderRepo.kt        阅读器接口
├── DownloadRepo.kt      下载落盘、重试、查图片缓存
├── DetailRepo.kt        详情
└── LibraryRepo.kt       书架（Room）
```

分层是：

```
界面 → ViewModel → Repo → Service(Retrofit) → OkHttp
                     ↑
                LineManager 在这里提供当前线路（失败不自动换线，见本篇 §八）
```

---

## 十一、本项目里的位置

| 文件 | 看什么 |
|---|---|
| `data/net/HttpClients.kt` | 超时配置、限速拦截器、日志拦截器 |
| `data/net/DohDns.kt` | 自定义 `Dns` 的完整实现 |
| `data/net/LineManager.kt` | `withLine` 固定用当前线路、`IOException` 的用法 |
| `data/api/ApiUrls.kt` | URL 拼接、`unwrap()` |
| `data/api/ApiException.kt` | 为什么不用 `IOException` 做父类 |
| `data/api/WnacgService.kt` | `@Url` 的用法 |

## 延伸

- [OkHttp 拦截器](https://square.github.io/okhttp/interceptors/)
- [Retrofit 官方文档](https://square.github.io/retrofit/)
- [kotlinx.serialization](https://kotlinlang.org/docs/serialization.html)
