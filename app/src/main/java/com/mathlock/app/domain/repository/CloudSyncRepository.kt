package com.mathlock.app.domain.repository

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

sealed interface CloudSyncResult {
    data class Success(val message: String) : CloudSyncResult
    data class Skipped(val reason: String) : CloudSyncResult
    data class Error(val message: String) : CloudSyncResult
}

interface CloudSyncRepository {
    val lastSyncStatus: StateFlow<String?>

    val lastSyncedAtEpochMs: StateFlow<Long?>
        get() = MutableStateFlow(null)

    suspend fun restoreFromCloud(): CloudSyncResult

    suspend fun pushProgressToCloud(): CloudSyncResult

    suspend fun pushProtectedAppsToCloud(): CloudSyncResult

    suspend fun syncAll(): CloudSyncResult

    /**
     * Schedules a debounced background push of `user_progress` (level + unlock duration).
     * Runs on an application-scoped coroutine and enqueues WorkManager retry if offline.
     */
    fun scheduleProgressPush() {}

    /**
     * Schedules a debounced background push of `protected_apps`.
     * Runs on an application-scoped coroutine and enqueues WorkManager retry if offline.
     */
    fun scheduleProtectedAppsPush() {}

    /**
     * Cancels any pending debounced pushes and background sync retries (e.g., on sign-out).
     */
    fun cancelPendingSync() {}
}
