# 12 · 测试与调试

> 「编译通过」离「功能正确」很远。这一篇讲怎么验证，以及怎么定位问题。

## 一、两类测试

| | 单元测试（Unit Test） | 仪器测试（Instrumented Test） |
|---|---|---|
| 跑在哪 | 开发机的 JVM 上 | **真机 / 模拟器**上 |
| 速度 | 秒级 | 分钟级（要装 APK、启进程） |
| 能测什么 | **纯逻辑**（不依赖 Android 框架） | 界面、数据库、权限、传感器 |
| 目录 | `src/test/` | `src/androidTest/` |
| 命令 | `./gradlew testDebugUnitTest` | `./gradlew connectedAndroidTest` |

**新手建议：先把单测写足。** 它快、稳定、不需要设备，
适合覆盖那些「逻辑复杂但容易写错」的部分。

---

## 二、★ 什么样的代码适合单测

**不依赖 Android 框架的纯函数。**

本项目有两个典型的例子：

### 例子 1：图片域名替换

```kotlin
object ImageHostMapper {
    fun map(raw: String, imgDomain: String): String { ... }
}
```

它只做字符串/URL 处理，**不碰 Android 的任何 API**，
所以可以直接在 JVM 上跑。

### 例子 2：URL 拼接

```kotlin
fun apiUrl(base: String, action: String, params: Map<String, String?>): String { ... }
```

同样纯逻辑。

### ⚠️ 反例：依赖 `android.util.Log` 的类

```kotlin
object HttpClients {
    fun api(dns: Dns, debugLogging: Boolean): OkHttpClient {
        Log.d("Http", ...)      // ← android.util.Log 在 JVM 上不存在
    }
}
```

在 JVM 单测里调用它会抛 `RuntimeException: Method d in android.util.Log not mocked`。

**如果要在单测里覆盖这类代码**，有几个办法：

1. **把纯逻辑抽出来**（推荐）—— 把「算什么」和「记日志」分开
2. 在 `testOptions` 里开 `unitTests.isReturnDefaultValues = true`，
   让未实现的 Android 方法返回默认值而不是抛异常
3. 用 Robolectric（能在 JVM 上模拟 Android 环境，但引入新依赖）

**本项目采取第 1 种思路的变体**：`ImageHostMapper` 和 `apiUrl` 就是抽出来的纯逻辑。

---

## 三、写一个单测

### 加依赖

```kotlin
// app/build.gradle.kts
dependencies {
    testImplementation(libs.junit)
}
```

### 写测试

```kotlin
class ImageHostMapperTest {

    @Test
    fun `保留 subdomain 只换基域`() {
        val raw = "//img5.wnacg.download/data/3849/90/001.webp?verify=abc"

        assertEquals(
            "https://img5.qy0.ru/data/3849/90/001.webp?verify=abc",
            ImageHostMapper.map(raw, "qy0.ru"),
        )
    }
}
```

几个要点：

- `@Test` 标记测试方法
- **函数名可以用反引号包中文**（JVM 允许），可读性更好
- `assertEquals(期望值, 实际值)` —— **注意参数顺序**，写反了失败信息会很迷惑
- 常用的还有 `assertTrue` / `assertFalse` / `assertNull` / `assertNotEquals`

### 测异常

```kotlin
@Test
fun `unwrap 在 code 非 0 时抛 ApiException`() {
    val envelope = ApiEnvelope<Int>(code = 404, msg = "作品不存在")

    val error = runCatching { envelope.unwrap() }.exceptionOrNull()

    assertTrue(error is ApiException)
    assertEquals(404, (error as ApiException).code)
}
```

`runCatching { }.exceptionOrNull()` 是 JUnit 4 里检查异常的简洁写法。

---

## 四、★ 期望值从哪来

**这是写测试最容易走偏的地方。**

### 反例：照着实现写测试

```kotlin
// 实现是 img5.qy0.ru，就把 img5.qy0.ru 写进测试
assertEquals("https://img5.qy0.ru/...", ImageHostMapper.map(...))
```

这样测试**只能证明代码没变，不能证明代码是对的** ——
如果实现本来就错了，测试会一起错。

### 本项目的做法：用实测数据做期望值

```kotlin
/**
 * 期望值全部来自 **2026-09-17 的实测**，不是构造出来的。
 *
 * 最关键的一条：`aid=384990` 第 1 页换成 `img5.qy0.ru` 后实测返回
 * `HTTP 200 / image/webp / 572788 字节`。
 */
class ImageHostMapperTest {
    // 真实的 verify 签名
    private val verify = "1789624800-Wg1ylDk8YNCk"
    ...
}
```

**期望值的可靠来源**（按优先级）：

1. **真实数据**（实测的响应、真实样本）—— 最好
2. 接口文档里明确写的
3. 手工算一遍（并在注释里写清楚怎么算的）
4. 照着实现抄 —— 尽量避免

---

## 五、怎么选测什么

**优先测这三类**：

### 1. 逻辑复杂、容易写错的

本项目的图片域名替换涉及：协议相对 URL、subdomain 提取、裸域名拼接、
参数保留。**每一处都可能写错**，所以每一条边界都写了测试。

```kotlin
@Test fun `保留 subdomain 只换基域`() { ... }
@Test fun `wnimg 裸域名必须与 subdomain 拼接`() { ... }
@Test fun `页号位数原样保留 绝不做正则抠取`() { ... }
@Test fun `verify 签名原样保留`() { ... }
@Test fun `已经换过域名的 URL 原样返回 不重复替换`() { ... }
```

### 2. 「改错了会静默失败」的

比如搜索参数必须是 `kw` 不是 `q` —— 写错了不会崩溃，
只是搜索结果永远为空，很难排查。

```kotlin
@Test
fun `搜索参数名必须是 kw 而不是 q`() {
    val url = apiUrl(base, "search", mapOf("kw" to "nurse", "page" to "2"))

    assertTrue("必须带 kw", url.contains("kw=nurse"))
    assertFalse("不能用 q", url.contains("q=nurse"))
}
```

### 3. 边界条件

本项目最有代表性的：**页号位数不固定**。

```
aid=385414 → /data/3854/14/0001.webp    ← 4 位
aid=384990 → /data/3849/90/001.webp     ← 3 位
```

如果用正则 `/(\d{4})\.webp` 提取页号，第二种样本会失配。
测试就固定住这条约束：

```kotlin
@Test
fun `页号位数原样保留 绝不做正则抠取`() {
    val fourDigit = ImageHostMapper.map("//img5.wnacg.download/data/3854/14/0001.webp", "qy0.ru")
    val threeDigit = ImageHostMapper.map("//img5.wnacg.download/data/3849/90/001.webp", "qy0.ru")

    assertTrue(fourDigit.endsWith("/data/3854/14/0001.webp"))
    assertTrue(threeDigit.endsWith("/data/3849/90/001.webp"))
}
```

---

## 六、运行测试

```bash
./gradlew testDebugUnitTest            # 跑全部单测
./gradlew testDebugUnitTest --tests "*ImageHostMapperTest*"   # 只跑一个类

# 结果在：
app/build/reports/tests/testDebugUnitTest/index.html    # 用浏览器打开
```

失败时会输出期望值和实际值的对比，通常一眼能看出问题。

---

## 七、adb —— 和真机打交道

`adb`（Android Debug Bridge）是电脑和 Android 设备之间的命令行通道。

**位置**：`<Android SDK>/platform-tools/adb.exe`（本机不在 PATH 里，要用绝对路径）

### 设备管理

```bash
adb devices              # 列出已连接的设备
adb devices -l           # 带设备型号
adb kill-server          # 重启服务（授权弹窗不出现时试试）
adb start-server
```

**设备状态**：

| 状态 | 含义 |
|---|---|
| `device` | 正常，可以使用 |
| `unauthorized` | **手机上没点「允许 USB 调试」** —— 解锁屏幕就能看到弹窗 |
| `offline` | 连接异常，拔插一下 |

> ⚠️ 授权弹窗通常在**锁屏后面**。设备显示 `unauthorized` 时先解锁手机。

### 安装与启动

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk   # -r = 覆盖安装
adb uninstall com.wnacgreader.app
adb shell am start -n com.wnacgreader.app/.MainActivity    # 启动
adb shell am force-stop com.wnacgreader.app                # 强制停止
```

### 查看设备上的文件（debug 包）

```bash
# run-as 只在 debug 构建上可用
adb shell run-as com.wnacgreader.app ls files/
adb shell run-as com.wnacgreader.app cat files/datastore/settings.preferences_pb
```

> 本项目用这个**验证了工作场合模式真的被写进了 DataStore** ——
> 比截图看界面更硬。

---

## 八、logcat —— 看日志

```bash
adb logcat                          # 实时输出（会刷屏，Ctrl+C 退出）
adb logcat -d                       # 导出当前缓冲区（不阻塞，适合脚本）
adb logcat -c                       # 清空缓冲区
adb logcat -s Http:V                # 只看 tag=Http 的，级别 V 以上
adb logcat -s Http:V LineManager:V  # 多个 tag
```

### 推荐的调试流程 ★

```bash
# 1. 清空旧日志
adb logcat -c

# 2. 启动应用
adb shell am start -n com.wnacgreader.app/.MainActivity

# 3. 操作应用（或等几秒）

# 4. 导出日志
adb logcat -d -s Http:V LineManager:V DohDns:V ReqCount:I
```

### 「到底发了多少请求」——`ReqCount` ★

要判断「是不是打太多请求了」，光看 `Http` 的逐条日志数不过来。
本项目有个只记数、不改行为的拦截器（`data/net/RequestCounter.kt`），
按 **用途 + host** 分桶，每累计 50 个请求往 logcat 打一行汇总：

```bash
adb logcat -s ReqCount:I
```

```
I/ReqCount: 累计 67 个请求：
  62	image img5.qy0.ru
   3	api api.wnacgapp1.date
   2	doh cloudflare-dns.com
```

它是**唯一能验证缓存有没有生效**的手段 —— 读同一本书两次，
第二次 `image` 那行应该消失或接近 0。没有它，就只能靠猜。

**先清空**很重要，否则会混进一堆之前的日志。

### 本项目实际用到的日志

```
D Http: --> GET https://api.wnacgapp1.date/?ctl=api&act=home
D Http: <-- 200 https://api.wnacgapp1.date/?ctl=api&act=home (491ms, unknown-length body)
D Http: --> GET https://webp.qy0.ru/data/3854/14/0001.webp.w1280.webp?verify=...
D Http: <-- 200 https://webp.qy0.ru/... (519ms, 136188-byte body)
```

这些行**一次证明了三条链路**：

1. 线路能连上（`api.wnacgapp1.date` 返回 200）
2. 图片域名替换生效（请求打到 `qy0.ru` 而不是不可达的 `wnacg.download`）
3. 真实拿到了数据（`136188-byte body`）

### 过滤崩溃

```bash
adb logcat -d -s AndroidRuntime:E
```

崩溃（未捕获异常）都在这个 tag 下。**排查「应用闪退」第一个看它。**

---

## 九、其它常用调试手段

### 截图

```bash
adb exec-out screencap -p > shot.png       # 注意是 exec-out 不是 shell
```

> 用 `adb shell screencap -p > file.png` 在 Windows 上会因为换行符转换把 PNG 弄坏，
> 必须用 `exec-out`。

### 内存

```bash
adb shell dumpsys meminfo com.wnacgreader.app
```

看 `TOTAL PSS` 那一行。阅读器加载 495 页时用这个观察有没有异常增长。

### 当前前台是哪个界面

```bash
adb shell dumpsys window | grep mCurrentFocus
```

### 模拟操作

```bash
adb shell input keyevent KEYCODE_WAKEUP     # 唤醒屏幕
adb shell input keyevent KEYCODE_BACK       # 返回键
adb shell input tap 500 1200                # 点击坐标
adb shell input swipe 500 1500 500 500      # 滑动
```

> ⚠️ **但用户就坐在旁边时，别用这招。**
>
> 盲点击 + 截图这条路非常慢：坐标要从截图换算、点击经常被延迟吞掉、每轮来回几十秒，
> 而且**前台如果不是你的应用，点击会落到用户的聊天软件上**（本项目真的点到过微信）。
>
> **判断标准**：不需要人操作的（装包、读 logcat、拉文件、`run-as` 看目录）自己动手；
> **需要人操作的两下点完的事，直接请用户点**，告诉他点哪里、看什么。
>
> 真要用 `input tap` 时，**每次点击前先确认前台是我们的应用**：
>
> ```bash
> adb shell dumpsys activity activities | grep -m1 ResumedActivity
> ```

### 屏幕自动熄灭会打断测试

```bash
adb shell svc power stayon true    # 调试期间保持亮屏
```

> 本项目踩过：截图全是白的，查日志才发现设备已经因为锁屏而 `LcdOff`。
> **截图是空白/纯色时，先确认屏幕是不是亮的。**

### ★ Git Bash 会把 `adb shell` 的参数当路径转换

Windows 上如果用的是 Git Bash（MSYS），它看到参数里有 `/xxx` 会**自作主张**
把它当成路径转成 Windows 盘符：

```bash
$ adb shell "ls /system/fonts"
ls: E:/Git/system/fonts: No such file or directory     # ← 参数被改写了
```

**加 `MSYS_NO_PATHCONV=1` 关掉这个转换：**

```bash
export MSYS_NO_PATHCONV=1
adb shell "ls /system/fonts"        # ✓
```

> 这个坑很阴：报错说的是「文件不存在」，看起来像设备上没有那个目录，
> 实际上请求根本没发对。**凡是报「某个绝对路径不存在」而你觉得它该存在时，先怀疑这个。**
>
> 另一种写法是双斜杠（`//system/fonts`），但可读性差，建议还是用环境变量。

### 看进程还在不在（判断「是不是被系统杀了」）

```bash
adb shell "ps -A | grep wnacg"
```

`pidof` 在某些 ROM 上拿不到结果，`ps -A` 更可靠。
**对比前后两次的 PID**：一样 = 进程活着，不一样/没了 = 被杀过。

> 这个手段用来区分「**代码**在后台回来时重新拉数据」和「**进程被杀**后冷启动」。
> 两者表现一样（都像是"刷新了"），但性质完全不同 —— 后者只能靠用户加白名单解决。
> 本项目实测：切后台 40 秒 PID 不变，说明不是被杀。

---

## 十、★ 证明「什么都没发生」

排查时很容易只盯着**看到的现象**，忘了「**没看到的东西**」也是一种证据 ——
而且往往是决定性的。

**做法：清空日志 → 只做那一个操作 → 看日志里有没有对应记录。**

```bash
adb logcat -c                                    # 清空
adb shell monkey -p <包名> -c android.intent.category.LAUNCHER 1   # 只做这一步
sleep 8
adb logcat -d | grep -E " D Http "               # 看有没有网络请求
```

本项目用它确认了两件事：

| 问题 | 结论 |
|---|---|
| 「回到应用就刷新」 | 清空日志 → 切后台 → 回前台 → **一条 HTTP 都没有** → 代码层面不成立 |
| 「线路还会不会自动探测」 | 冷启动后**只有 1 条 `act=home`**，没有 `act=app_config` → 自动探测确实删干净了 |

⚠️ **但「没看到」要能证明「真没有」，得满足两个条件：**

1. **先确认日志通道是通的** —— 同一个 tag 在别的路径下确实有输出。
   否则可能只是日志没打出来，不是事情没发生。
2. **确认操作真的执行了** —— 比如模拟点击要先确认前台是我们的应用
   （见上面「模拟操作」的警告），否则你测的是"点在了别的应用上"。

> 「我没观察到 X」和「X 不存在」是两回事。能说出前者就已经很有价值了，
> 但要说后者，得先排除上面两条。

---

## 十一、★ 调试本身会影响被测对象

**高频装包 + 重启会把服务端的速率限制打出来。**

本项目调试期间反复 `install -r` + `force-stop` + 重启，每次冷启动都拉一遍首页，
最终触发了接口的 `code=429`（请求过于频繁）。当时的表现是「首页一直报错」，
很像是代码问题，实际是**调试行为本身**造成的。

由此暴露出的两个连锁问题（都已修，见
[changes/line-selection-model](../changes/line-selection-model.md)）：

- **线路探测把限速当成了"这条线路很快"** —— 只看 HTTP 状态码，而限速响应也是 200
- **「探测失败就下次再试」形成了自锁** —— 越失败越重试，越重试越失败

> **教训**：调试时的请求量和真实使用量差着数量级。
> 看到「请求失败」类的问题，先问一句：**这是我打出来的吗？**
>
> 判断方法：换个网络（WiFi ↔ 流量）或换台设备再试。如果换了就好，多半是限速而非代码。

---

## 十二、★ 定位「状态变了但界面不动」

这是本项目最难查的一类问题（阅读器永远转圈，根因见
[changes/stateflow-stale-snapshot-clobber](../changes/stateflow-stale-snapshot-clobber.md)）。
把过程记下来，下次能少走弯路。

### 第 1 步：先确定是「数据层」还是「UI 层」

**在真相的源头打日志**，别猜。

```
I ReaderViewModel: load 完成：67 页, source=LOCAL, index=0     ← 数据层说：我好了
I ReaderScreen:    compose ready=true pages=67                ← 界面层说：我重组了
```

日志一打，层就分开了。如果数据层说「好了」而界面层根本没输出第二行，
那问题在 **UI 没收到状态**，跟网络、数据库、缓存**全都无关** ——
不要在错误的方向上继续挖。

### 第 2 步：打点看「信号」有没有送到

把 `collectAsStateWithLifecycle()` 临时换成**手工收集**，把每一次 emit 打出来：

```kotlin
var state by remember { mutableStateOf(viewModel.state.value) }
LaunchedEffect(Unit) {
    viewModel.state.collect {
        Log.i("Probe", "收到 emit：ready=${it.ready} pages=${it.pages.size}")
        state = it
    }
}
```

这一步把问题一分为二：

| 观察 | 结论 |
|---|---|
| 收不到第二条 emit | **Flow 侧**有问题（收集被取消 / 生命周期不对） |
| 收到了 emit，但界面不动 | **Compose 侧**有问题（重组没被触发） |

> ❗ 这次探针**一次就跑出了答案**，而且日志里出现了诡异的一幕：
> `emit ready=true` 之后又来了一条 `emit ready=false pages=0` ——
> 说明**有东西把状态打回了初始值**，而不是「信号没送到」。
> 如果没有这一步，会一直在 Compose 生命周期上白费力气。

### 第 3 步：怀疑「对象被换掉了」时，打实例 hash

状态回到了「全新的初始值」，有两种可能：**换了个 ViewModel 实例**，
或者**同一个实例的状态被重置**。用 `System.identityHashCode` 一眼区分：

```kotlin
// 构造时
Log.i(TAG, "VM 构造 ${System.identityHashCode(this)}")
// 组合时
Log.i("ReaderScreen", "compose vm=${System.identityHashCode(viewModel)} ...")
```

hash 一致 ⇒ 同一个对象 ⇒ 是**状态被改写**了，去审计所有写 `_state` 的地方。

### 第 4 步：看时序，而不是看代码

最后定位到根因靠的是**把日志的时刻排成时间线**：

```
.117  load 完成：ready=true
.121  compose ready=true          ← UI 已经正常了
.190  emit ready=false pages=0    ← 73ms 后被覆盖
```

那个 **73ms** 就是线索 —— 它正好等于一次 DataStore 读取的耗时，
顺着这个数字去查「谁在 70ms 后才回来写状态」，一找一个准。

### 通用教训

1. **先分层，再深挖。** 数据层 / UI 层分开后，搜索空间立刻小一半
2. **临时探针要打到「信号通道」上**，不要只打在自己以为有问题的地方
3. **数字是线索。** 时间差、条数、hash —— 记下来，它们常常直接指向根因
4. **没有找到根因之前不要改代码。** 这次如果一开始就去改 Compose 的
   生命周期用法，大概率是把问题改得更难查

---

## 十三、★ 反编译看你用的库到底是什么样

文档和实际代码经常不一致。遇到「我明明配了却不生效」，**直接看字节码比反复试快得多**。

```bash
# 从 Gradle 缓存里找到 AAR
AAR=$(find ~/.gradle/caches/modules-2 -name "work-runtime-2.11.2.aar" | head -1)

# AAR 就是 zip，里面的 classes.jar 是真正的字节码
unzip -o -q "$AAR" classes.jar

# 看某个类的公开方法签名
"$JAVA_HOME/bin/javap" -classpath classes.jar androidx.work.WorkManager | grep enqueueUniqueWork

# 看某个方法到底怎么实现的（-c 反汇编）
"$JAVA_HOME/bin/javap" -classpath classes.jar -c androidx.work.WorkManagerInitializer
```

本项目两次靠这个定案：

- **`enqueueUniqueWork` 收的是 `OneTimeWorkRequest` 不是 `WorkRequest`** ——
  签名一列出来就清楚了，不用瞎试重载
- **WorkManager 2.11 的初始化器根本不读 `Configuration.Provider`** ——
  反汇编后看到 `create()` 里**没有** `instanceof Configuration$Provider` 分支，
  直接证实了「文档说的那套在这个版本已失效」

> ⚠️ `javap` 需要 JDK（不是 JRE）。本项目用 `E:\JDK21`。

---

## 十四、★ 真机验证 vs 「编译通过」

**这是本项目最重要的一条经验。**

`./gradlew assembleDebug` 成功只说明**代码能编译**，不说明**功能正确**。

本项目实际发生过的事：

| 问题 | 编译 | 单测 | 真机 |
|---|---|---|---|
| 阅读器完全滑不动 | ✅ 通过 | ✅ 通过 | ❌ **完全不能用** |
| 一次加载 74MB 图片 | ✅ 通过 | ✅ 通过 | ❌ **随时可能 OOM** |
| 图片请求没有日志 | ✅ 通过 | ✅ 通过 | ❌ 无法排查问题 |

这三条**编译和单测都发现不了** —— 它们不是「代码写错了」，而是
「行为和预期不符」，只有真跑起来才知道。

### 推荐的验证顺序

```
1. ./gradlew assembleDebug          ← 能编译吗
2. ./gradlew testDebugUnitTest      ← 纯逻辑对吗
3. adb install -r ...               ← 能装上吗
4. adb shell am start ...           ← 能启动吗（看有没有崩）
5. 看 logcat 确认关键请求发出去了   ← 链路通吗
6. 人眼确认界面和交互               ← 体验对吗
```

**前两步能自动化的尽量自动化，后两步必须真机。**

### 回归样本

本项目固定了两个测试样本，覆盖两个边界：

| aid | 特点 |
|---|---|
| `385414` | 67 页，页号 **4 位**，`tags` 为空 |
| `384990` | **495 页**，页号 **3 位**，`tags` 有值 |

**「495 页」和「页号 3 位」是用一个样本同时覆盖两个边界的巧妙选择** ——
写测试用例时尽量找这种「一箭双雕」的样本。

---

## 十五、★ 分析 atrace 原始 dump：从调度事件里读出「谁被饿着」

`atrace` 抓下来的原始文件（`/sys/kernel/tracing/trace` 的文本 dump）看着像天书，
但**只要里面同时有 `sched_switch` 和 `tracing_mark_write`，它就能回答「这一帧为什么没出来」**。
2026-09-20 靠这套方法读出过一次主线程被系统搁置（见
[changes/block-touches-vs-scroll-gesture](../changes/block-touches-vs-scroll-gesture.md) 和它引用的那份 trace）。

### 文件长什么样

```
     ksoftirqd/0-13   (  13) [000] d..2. 167071.436702: sched_switch: prev_comm=… prev_pid=101 prev_prio=98 prev_state=S ==> next_comm=… next_pid=3522 next_prio=742002120
      ↑comm-pid        ↑TGID  ↑CPU  ↑flags ↑时间戳            ↑事件名
```

字段位置**固定**（comm 里没有空格时）：`$1`=comm-pid、`$3`=TGID、
`$4`=`[CPU]`、`$5`=flags、**`$6`=时间戳（带尾冒号）、`$7`=事件名**。

⚠️ 动手前先确认两件事：

1. **缓冲有没有绕圈。** 看文件头的 `entries-in-buffer/entries-written`：
   两个数相等 = 一条没丢；后者更大 = 前面的已被覆盖，**早期数据不可信**。
2. **`sched_waking` 和 `sched_wakeup` 的 `target_cpu` 可能不一样** ——
   前者在选核之前，后者是真正入队时。**要看后者。**

### 招式一：重建某个线程的 runnable 延迟

「runnable 延迟」= 从被唤醒到真正上 CPU 的时长。这是**判断调度问题的第一指标**：
正常是微秒级，几百毫秒就说明线程被饿着了。

```bash
awk -v T=<目标tid> '
$6 ~ /^[0-9]+\.[0-9]+:$/ && ($7=="sched_switch:" || $7=="sched_waking:") {
  ts=$6; sub(/:$/,"",ts); ts=ts+0
  if($7=="sched_waking:"){
    p=0; for(i=8;i<=NF;i++) if($i ~ /^pid=/){split($i,a,"=");p=a[2]+0;break}
    if(p==T && !(T in rs)) rs[T]=ts          # 记下被唤醒的时刻
    next
  }
  pp=0; np=0; ps="?"
  for(i=8;i<=NF;i++){
    if($i ~ /^prev_pid=/){split($i,a,"=");pp=a[2]+0}
    else if($i ~ /^next_pid=/){split($i,a,"=");np=a[2]+0}
    else if($i ~ /^prev_state=/){split($i,a,"=");ps=a[2]}
  }
  if(np==T){                                  # 它上 CPU 了
    if(T in rs){ lat=ts-rs[T]; if(lat>0.020) printf "%.3f|%.1f|WAIT\n",rs[T],lat*1000; delete rs[T] }
    st[T]=ts
  } else if(pp==T){                           # 它让出 CPU 了
    if(T in st){ d=ts-st[T]; if(d>0.020) printf "%.3f|%.1f|RUN\n",st[T],d*1000; delete st[T] }
    if(ps=="R") rs[T]=ts; else delete rs[T]   # R = 被抢占，仍然 runnable
  }
}' atrace.txt | sort -t'|' -k2 -rn | head -30
```

⚠️ **两个最容易写错、而且错了不会报错的地方**：

- **`sched_waking` 匹配 `/^pid=/`，`sched_switch` 要分别匹配 `prev_pid=` / `next_pid=`。**
  别顺手把 `next_comm` 那个字符串拿去和数字比 —— `"myapp" == 30364` 在 awk 里
  **恒为假**，结果是**一条都不输出**，看起来像「没问题」。
- **`prev_state=R` 表示「被抢占但仍是 runnable」**，这时不能清掉唤醒时刻，
  否则延迟会被少算。

### 招式二：停顿发生时，别的核在干什么 ★

**这一步才决定修法。** runnable 延迟长有两种完全不同的成因：
「CPU 全被占满」（负载问题）和「有核空着却不给你」（调度问题）。

⚠️ **累加器必须按 CPU 分开。** 本项目第一版写成全局累加器，把「无人切换的墙钟时间」
全记到了最后一个核头上，据此得出过一个**完全错误**的结论。

```bash
awk -v T0=<起始秒> -v T1=<结束秒> '
$6 ~ /^[0-9]+\.[0-9]+:$/ && $7=="sched_switch:" {
  ts=$6; sub(/:$/,"",ts); ts=ts+0
  cpu=$4; gsub(/[^0-9]/,"",cpu); cpu=cpu+0
  nx=""; for(i=8;i<=NF;i++){ if($i ~ /^next_comm=/){split($i,a,"=");nx=a[2];break} }
  if(prev_ts[cpu]!=""){                        # ← 必须按 cpu 索引
    lo=(T0>prev_ts[cpu]?T0:prev_ts[cpu]); hi=(T1<ts?T1:ts)
    if(hi>lo) win[cur[cpu]] += hi-lo
  }
  prev_ts[cpu]=ts; cur[cpu]=nx
}
END{ for(k in win) printf "%s %.1fms\n",k,win[k]*1000 }' atrace.txt | sort -k2 -rn
```

**读法**：出现大量 `swapper/N`（空闲任务）就是那些核闲着。
**核闲着而目标线程 runnable → 调度问题；核全被占满 → 负载问题。**

⭐ **顺带一个能直接指出成因的字段：`*_prio`。**
Linux 里 **`prio < 100` 是 RT，`>= 100` 是 CFS（`120` = nice 0）**。
如果目标线程迟迟上不了 CPU，而它要去的那个核上跑的是
`kgsl_hwsched`(49) / `crtc_commit`(83) / `surfaceflinger`(97) / `rcuog`(98) 这类 **RT 线程** ——
**CFS 线程无法抢占 RT 线程，nice −20 也不行。**

### ⚠️ 这套数据能证明什么、不能证明什么

它能证明**「这个线程被饿着了」**，**不能**直接证明「用户看到的症状就是它造成的」。

本项目那次，饿着是真的（104 秒里 66 次 >20ms、累计 4521ms、最长 696.9ms，
期间有 5 个核空闲）；但用户抱怨的「滑不动」最终是**完完全全另一个原因**
（`blockTouches` 打死了手势，跟调度无关）。

> **两条独立的病因可以同时存在。** 先证明哪一条对得上症状，再动手 ——
> 别因为「观测很硬」就跳到「它就是元凶」。

---

## 十六、本项目里的位置

| 文件 | 看什么 |
|---|---|
| `app/src/test/.../ImageHostMapperTest.kt` | 边界覆盖、期望值来自实测 |
| `app/src/test/.../ImageCacheKeyTest.kt` | 缓存 key 的正则边界（子域名去尾随数字、去 query） |
| `app/src/test/.../RetryBackoffTest.kt` | 退避公式 2/4/8/16/30s、指数封顶 |
| `app/src/test/.../OrderedImgDomainsTest.kt` | 域名顺序只认用户选择，**RTT 不影响顺序** |
| `app/src/test/.../AlbumsPagerTest.kt` | generation 作废旧请求、`refresh` 不被 `loading` 挡 |
| `app/src/test/.../ApiUrlsTest.kt` | 测「静默失败」的坑（`kw` vs `q`）、测异常 |
| `app/src/test/.../WorkSafeGuardTest.kt` | **源码扫描**式测试：必须设 `diskCacheKey`、不许出现 `memoryCacheKey` |
| `app/build.gradle.kts` | `testImplementation(libs.junit)` |

## 延伸

- [Android 测试基础](https://developer.android.com/training/testing/fundamentals)
- [adb 官方文档](https://developer.android.com/tools/adb)
- [logcat 使用](https://developer.android.com/tools/logcat)
