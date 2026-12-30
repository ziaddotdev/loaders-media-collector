package com.loadz.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.loadz.browser.data.BrowserBookmarkDao
import com.loadz.browser.data.BrowserHistoryDao
import com.loadz.domain.model.ComponentType
import com.loadz.domain.model.ComponentUpdateStatus
import com.loadz.domain.model.ComponentUpdateStrategy
import com.loadz.domain.model.DownloadStatus

class LoadersTypeConverters {
  @TypeConverter fun fromDownloadStatus(v: DownloadStatus): String = v.name
  @TypeConverter fun toDownloadStatus(v: String): DownloadStatus =
    runCatching { DownloadStatus.valueOf(v) }.getOrDefault(DownloadStatus.FAILED)

  @TypeConverter fun fromComponentType(v: ComponentType): String = v.name
  @TypeConverter fun toComponentType(v: String): ComponentType =
    runCatching { ComponentType.valueOf(v) }.getOrDefault(ComponentType.YT_DLP)

  @TypeConverter fun fromComponentUpdateStatus(v: ComponentUpdateStatus): String = v.name
  @TypeConverter fun toComponentUpdateStatus(v: String): ComponentUpdateStatus =
    runCatching { ComponentUpdateStatus.valueOf(v) }.getOrDefault(ComponentUpdateStatus.UNAVAILABLE)

  @TypeConverter fun fromComponentUpdateStrategy(v: ComponentUpdateStrategy): String = v.name
  @TypeConverter fun toComponentUpdateStrategy(v: String): ComponentUpdateStrategy =
    runCatching { ComponentUpdateStrategy.valueOf(v) }.getOrDefault(ComponentUpdateStrategy.APP_RELEASE_BUNDLED)
}

@Database(
  entities = [
    DownloadTaskEntity::class,
    ComponentInfoEntity::class,
    UpdateHistoryEntity::class,
    BrowserHistoryEntity::class,
    BrowserBookmarkEntity::class,
  ],
  version = 8,
  exportSchema = false,
)
@TypeConverters(LoadersTypeConverters::class)
abstract class LoadersDatabase : RoomDatabase() {
  abstract fun downloadTaskDao(): DownloadTaskDao
  abstract fun componentDao(): ComponentDao
  abstract fun browserHistoryDao(): BrowserHistoryDao
  abstract fun browserBookmarkDao(): BrowserBookmarkDao

  companion object {
    val MIGRATION_1_2 = object : Migration(1, 2) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE download_tasks ADD COLUMN expectsAudio INTEGER NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE download_tasks ADD COLUMN preset TEXT NOT NULL DEFAULT 'BEST_AVAILABLE'")
        db.execSQL("ALTER TABLE download_tasks ADD COLUMN audioOutputFormat TEXT NOT NULL DEFAULT 'M4A'")
      }
    }

    val MIGRATION_2_3 = object : Migration(2, 3) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE download_tasks ADD COLUMN audioBitratePreset TEXT NOT NULL DEFAULT 'ORIGINAL'")
        db.execSQL("ALTER TABLE download_tasks ADD COLUMN audioSampleRate TEXT NOT NULL DEFAULT 'ORIGINAL'")
        db.execSQL("ALTER TABLE download_tasks ADD COLUMN audioChannelMode TEXT NOT NULL DEFAULT 'ORIGINAL'")
      }
    }

    val MIGRATION_3_4 = object : Migration(3, 4) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `browser_history` (
            `id` TEXT NOT NULL,
            `url` TEXT NOT NULL,
            `title` TEXT,
            `visitedAt` INTEGER NOT NULL,
            `visitCount` INTEGER NOT NULL DEFAULT 1,
            PRIMARY KEY(`id`)
          )
          """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_browser_history_visitedAt` ON `browser_history` (`visitedAt`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_browser_history_url` ON `browser_history` (`url`)")

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `browser_bookmarks` (
            `id` TEXT NOT NULL,
            `url` TEXT NOT NULL,
            `title` TEXT NOT NULL,
            `createdAt` INTEGER NOT NULL,
            `updatedAt` INTEGER NOT NULL,
            PRIMARY KEY(`id`)
          )
          """.trimIndent(),
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_browser_bookmarks_url` ON `browser_bookmarks` (`url`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_browser_bookmarks_updatedAt` ON `browser_bookmarks` (`updatedAt`)")
      }
    }

    val MIGRATION_4_5 = object : Migration(4, 5) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE component_info ADD COLUMN updateAttemptStartedAt INTEGER")
      }
    }

    val MIGRATION_5_6 = object : Migration(5, 6) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE download_tasks ADD COLUMN playlistId TEXT")
        db.execSQL("ALTER TABLE download_tasks ADD COLUMN playlistTitle TEXT")
        db.execSQL("ALTER TABLE download_tasks ADD COLUMN playlistIndex INTEGER")
        db.execSQL("ALTER TABLE download_tasks ADD COLUMN downloadSubtitles INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE download_tasks ADD COLUMN subtitleMode TEXT NOT NULL DEFAULT 'SIDE_CAR'")
        db.execSQL("ALTER TABLE download_tasks ADD COLUMN subtitleLanguage TEXT")
        db.execSQL("ALTER TABLE download_tasks ADD COLUMN subtitleSidecarUri TEXT")
      }
    }

    val MIGRATION_6_7 = object : Migration(6, 7) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE download_tasks ADD COLUMN lastErrorDetail TEXT")
      }
    }

    val MIGRATION_7_8 = object : Migration(7, 8) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_download_tasks_status` ON `download_tasks` (`status`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_download_tasks_createdAt` ON `download_tasks` (`createdAt`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_download_tasks_playlistId` ON `download_tasks` (`playlistId`)")
      }
    }

    @Volatile private var instance: LoadersDatabase? = null

    fun getInstance(context: Context): LoadersDatabase {
      return instance ?: synchronized(this) {
        instance ?: Room.databaseBuilder(
          context.applicationContext,
          LoadersDatabase::class.java,
          "loaders_app.db",
        )
          .addMigrations(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7,
            MIGRATION_7_8,
          )
          .build()
          .also { instance = it }
      }
    }
  }
}
