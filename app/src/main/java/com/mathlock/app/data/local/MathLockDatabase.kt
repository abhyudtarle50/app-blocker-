package com.mathlock.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.mathlock.app.data.local.dao.AppLockStateDao
import com.mathlock.app.data.local.dao.AttemptDao
import com.mathlock.app.data.local.dao.ProtectedAppDao
import com.mathlock.app.data.local.dao.QuestionDao
import com.mathlock.app.data.local.dao.UserProgressDao
import com.mathlock.app.data.local.entity.AppLockStateEntity
import com.mathlock.app.data.local.entity.ChallengeAttemptEntity
import com.mathlock.app.data.local.entity.MathQuestionEntity
import com.mathlock.app.data.local.entity.ProtectedAppEntity
import com.mathlock.app.data.local.entity.UserProgressEntity

/**
 * Local offline-first Room database for MathLock.
 *
 * Destructive fallback is intentionally NOT enabled so user progress, attempt
 * history, and protected app selections are never silently erased.
 */
@Database(
    entities = [
        MathQuestionEntity::class,
        UserProgressEntity::class,
        ChallengeAttemptEntity::class,
        ProtectedAppEntity::class,
        AppLockStateEntity::class
    ],
    version = MathLockDatabase.DATABASE_VERSION,
    exportSchema = true
)
abstract class MathLockDatabase : RoomDatabase() {
    abstract fun questionDao(): QuestionDao
    abstract fun attemptDao(): AttemptDao
    abstract fun userProgressDao(): UserProgressDao
    abstract fun protectedAppDao(): ProtectedAppDao
    abstract fun appLockStateDao(): AppLockStateDao

    companion object {
        const val DATABASE_NAME = "mathlock.db"
        const val DATABASE_VERSION = 5

        /**
         * Explicit v1 -> v2 migration adding `protected_apps` while keeping all
         * existing Phase 2/3 tables and rows intact.
         */
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `protected_apps` (
                        `packageName` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `isProtected` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`packageName`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `app_lock_state` (
                        `packageName` TEXT NOT NULL,
                        `failedAttemptsInSession` INTEGER NOT NULL,
                        `unlockedUntilEpochMs` INTEGER NOT NULL,
                        `lockedUntilEpochMs` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`packageName`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `math_questions` ADD COLUMN `targetPackageName` TEXT DEFAULT NULL"
                )
            }
        }

        val MIGRATION_4_5: Migration = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `app_lock_state` ADD COLUMN `appUnlockCount` INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        @Volatile
        private var instance: MathLockDatabase? = null

        fun getInstance(context: Context): MathLockDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    MathLockDatabase::class.java,
                    DATABASE_NAME
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
