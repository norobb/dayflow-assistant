package com.dayflow.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import java.io.File

@Database(
    entities = [
        EventEntity::class,
        TaskEntity::class,
        ReminderEntity::class,
        ContextEntryEntity::class,
        ActivityEntity::class
    ],
    version = AppDatabase.VERSION,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun eventDao(): EventDao
    abstract fun taskDao(): TaskDao
    abstract fun reminderDao(): ReminderDao
    abstract fun contextDao(): ContextDao
    abstract fun activityDao(): ActivityDao

    companion object {
        /** Raising this needs a new entry in [MIGRATIONS] and a committed schema JSON. */
        const val VERSION = 3

        @Volatile
        private var INSTANCE: AppDatabase? = null

        /** Keeps existing user data: v1 rows get null for the new columns. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE events ADD COLUMN startMillis INTEGER")
                db.execSQL("ALTER TABLE events ADD COLUMN calendarEventId INTEGER")
                db.execSQL("ALTER TABLE tasks ADD COLUMN dueMillis INTEGER")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `context_entries` (`id` TEXT NOT NULL, `kind` TEXT NOT NULL, " +
                        "`term` TEXT NOT NULL, `value` TEXT NOT NULL, `weekdays` TEXT NOT NULL, `time` TEXT NOT NULL, " +
                        "`usageCount` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `activity_log` (`id` TEXT NOT NULL, `timestamp` INTEGER NOT NULL, " +
                        "`kind` TEXT NOT NULL, `message` TEXT NOT NULL, PRIMARY KEY(`id`))"
                )
            }
        }

        /** Weekly review: when things were finished or moved; cleanup archives instead of deleting. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN completedAt INTEGER")
                db.execSQL("ALTER TABLE tasks ADD COLUMN postponedAt INTEGER")
                db.execSQL("ALTER TABLE tasks ADD COLUMN postponeCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE tasks ADD COLUMN archived INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE reminders ADD COLUMN completedAt INTEGER")
            }
        }

        val MIGRATIONS = arrayOf(MIGRATION_1_2, MIGRATION_2_3)

        private const val NAME = "dayflow_database"

        // No destructive fallback: without a migration path (e.g. a downgrade) Room throws and keeps the data.
        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: run {
                    val app = context.applicationContext
                    DatabaseBackup.beforeVersionChange(
                        app.getDatabasePath(NAME),
                        File(app.noBackupFilesDir, DatabaseBackup.DIR_NAME),
                        VERSION
                    )
                    Room.databaseBuilder(app, AppDatabase::class.java, NAME)
                        .addMigrations(*MIGRATIONS)
                        .build()
                        .also { INSTANCE = it }
                }
            }
        }
    }
}
