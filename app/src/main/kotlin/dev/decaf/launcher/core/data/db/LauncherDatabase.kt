package dev.decaf.launcher.core.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        HomeItemEntity::class,
        FolderAppEntity::class,
        NoteEntity::class,
        FeedCardEntity::class,
        AppLaunchStatEntity::class,
        HomeWidgetEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class LauncherDatabase : RoomDatabase() {
    abstract fun launcherDao(): LauncherDao
    abstract fun noteDao(): NoteDao
    abstract fun feedCardDao(): FeedCardDao
    abstract fun appLaunchStatDao(): AppLaunchStatDao
    abstract fun homeWidgetDao(): HomeWidgetDao

    companion object {
        @Volatile
        private var instance: LauncherDatabase? = null

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `notes` (
                        `id` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `reminderEpochMs` INTEGER,
                        `createdAtMs` INTEGER NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `feed_cards` (
                        `id` TEXT NOT NULL,
                        `cardType` TEXT NOT NULL,
                        `position` INTEGER NOT NULL,
                        `heightDp` REAL NOT NULL,
                        `noteId` TEXT,
                        `appWidgetId` INTEGER,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `app_launch_stats` (
                        `storageKey` TEXT NOT NULL,
                        `packageName` TEXT NOT NULL,
                        `className` TEXT NOT NULL,
                        `userSerial` INTEGER NOT NULL,
                        `launchCount` INTEGER NOT NULL,
                        `lastLaunchedMs` INTEGER NOT NULL,
                        PRIMARY KEY(`storageKey`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `home_widgets` (
                        `appWidgetId` INTEGER NOT NULL,
                        `page` INTEGER NOT NULL,
                        `row` INTEGER NOT NULL,
                        `col` INTEGER NOT NULL,
                        `spanX` INTEGER NOT NULL,
                        `spanY` INTEGER NOT NULL,
                        `providerPackage` TEXT NOT NULL,
                        `providerClass` TEXT NOT NULL,
                        PRIMARY KEY(`appWidgetId`)
                    )
                    """.trimIndent(),
                )
            }
        }

        fun getInstance(context: Context): LauncherDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    LauncherDatabase::class.java,
                    "decaf_launcher.db",
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { instance = it }
            }
    }
}
