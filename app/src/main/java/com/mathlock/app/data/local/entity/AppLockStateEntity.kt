package com.mathlock.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "app_lock_state")
data class AppLockStateEntity(
    @PrimaryKey val packageName: String,
    val failedAttemptsInSession: Int = 0,
    val unlockedUntilEpochMs: Long = 0L,
    val lockedUntilEpochMs: Long = 0L,
    val updatedAt: Long = 0L,
    val appUnlockCount: Int = 0
)
