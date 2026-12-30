package com.mathlock.app.domain.repository

import com.mathlock.app.domain.model.AppLockStatus
import kotlinx.coroutines.flow.Flow

interface AppLockStateRepository {
    suspend fun getStatus(packageName: String): AppLockStatus

    fun observeStatus(packageName: String): Flow<AppLockStatus>

    suspend fun recordSuccess(packageName: String, unlockDurationMinutes: Int): AppLockStatus.Allowed

    suspend fun recordFailure(packageName: String): AppLockStatus

    suspend fun clearUnlock(packageName: String) {}

    suspend fun clearAllState(packageName: String) {
        clearUnlock(packageName)
    }
}
