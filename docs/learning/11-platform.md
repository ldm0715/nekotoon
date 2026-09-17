# 11 · Android 平台

> Compose 之上还压着一层 Android 系统本身。这一篇讲那些「绕不过去」的平台知识。

## 一、`Application` —— 应用启动的第一个对象

系统启动你的应用时，最先创建的是 `Application` 对象（整个进程只有一个）。

```kotlin
class App : Application(), SingletonImageLoader.Factory {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)      // 初始化依赖容器
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        container.imageLoader
}
```

**适合放这里的东西**：

- 依赖注入容器（全局唯一）
- 第三方库的全局初始化
- 全局配置

**不适合放这里的**：耗时操作（会拖慢启动）、需要界面的逻辑。

### 要在 Manifest 里声明

```xml
<application android:name=".App" ... >
```

不写 `android:name` 的话，用的是系统的默认 `Application`，
你的 `onCreate` 不会执行。

---

## 二、`Activity` —— 一个「界面」

`Activity` 是 Android 的界面单元（通常一个 App 只有一到两个）。

```kotlin
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { ... }        // ← Compose 的入口
    }
}
```

用 Compose 的话继承 `ComponentActivity`（不是老的 `AppCompatActivity`）。

### 生命周期（简化版）

```
onCreate()     ← 创建，初始化界面
   ↓
onStart()      ← 可见了
   ↓
onResume()     ← 可交互了（有焦点）
   ↓
onPause()      ← 失去焦点（比如来了通知）
   ↓
onStop()       ← 不可见了
   ↓
onDestroy()    ← 销毁
```

**用 Compose 时你基本不用管这些** —— 状态在 ViewModel 里，
副作用在 `LaunchedEffect` 里，框架会处理好。

### `savedInstanceState`

```kotlin
override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    // savedInstanceState != null 表示这是「重建」，不是全新启动
}
```

`rememberSaveable` 存的值就放在这里面。

### ⚠️ 转屏会销毁重建 Activity

这是新手最容易困惑的行为：

```
用户转屏 → 系统销毁 Activity → 重建一个新的
```

**所以不能把状态存在 Activity 的成员变量或 `remember` 里。** 要用：

- `ViewModel` —— 跨重建存活
- `rememberSaveable` —— 存进 `savedInstanceState`，重建后恢复
- DataStore —— 持久化

### 用 `configChanges` 跳过重建

```xml
<activity
    android:name=".MainActivity"
    android:configChanges="orientation|screenSize|screenLayout|keyboardHidden|uiMode" />
```

这样转屏、切深浅色时**不销毁重建**，只回调 `onConfigurationChanged`。
Compose 会自动响应配置变化重新组合。

**好处**：转屏不会闪、不会丢滚动位置。
**代价**：如果布局需要根据横竖屏有**完全不同的结构**，这么做就不合适了。

> 本项目也声明了 `uiMode` —— 意思是「系统深浅色变了别重建我」，
> 由 Compose 的 `isSystemInDarkTheme()` 响应即可。

---

## 三、`AndroidManifest.xml`

这个文件告诉系统「我的应用有什么」。

```xml
<manifest xmlns:android="http://schemas.android.com/apk/res/android">

    <uses-permission android:name="android.permission.INTERNET" />
    <uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />

    <application
        android:name=".App"
        android:label="@string/app_name"
        android:theme="@style/Theme.WnacgReader">

        <activity
            android:name=".MainActivity"
            android:exported="true"
            android:configChanges="orientation|screenSize|...">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>

    </application>
</manifest>
```

### 关键点

| 项 | 说明 |
|---|---|
| `<uses-permission>` | 声明权限。`INTERNET` 是网络访问必需的 |
| `android:name=".App"` | 用哪个 Application 类 |
| `android:exported="true"` | 是否允许外部应用启动这个组件。**带 intent-filter 的必须有明确值**，否则 Android 12+ 装不上 |
| `intent-filter` + `MAIN`/`LAUNCHER` | 声明「这是桌面图标的入口」 |

### `INTERNET` 权限

**没有它，所有网络请求都会失败**，而且错误信息不一定直观。
这是新手第一个会踩的坑。

本项目只声明了两个权限：

- `INTERNET` —— 网络
- `ACCESS_NETWORK_STATE` —— 判断网络状态

**没有申请任何存储权限** —— 而且现在有下载功能也不需要：文件落在
**应用私有目录** `filesDir/downloads/{aid}/`，读写自己的私有目录是零权限的。

（现代 Android 也不推荐 `WRITE_EXTERNAL_STORAGE`。要让文件管理器看见、或者导出到
用户选的位置，才需要走 SAF —— 本项目没做，见 10 篇。）

### `android:icon`

本项目**刻意没写** `android:icon`，用的是系统默认图标。

写字的话必须提供一套图标资源（各密度的 PNG 或自适应图标 XML），
否则编译或运行时会出问题。这是个有意推迟的事项。

---

## 四、Edge-to-Edge（边到边）

### 以前 vs 现在

老版本 Android 里，状态栏和导航栏会**占用**一块系统区域，
你的界面从它们下面开始。

新版本（特别是 `targetSdk` 调高之后）**强制边到边**：
你的内容会**画到状态栏和导航栏底下**，系统栏变透明浮在上面。

```kotlin
override fun onCreate(savedInstanceState: Bundle?) {
    enableEdgeToEdge()          // 显式开启边到边
    super.onCreate(savedInstanceState)
    ...
}
```

### 后果：内容会被系统栏遮住

所以需要用 **WindowInsets** 给内容留出安全区：

```kotlin
Scaffold(modifier = Modifier.fillMaxSize()) { inner ->
    // inner 就是「扣除系统栏之后」的内边距
    NavHost(modifier = Modifier.padding(inner)) { ... }
}
```

`Scaffold` 会自动处理顶部状态栏和底部导航栏的安全区。
你只要把 `inner` 用上就行。

---

## 五、★ 系统栏图标的明暗

### 问题

状态栏上的时间、电量图标是**深色还是浅色**，需要根据你界面的背景决定：

- 浅色背景 → 深色图标
- 深色背景 → 浅色图标

系统默认会根据**系统的深浅色设置**来决定。但本项目允许**应用内覆盖**主题：

```
系统 = 亮色
应用内 = 暗色      ← 冲突
```

结果就是：界面是黑的，但状态栏图标也是黑的 → **看不见**。

### 修法：手动指定

```kotlin
// 本项目 MainActivity.kt
LaunchedEffect(dark) {
    enableEdgeToEdge(
        statusBarStyle = systemBarStyle(dark),
        navigationBarStyle = systemBarStyle(dark),
    )
    window.setBackgroundDrawable(
        ColorDrawable(if (dark) WINDOW_BG_DARK else WINDOW_BG_LIGHT),
    )
}

private fun systemBarStyle(dark: Boolean): SystemBarStyle =
    if (dark) {
        SystemBarStyle.dark(Color.TRANSPARENT)                    // 浅色图标
    } else {
        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT) // 深色图标
    }
```

几个要点：

- **放在 `LaunchedEffect(dark)` 里** —— 主题一变就重新设置
- **`SystemBarStyle.light(scrim, darkScrim)` 两个参数都传透明**：
  这两个参数本来是「系统亮色时用什么 scrim / 系统暗色时用什么」，
  都传透明就是**强制不看系统、只听我们的 `dark`**
- **窗口底色也要一起设** —— 否则 Activity 重建时会闪一帧旧颜色

### 窗口背景为什么还有一份 XML

```xml
<!-- res/values/themes.xml -->
<style name="Theme.WnacgReader" parent="android:Theme.Material.Light.NoActionBar">
    <item name="android:windowBackground">@color/window_background</item>
</style>
```

冷启动时，**Compose 还没开始画**，系统会先显示这个窗口背景色。
如果它和 Compose 的主题不一致，会看到一次明显的「跳色」。

所以 `values/` 和 `values-night/` 各有一份，和 Compose 的
`GroupedBg` / `GroupedBgDark` 保持一致。

> `values-night/` 是 Android 的资源限定符机制 ——
> 系统处于深色模式时，自动用这个目录里的资源。

---

## 六、日志

```kotlin
import android.util.Log

Log.d("MyTag", "调试信息")
Log.i("MyTag", "普通信息")
Log.w("MyTag", "警告")
Log.e("MyTag", "错误")
```

级别从低到高：`v`（verbose）→ `d`（debug）→ `i`（info）→ `w`（warn）→ `e`（error）。

查看：

```bash
adb logcat -s MyTag:V              # 只看这个 tag
adb logcat -s Http:V LineManager:V # 看多个 tag
adb logcat -d                      # 导出当前缓冲区内容（不阻塞）
adb logcat -c                      # 清空缓冲区
```

### ⚠️ 本项目踩的坑

图片用的 OkHttpClient **漏挂了日志拦截器**。结果：

- API 请求在 logcat 里看得到
- 图片请求**完全看不到**

排查「图片到底有没有加载」时完全没有依据，只能靠肉眼猜。

**教训：给网络加日志时，所有 client 都要加，不能只加一个。**

---

## 七、`@Composable` 里的 Platform 对象

Compose 提供了一些 `Local*` 来访问平台能力：

```kotlin
LocalContext.current        // Android Context
LocalDensity.current        // 密度（dp ↔ px 换算）
LocalConfiguration.current  // 设备配置（屏幕尺寸等）
```

例：把 `Dp` 换算成像素

```kotlin
val density = LocalDensity.current
val px = with(density) { 16.dp.toPx() }
```

---

## 八、本项目里的位置

| 文件 | 看什么 |
|---|---|
| `app/src/main/AndroidManifest.xml` | 权限、Application、Activity、`configChanges` |
| `App.kt` | Application 的职责 |
| `MainActivity.kt` | edge-to-edge、系统栏图标、主题解析 |
| `res/values/themes.xml` + `values-night/` | 窗口背景与 Compose 主题对齐 |
| `res/values/colors.xml` + `values-night/` | 资源限定符示例 |
| `data/net/HttpClients.kt` | 日志拦截器（含「漏挂了」的教训） |

## 延伸

- [Activity 生命周期](https://developer.android.com/guide/components/activities/activity-lifecycle)
- [边到边显示](https://developer.android.com/develop/ui/views/layout/edge-to-edge)
- [应用清单](https://developer.android.com/guide/topics/manifest/manifest-intro)
