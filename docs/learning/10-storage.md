# 10 · 本地存储

> 用户关掉 App 再打开，设置还在 —— 存哪？

## 一、三种选择

| 方案 | 存什么 | 特点 |
|---|---|---|
| **DataStore Preferences** | 少量键值对（设置、开关、小配置） | 简单，异步，类型安全 |
| **Room** | 结构化数据（列表、关联、查询） | 有 SQL 能力，需要注解处理 |
| **文件 / SAF** | 图片、下载内容 | 大文件，需要存储权限 |

**选择标准**：

- 就几个开关和选项 → **DataStore**
- 要存几百条记录、要按条件查询、要排序 → **Room**
- 存图片/视频等大文件 → 文件系统

### ★ 本项目的选择：两个都用

| 存哪 | 存什么 | 为什么 |
|---|---|---|
| **DataStore** | 主题模式、工作场合模式、阅读模式、高速模式、线路列表、图片域名、DoH 端点 | 全是标量或小列表，`Flow` 读、`suspend` 写就够 |
| **Room** | 收藏、浏览记录、阅读进度、下载记录 | 要按 aid 查、要排序、要 LEFT JOIN 三张表 |

**引入 Room 的时机就是这样自然到来的**：早期只有「几个开关」，上 Room 是自找麻烦
（它需要 KSP 注解处理，会给构建引入新复杂度）；
等到要存「几百条记录 + 按更新时间排序 + 关联作品元数据」时，Room 的价值才显现。

> 判据：**「需要按某个字段筛 / 排序 / 跟另一张表拼」就上 Room。**
> 详见 [13 · Room 数据库](13-room.md)。

⚠️ 即使用了 Room，**这两样仍然放 DataStore，不要搬进数据库**：
「当前选中的线路」「用户固定的图片域名」—— 它们是单个值，不是记录集合。

---

## 二、DataStore 基础

### 1. 声明一个 DataStore

```kotlin
// 文件顶层（不能写在类里）
private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")
```

`name = "settings"` 决定存储文件名（`settings.preferences_pb`）。

### 2. 定义 key

```kotlin
private object Keys {
    val THEME_MODE = stringPreferencesKey("theme_mode")
    val HIGH_SPEED = booleanPreferencesKey("high_speed")
    val READER_MODE = stringPreferencesKey("reader_mode")
}
```

**key 是有类型的**：`stringPreferencesKey` / `booleanPreferencesKey` /
`intPreferencesKey` / `longPreferencesKey` / `floatPreferencesKey` /
`stringSetPreferencesKey`。

### 3. 读 —— 返回 `Flow`

```kotlin
val themeMode: Flow<ThemeMode> = context.dataStore.data.map { prefs ->
    runCatching { ThemeMode.valueOf(prefs[Keys.THEME_MODE].orEmpty()) }
        .getOrDefault(ThemeMode.SYSTEM)
}
```

**为什么是 `Flow` 而不是「读一次返回一个值」**：

DataStore 的读取是**异步**的（要读文件），而且它能把**变化推送给所有订阅者**。
所以界面订阅之后，设置一改，所有用到的地方自动更新。

### 4. 写 —— `suspend` 函数

```kotlin
suspend fun setThemeMode(mode: ThemeMode) = edit { it[Keys.THEME_MODE] = mode.name }
```

`edit { }` 是 DataStore 提供的原子修改方法（读-改-写是一个事务）。
它是 `suspend` 的，所以要在协程里调用。

---

## 三、★ 默认值要选「安全的那一侧」

```kotlin
val workMode: Flow<WorkMode> = context.dataStore.data.map { prefs ->
    runCatching { WorkMode.valueOf(prefs[Keys.WORK_MODE].orEmpty()) }
        .getOrDefault(WorkMode.MOSAIC)          // ← 不是 OFF
}
```

**为什么默认是 MOSAIC（糊掉）而不是 OFF（正常显示）**：

- 首次启动时读取是异步的，**在读到之前会有短暂的空窗**
- 这期间界面会用默认值渲染
- 这个 App 的内容是 18+，如果默认是「正常显示」，
  那么在工位上打开应用会先亮出一屏原图

同理，Compose 侧的初始值也要一致：

```kotlin
val workMode by container.settings.workMode
    .collectAsStateWithLifecycle(initialValue = WorkMode.MOSAIC)
```

> **通用原则**：涉及安全 / 隐私 / 金钱的默认值，选**出错的那一侧也不危险**的那个。

---

## 四、`runCatching` 包住解析

```kotlin
runCatching { ThemeMode.valueOf(prefs[Keys.THEME_MODE].orEmpty()) }
    .getOrDefault(ThemeMode.SYSTEM)
```

**为什么需要**：

- 存的是枚举的**名字字符串**（`"DARK"`）
- 如果以后改名了、或者数据损坏了，`valueOf` 会抛 `IllegalArgumentException`
- 包一层就变成「不认识就用默认值」，而不是崩溃

**存枚举用 `name` 而不是 `ordinal`**：`ordinal` 是序号，
一旦枚举里插入新值，旧数据的序号就全错位了。

---

## 五、什么时候该存、什么时候不该存

### 该存

- 用户的偏好设置（主题、阅读模式）
- 需要跨启动保留的状态（上次用的线路）
- 需要跨屏幕共享的配置

### 不该存 ★

**能从别处算出来 / 重新拉取的，就不要存。**

本项目**没有**存线路的探测结果以外的东西，也没有存「首页数据」——
因为那些从接口重新拉就行，存了反而要处理「本地数据过期」的问题。

**特别注意**：本项目**没有缓存图片 URL**，因为 `verify` 签名**只有 0～6 小时有效期**
（实测时间戳落在 6 小时 UTC 网格上），存下来的 URL 很快就会失效。
**URL 不持久化，图片文件本身才缓存。**

同理，**下载记录表里也不存任何页图 URL**，只存页索引 —— 每次下载前重拉一次列表拿新签名。

---

## 六、★ 大文件放哪：应用私有目录 vs SAF

设置、书架这些是「小数据」。下载的漫画是**大文件**，要另外考虑。

| 方案 | 位置 | 权限 | 用户能不能在文件管理器里看到 |
|---|---|---|---|
| **应用私有目录** | `filesDir/`（`/data/data/<包名>/files/`） | **零权限** | ❌ 看不到 |
| 外部私有目录 | `getExternalFilesDir()` | 零权限（API 19+） | 勉强能（路径很深） |
| **SAF**（`ACTION_OPEN_DOCUMENT_TREE`） | 用户自选的任意目录 | 要用户授权 URI | ✅ 能看到 |

### 本项目选了应用私有目录

原计划是 SAF，**评估后放弃了**：

- 要处理 persistable URI 授权、`DocumentFile` 逐文件写入很慢
- 用户可能选到不可写、或后来被卸载的目录
- **失败面很大，而换来的只是「文件在文件管理器里可见」**

第一版直接落 `filesDir/downloads/{aid}/` —— 零权限、零坑。
日后要「导出到…」再单独加，那时它只影响导出这一个动作，不影响下载主链路。

> **通用建议**：**先问「用户真的需要碰这些文件吗」。**
> 不需要的话，私有目录能省掉一整类权限和兼容性问题。

### ⚠️ ★ 但必须把大目录排除出自动备份

```xml
<application android:allowBackup="true" ...>
```

`allowBackup="true"` 时，**应用私有目录也会被 Auto Backup 扫描**。
一部 495 页的漫画 ≈ 280MB，会撑爆 25MB 的配额，
后果是**整个备份静默失败** —— 用户换机时才发现什么都没备份上，而且没有任何报错。

```xml
<!-- res/xml/backup_rules.xml（API ≤ 30） -->
<full-backup-content>
    <exclude domain="file" path="downloads/" />
</full-backup-content>

<!-- res/xml/data_extraction_rules.xml（API 31+） -->
<data-extraction-rules>
    <cloud-backup><exclude domain="file" path="downloads/" /></cloud-backup>
    <device-transfer><exclude domain="file" path="downloads/" /></device-transfer>
</data-extraction-rules>
```

```xml
<application
    android:dataExtractionRules="@xml/data_extraction_rules"
    android:fullBackupContent="@xml/backup_rules"
    android:allowBackup="true" ... >
```

**只要往私有目录写了可能很大的东西，就要做这一步。** 很容易漏。

---

## 七、`SharedPreferences` 和 DataStore 的区别

你可能会看到老代码用 `SharedPreferences`：

```kotlin
// 老写法（不推荐）
val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
prefs.edit().putString("key", "value").apply()
val value = prefs.getString("key", null)
```

| | SharedPreferences | DataStore |
|---|---|---|
| 读取 | **同步阻塞**（在主线程调会卡界面） | **异步**（协程 + Flow） |
| 类型安全 | 弱（`getString` 返回可空） | 强（key 带类型） |
| 错误处理 | 基本没有 | 有异常传播 |
| 变化通知 | 要手动注册监听 | 天然是 Flow |

**新项目一律用 DataStore。**

---

## 八、本项目的数据流

```
用户点设置页的「暗色」
      ↓
SettingsViewModel.setThemeMode(DARK)
      ↓
settings.setThemeMode(DARK)          ← suspend，写 DataStore
      ↓
DataStore 更新，所有订阅者收到新值
      ↓
MainActivity 里的 collectAsStateWithLifecycle() 收到 DARK
      ↓
重新计算 dark = true
      ↓
WnacgReaderTheme(darkTheme = true) 重新执行
      ↓
整个界面的颜色变了
```

注意这个链路里**没有任何「手动刷新」** —— 写一次，所有读到它的地方自动更新。

---

## 九、本项目里的位置

| 文件 | 看什么 |
|---|---|
| `data/prefs/SettingsStore.kt` | 全部 DataStore 逻辑（key 定义、读写、默认值选择） |
| `data/db/` | Room 的三件套与 Migration，见 [13 · Room](13-room.md) |
| `data/repo/DownloadRepo.kt` | `filesDir/downloads/{aid}/` 的布局与读写 |
| `res/xml/backup_rules.xml`、`data_extraction_rules.xml` | 备份排除 |
| `MainActivity.kt` | 订阅主题模式 |
| `ui/settings/SettingsViewModel.kt` | `stateIn` 把 Flow 变成 StateFlow |
| `ui/reader/ReaderViewModel.kt` | 读写阅读模式 |

## 延伸

- [DataStore 官方文档](https://developer.android.com/topic/libraries/architecture/datastore)
- [应用数据与文件](https://developer.android.com/training/data-storage)
- [Room 持久化库](https://developer.android.com/training/data-storage/room) —— 本项目已用，见 [13](13-room.md)
- [自动备份](https://developer.android.com/identity/data/autobackup)
