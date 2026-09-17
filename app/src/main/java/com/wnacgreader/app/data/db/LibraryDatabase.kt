package com.wnacgreader.app.data.db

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
        ProgressEntity::class,
        HistoryEntity::class,
        DownloadEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class LibraryDatabase : RoomDatabase() {
    abstract fun libraryDao(): LibraryDao

    abstract fun downloadDao(): DownloadDao

    companion object {
        const val NAME = "library.db"

        /**
         * v1 → v2：加 `downloads` 表。
         *
         * ⚠️ 建表语句必须与 Room 生成的 v2 schema **逐字一致**，否则运行时校验会失败。
         * 这里的 SQL 是从 `app/schemas/com.wnacgreader.app.data.db.LibraryDatabase/2.json`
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
    }
}
