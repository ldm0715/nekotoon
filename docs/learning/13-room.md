# 13 · Room 数据库

> 要存的东西从「几个开关」变成「几百条记录 + 要排序 + 要关联查询」时，
> DataStore 就不够了 —— 这时上 Room。

## 一、什么时候该从 DataStore 换到 Room

| | DataStore | Room |
|---|---|---|
| 存什么 | 少量键值对、小列表 | 结构化数据：表、行、关联 |
| 查询 | 只能全读出来，自己在内存里筛 | **SQL**：条件、排序、聚合、JOIN |
| 关系 | 没有 | 外键、`@Relation`、JOIN |
| 变化通知 | 整个 DataStore 是个 Flow | **每个查询**是个 Flow，只有相关的表变了才重查 |
| 代价 | 无 | 需要 **KSP 注解处理**，构建变慢 |

**本项目的分工**（两边都在用，不冲突）：

| 存哪 | 存什么 |
|---|---|
| DataStore | 主题 / 显示级别 / 阅读模式 / 线路列表 / 图片域名 —— 全是标量和小列表 |
| Room | 收藏、浏览记录、阅读进度、下载记录 —— 要排序、要按 aid 查、要 JOIN |

> 判据很简单：**「需要按某个字段筛 / 排序 / 跟另一张表拼」就上 Room。**

---

## 二、KSP 是什么，为什么 Room 需要它

**Room 不是一个运行时的库，它有一半是「编译期代码生成器」。**

你写：

```kotlin
@Query("SELECT * FROM reading_progress WHERE aid = :aid")
suspend fun progressOf(aid: Long): ProgressEntity?
```

Room 在**编译时**读这个注解，生成真正的实现（拼 SQL 字符串、绑定参数、把 `Cursor` 转成对象）。
这个生成过程靠的就是 **KSP（Kotlin Symbol Processing）**。

### 接线（本项目）

```toml
# gradle/libs.versions.toml
ksp = "2.3.12"
room = "2.8.5"

androidx-room-runtime  = { group = "androidx.room", name = "room-runtime",  version.ref = "room" }
androidx-room-compiler = { group = "androidx.room", name = "room-compiler", version.ref = "room" }

[plugins]
ksp = { id = "com.google.devtools.ksp", version.ref = "ksp" }
```

```kotlin
// app/build.gradle.kts
plugins { alias(libs.plugins.ksp) }

ksp {
    // schema 导出目录，见第五节
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.room.runtime)
    ksp(libs.androidx.room.compiler)      // ← 注意不是 implementation
}
```

⚠️ **`runtime` 用 `implementation`，`compiler` 用 `ksp(...)`** —— 前者进 APK，后者只在编译期跑。

### ★ KSP 的版本号

KSP **以前**的版本号是 `2.3.21-1.0.30`（Kotlin 版本 + KSP 自己的版本），
**现在**改成了独立版本号，比如 `2.3.12`。

升级 Kotlin 时**不能想当然**认为 KSP 跟着走 —— 去查它依赖的 `kotlin-stdlib` 版本。
本项目 Kotlin 2.3.21 + KSP 2.3.12（基于 stdlib 2.3.20）实测兼容。

> **怎么查**：`https://repo1.maven.org/maven2/com/google/devtools/ksp/symbol-processing-api/maven-metadata.xml`
> 或者直接读 POM 里的 `kotlin-stdlib` 依赖。

### ⚠️ 两个 Room 的 artifact 坑

1. **不要加 `room-ktx`** —— 2.7 起它已经并入 `room-runtime`，2.8.5 的这个 artifact 是个空壳
2. `room-runtime` 是 KMP artifact，Gradle 会自动选 `-android` 变体
   （查 AAR 元数据时要看 `room-runtime-android`）

---

## 三、三件套：Entity / DAO / Database

### 1. Entity —— 一张表

```kotlin
@Entity(tableName = "reading_progress")
data class ProgressEntity(
    @PrimaryKey val aid: Long,
    val pageIndex: Int,
    val pageCount: Int,
    val updatedAt: Long,
)
```

- 普通 `data class` + `@Entity`，字段名默认就是列名
- `@PrimaryKey` 必须有；自增写 `@PrimaryKey(autoGenerate = true)`
- 不想要某列可以 `@Ignore`

### 2. DAO —— 怎么读写

三种方法各有分工：

```kotlin
@Dao
abstract class LibraryDao {

    // ① 增删改：用注解，Room 生成 SQL
    @Upsert  abstract suspend fun upsertProgress(p: ProgressEntity)
    @Insert(onConflict = OnConflictStrategy.IGNORE) abstract suspend fun insertFavorite(f: FavoriteEntity)
    @Query("DELETE FROM favorites WHERE aid = :aid") abstract suspend fun deleteFavorite(aid: Long)

    // ② 查询：必须自己写 SQL
    @Query("SELECT * FROM reading_progress WHERE aid = :aid")
    abstract suspend fun progressOf(aid: Long): ProgressEntity?

    // ③ 要「数据变了就自动刷新」的：返回 Flow
    @Query("SELECT * FROM favorites ORDER BY addedAt DESC")
    abstract fun observeFavorites(): Flow<List<FavoriteEntity>>

    // ④ 多步操作要原子时：@Transaction + 普通函数
    @Transaction
    open suspend fun recordViewed(album: AlbumEntity, at: Long) {
        upsertAlbum(album)
        upsertHistory(HistoryEntity(album.aid, at))
    }
}
```

**为什么 DAO 用 `abstract class` 而不是 `interface`**：
Room 对「接口默认方法上的 `@Transaction`」支持依赖编译选项（`-Xjvm-default`），
abstract class 上的 `open` 函数是稳定路径。本项目用 abstract class。

### 3. Database —— 把表和 DAO 串起来

```kotlin
@Database(
    entities = [AlbumEntity::class, FavoriteEntity::class, ProgressEntity::class, HistoryEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class LibraryDatabase : RoomDatabase() {
    abstract fun libraryDao(): LibraryDao
}
```

构造（本项目在 `AppContainer` 里，单例）：

```kotlin
private val database = Room
    .databaseBuilder(appContext, LibraryDatabase::class.java, "library.db")
    .addMigrations(LibraryDatabase.MIGRATION_1_2)   // 版本 ≥ 2 才需要
    .build()
```

---

## 四、★★ `suspend` 和 `Flow` 返回值的区别很重要

```kotlin
@Query("...") abstract suspend fun progressOf(aid: Long): ProgressEntity?   // 查一次
@Query("...") abstract fun observeFavorites(): Flow<List<ShelfRow>>          // 持续观察
```

**返回 `Flow` 的查询叫「激活查询」（observable query）**：
Room 会在**它涉及的表**发生写入时自动重跑这条 SQL，把新结果推给订阅者。

这就是为什么本项目的书架**不需要任何「手动刷新」** —— 详情页点一下收藏，
`favorites` 表变了，书架的 `observeFavorites()` 自动重查，界面自动更新。

⚠️ **代价**：Flow 返回的 DAO 方法只要有人在收，就会一直保持这个查询。
所以在 ViewModel 里要用 `WhileSubscribed` 而不是 `Eagerly`：

```kotlin
val favorites = library.observeFavorites()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    //                             ^^^^^^^^^^^^^^^^^^^^^^^^^
    //  没有订阅者时自动退订，tab 不可见就不会白查库
```

---

## 五、★★ 主键冲突怎么办 —— 别手写 SQL 的 UPSERT

「有就更新，没有就插入」是很常见的需求。直觉写法：

```kotlin
@Query("INSERT INTO reading_progress (aid, pageIndex) VALUES (:aid, :idx) " +
       "ON CONFLICT(aid) DO UPDATE SET pageIndex = :idx")
suspend fun upsert(...)
```

**❌ 这会在 Android 8 / 9 上直接崩。**

原因：`ON CONFLICT ... DO UPDATE`（也叫 UPSERT）是 **SQLite 3.24** 才有的语法，
而 **Android 系统的 SQLite 版本是跟着 API 级别走的**：

| Android | API | SQLite |
|---|---|---|
| 8.0 / 8.1 | 26 / 27 | **3.18 / 3.19** |
| 9 | 28 | 3.22 |
| 11 | 30 | **3.28** ← 到这儿才支持 UPSERT |

本项目 `minSdk = 26` ⇒ 最低支持 SQLite **3.18** ⇒ 手写 UPSERT 会在旧机上崩。

**✅ 正确做法：用 Room 的 `@Upsert`**

```kotlin
@Upsert abstract suspend fun upsertProgress(p: ProgressEntity)
```

`@Upsert` 生成的是 `EntityUpsertAdapter` —— **Kotlin 侧**的先 INSERT、捕获约束冲突再 UPDATE，
不依赖任何 SQL 语法版本。

> **想验证自己有没有踩坑**：编译后在生成的 DAO 实现里搜 `ON CONFLICT`，应当搜不到。
>
> ```bash
> grep -rn "ON CONFLICT" app/build/generated/ksp/debug/kotlin/.../LibraryDao_Impl.kt
> ```

---

## 六、把 JOIN 的结果装进一个对象：`@Embedded`

书架一行要同时显示「作品信息 + 读到第几页」，来自三张表：

```kotlin
data class ShelfRow(
    @Embedded val album: AlbumEntity,   // ← 把 albums 的列平铺进来
    val pageIndex: Int? = null,         // ← 额外的列，自己声明
    val pageCount: Int? = null,
    val readAt: Long? = null,
)
```

```kotlin
@Query("""
    SELECT a.*, p.pageIndex AS pageIndex, p.pageCount AS pageCount,
           p.updatedAt AS readAt, h.viewedAt AS viewedAt
    FROM browse_history h
    JOIN albums a ON a.aid = h.aid
    LEFT JOIN reading_progress p ON p.aid = a.aid
    ORDER BY COALESCE(p.updatedAt, h.viewedAt) DESC
""")
abstract fun observeHistory(): Flow<List<ShelfRow>>
```

要点：

- `@Embedded` 按**列名**匹配，所以 `a.*` 出来的列名必须和 `AlbumEntity` 的字段名一致
- 额外的列**必须给别名**（`AS pageIndex`），名字要对上 `ShelfRow` 的字段
- **左连接**取可选数据 —— 没读过的作品也要出现在列表里，不然后面那个 `JOIN` 会把它整个丢掉
- SQL 里能用 `COALESCE` 之类的函数，排序规则可以很灵活

---

## 七、★★ 版本升级与 Migration

`@Database(version = ...)` 这个数字**必须**在 schema 变化时 +1，否则运行时直接崩：
「Room cannot verify the data integrity」。

### 错误做法（但很常见）

```kotlin
.fallbackToDestructiveMigration()   // ❌
```

它的行为是：**版本对不上就把整个库删掉重建**。

对本项目来说，等于**用户的收藏、阅读进度、下载记录全部清空**。
只有在「数据丢了也无所谓」的缓存型数据库上才可以考虑。

### 正确做法

```kotlin
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `downloads` (" +
                "`aid` INTEGER NOT NULL, ... , PRIMARY KEY(`aid`))",
        )
    }
}
```

```kotlin
Room.databaseBuilder(...).addMigrations(MIGRATION_1_2).build()
```

⚠️ **建表语句必须和 Room 生成的 schema 逐字一致**（列名、类型、`NOT NULL`、主键），
否则运行时校验会失败。稳妥做法：

1. 先写好 Entity，跑一次构建
2. 打开 `app/schemas/.../<新版本号>.json`，**照抄里面的 `createSql`**
3. 把 `"${TABLE_NAME}"` 换回真实表名

---

## 八、★ schema 导出为什么要进 git

```kotlin
@Database(..., exportSchema = true)
ksp { arg("room.schemaLocation", "$projectDir/schemas") }
```

每次构建，Room 会把当前 schema 写成 `app/schemas/<包名>.<数据库类名>/<版本号>.json`。

**这个目录必须提交进版本库**，因为：

- 它是**历史版本的唯一凭证** —— 没有 v1.json，就没法写出「从 v1 迁到 v2」的正确 SQL
- 有了它才能写**自动化迁移测试**（`MigrationTestHelper` 会拿它来建库、跑迁移、比对）

不导出 schema 的话，`exportSchema = true` 会在构建时报警告。

---

## 九、表怎么设计：拆还是合

本项目是 **1 张元数据表 + 3 张关系表**，而不是 1 张宽表：

| 表 | 写入者 |
|---|---|
| `albums`（标题 / 封面 / 分类 / 页数） | 详情页加载成功时 |
| `favorites`（aid / addedAt） | 详情页收藏按钮 |
| `reading_progress`（aid / pageIndex / updatedAt） | **只有** ReaderViewModel 的防抖保存 |
| `browse_history`（aid / viewedAt） | **只有** DetailViewModel |

**为什么不合成一张**：合并之后，每次翻页保存进度都要把标题、封面读出来再写回去
（read-modify-write），多一次查询，并发下还容易互相覆盖。
**分开后每张表只有一个写入者**，语义干净。

**为什么进度不并进浏览记录**：两者排序依据不同（`updatedAt` vs `viewedAt`），
而且「继续阅读」要求 `pageIndex > 0`。分开后两条查询互不干扰。

> **通用原则**：**按「谁写」拆表，而不是按「界面上长什么样」拆表。**
> 同一张表只有一个写入者是最好维护的。

---

## 十、★ 什么不该进数据库

**能重新拉到的、有时效的，就不要存。**

本项目的两条硬规矩：

1. **`albums.cover` 存 API 原样返回的 URL，绝不存换过域名的版本** ——
   `imgDomains` 会随服务端下发和用户手选变化，换过域名的值一存进库就死了。
   渲染时过 `coverUrl(cover, imgDomains)`。

2. **页图 URL 一个都不进库** —— `verify` 签名只有 0～6 小时有效期，
   存下来的必然过期。**只存页索引，URL 每次进阅读器重拉。**

同理，「这一页下载了没有」也**不建表**：用 `File.exists() && length() > 0` 就能确定，
而且**磁盘才是唯一事实来源** —— 数据库和文件不同步时（清缓存、写入中断、备份恢复）
表会撒谎，文件不会。

---

## 十一、本项目里的位置

| 文件 | 看什么 |
|---|---|
| `data/db/LibraryEntities.kt` | 四张表的 Entity 定义与注释 |
| `data/db/LibraryDao.kt` | `@Upsert` / `@Query` / `@Transaction` / `@Embedded` 的用法 |
| `data/db/DownloadEntities.kt` `DownloadDao.kt` | 第二张「表 + DAO」 |
| `data/db/LibraryDatabase.kt` | `@Database` 声明与 `MIGRATION_1_2` |
| `data/repo/LibraryRepo.kt` | 把 Entity 翻成 UI 模型，时间源可注入（便于单测） |
| `app/schemas/` | Room 导出的 schema（**进 git**） |
| `app/build.gradle.kts` | KSP 插件与 `room.schemaLocation` |

## 延伸

- [Room 官方文档](https://developer.android.com/training/data-storage/room)
- [Room 迁移](https://developer.android.com/training/data-storage/room/migrating-db-versions)
- [KSP 官方仓库](https://github.com/google/ksp)
