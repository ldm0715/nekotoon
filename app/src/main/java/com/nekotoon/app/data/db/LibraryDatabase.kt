package com.nekotoon.app.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * 书架 + 下载数据库。
 *
 * ⚠️ **不要加 `fallbackToDestructiveMigration()`** —— 那会在版本升级时
 * 直接清空用户的收藏、进度和下载记录。要升版本就写正常的 `Migration`。
 *
 * `exportSchema = true` 配合 `app/build.gradle.kts` 里的 `room.schemaLocation`，
 * schema JSON 落在 `app/schemas/`，**要提交进 git** —— 否则以后没法写可验证的 Migration。
 */
@Database(
    entities = [
        AlbumEntity::class,
        FavoriteEntity::class,
        FavoriteGroupEntity::class,
        FavoriteGroupMemberEntity::class,
        ProgressEntity::class,
        HistoryEntity::class,
        DownloadEntity::class,
        SeriesProgressEntity::class,
        FavoriteTagEntity::class,
        FavoriteTagGroupEntity::class,
        OfficialFavoriteEntity::class,
        OfficialFavClassEntity::class,
        OfficialHistoryEntity::class,
    ],
    version = 10,
    exportSchema = true,
)
abstract class LibraryDatabase : RoomDatabase() {
    abstract fun libraryDao(): LibraryDao

    abstract fun downloadDao(): DownloadDao

    abstract fun officialShelfDao(): OfficialShelfDao

    companion object {
        const val NAME = "library.db"

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE downloads ADD COLUMN version_translated INTEGER")
                db.execSQL("ALTER TABLE downloads ADD COLUMN version_colorStyle TEXT")
            }
        }

        /**
         * v1 → v2：加 `downloads` 表。
         *
         * ⚠️ 建表语句必须与 Room 生成的 v2 schema **逐字一致**，否则运行时校验会失败。
         * 这里的 SQL 是从 `app/schemas/com.nekotoon.app.data.db.LibraryDatabase/2.json`
         * 的 `createSql` 抄下来的，改实体后要重新抄一遍。
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `downloads` (" +
                        "`aid` INTEGER NOT NULL, " +
                        "`title` TEXT NOT NULL, " +
                        "`cover` TEXT NOT NULL, " +
                        "`pageCount` INTEGER NOT NULL, " +
                        "`doneCount` INTEGER NOT NULL, " +
                        "`status` TEXT NOT NULL, " +
                        "`error` TEXT, " +
                        "`bytes` INTEGER NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`aid`))",
                )
            }
        }

        /**
         * v2 → v3：加 `favorite_groups` + `favorite_group_members`。
         *
         * ⚠️ 两条建表语句必须与 Room 生成的 v3 schema **逐字一致**
         * （`app/schemas/com.nekotoon.app.data.db.LibraryDatabase/3.json` 的 `createSql`），
         * 否则**首次打开数据库时**就抛 `Migration didn't properly handle ...` ——
         * 编译期发现不了，装机才崩。
         *
         * ⚠️ 注意 `favorite_groups.id` 是 `autoGenerate`，Room 会把
         * `PRIMARY KEY AUTOINCREMENT` **内联进列定义**且不再输出独立的 `PRIMARY KEY(...)`
         * 子句 —— 上面 `MIGRATION_1_2` 的 `downloads` 是另一种形状（独立子句、无 AUTOINCREMENT），
         * 因为 `downloads.aid` 不是自增的。**别照抄那一条。**
         *
         * 两张都是**新表，不需要搬任何数据** —— 这正是把「全部」「未分组」做成合成行
         * 换来的：没有「默认分组」那一行要补。
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `favorite_groups` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`name` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `favorite_group_members` (" +
                        "`groupId` INTEGER NOT NULL, " +
                        "`aid` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`groupId`, `aid`))",
                )
            }
        }

        /**
         * v3 → v4：`favorite_groups` 加 `pinned`（是否钉在顶部胶囊条上）。
         *
         * ⚠️ **`DEFAULT 1` 不是随手写的。** 已有分组升级后必须全部保持可见 ——
         * 给 0 的话用户升一次版本，分组条会瞬间空掉、只剩「全部」和「未分组」，
         * 看起来就是「我的分组没了」。新增默认为 `true` 也是同一个理由
         * （见 `FavoriteGroupEntity.pinned`）。
         *
         * `ALTER TABLE ... ADD COLUMN` 的形状（含 `NOT NULL DEFAULT`）要与
         * v4 schema 的 `createSql` 对得上，同 `MIGRATION_1_2` / `MIGRATION_2_3`
         * 顶部那条警告。
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `favorite_groups` ADD COLUMN `pinned` INTEGER NOT NULL DEFAULT 1",
                )
            }
        }

        /**
         * v4 → v5：合集。`albums` 加合集标记与状态，`downloads` 加所属合集与话序，
         * 新表 `series_progress`。SQL 对照 `5.json` 的 `createSql`，形状要求同上。
         */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `albums` ADD COLUMN `isSeries` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `albums` ADD COLUMN `seriesStatus` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `downloads` ADD COLUMN `seriesId` INTEGER")
                db.execSQL("ALTER TABLE `downloads` ADD COLUMN `chapterIdx` INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `series_progress` (" +
                        "`sid` INTEGER NOT NULL, " +
                        "`chapterAid` INTEGER NOT NULL, " +
                        "`chapterIdx` INTEGER NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`sid`))",
                )
            }
        }

        /**
         * v5 → v6：加 `favorite_tags`。新表，不需要搬数据。
         *
         * SQL 对照 `6.json` 的 `createSql`，形状要求同上面几条。
         */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `favorite_tags` (" +
                        "`name` TEXT NOT NULL, " +
                        "`addedAt` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`name`))",
                )
            }
        }

        /**
         * v6 → v7：标签分组。新表 `favorite_tag_groups` + `favorite_tags.groupId`
         * （可空，`NULL` = 未分组）。已有标签升级后全部落在未分组，不丢任何一条。
         *
         * SQL 对照 `7.json` 的 `createSql`，形状要求同上。
         */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `favorite_tag_groups` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`name` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL)",
                )
                db.execSQL("ALTER TABLE `favorite_tags` ADD COLUMN `groupId` INTEGER")
            }
        }

        /** v7 → v8：`albums` 加 AI 翻译 / AI 上色成品标记。 */
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `albums` ADD COLUMN `hasMtr` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `albums` ADD COLUMN `hasMcolor` INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** v8 → v9：加官方书架独立镜像表（收藏 / 分类 / 浏览记录）。 */
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `official_favorites` (" +
                        "`aid` INTEGER NOT NULL, " +
                        "`title` TEXT NOT NULL, " +
                        "`cover` TEXT NOT NULL, " +
                        "`category` TEXT NOT NULL, " +
                        "`pages` INTEGER NOT NULL, " +
                        "`isSeries` INTEGER NOT NULL, " +
                        "`seriesStatus` INTEGER NOT NULL, " +
                        "`hasMtr` INTEGER NOT NULL, " +
                        "`hasMcolor` INTEGER NOT NULL, " +
                        "`favcid` INTEGER NOT NULL, " +
                        "`favTime` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`aid`))",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `official_favclasses` (" +
                        "`id` INTEGER NOT NULL, " +
                        "`name` TEXT NOT NULL, " +
                        "`sortOrder` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`id`))",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `official_history` (" +
                        "`aid` INTEGER NOT NULL, " +
                        "`title` TEXT NOT NULL, " +
                        "`cover` TEXT NOT NULL, " +
                        "`category` TEXT NOT NULL, " +
                        "`pages` INTEGER NOT NULL, " +
                        "`isSeries` INTEGER NOT NULL, " +
                        "`seriesStatus` INTEGER NOT NULL, " +
                        "`hasMtr` INTEGER NOT NULL, " +
                        "`hasMcolor` INTEGER NOT NULL, " +
                        "`viewedAt` INTEGER NOT NULL, " +
                        "`sortOrder` INTEGER NOT NULL, " +
                        "`readChIdx` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`aid`))",
                )
            }
        }
    }
}
