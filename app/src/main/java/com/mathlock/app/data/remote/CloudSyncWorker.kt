package com.mathlock.app.data.remote

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.mathlock.app.MathLockApplication
import com.mathlock.app.domain.repository.CloudSyncResult
import java.util.concurrent.TimeUnit

/**
 * Background WorkManager worker that retries pending Supabase sync operations
 * automatically once network connectivity (`NetworkType.CONNECTED`) is available.
 */
class CloudSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? MathLockApplication ?: return Result.success()
        if (app.authRepository.currentUserId() == null) {
            return Result.success()
        }

        val mode = inputData.getString(KEY_SYNC_MODE) ?: MODE_ALL
        val result = when (mode) {
            MODE_PROGRESS -> app.cloudSyncRepository.pushProgressToCloud()
            MODE_APPS -> app.cloudSyncRepository.pushProtectedAppsToCloud()
            else -> app.cloudSyncRepository.syncAll()
        }

        return when (result) {
            is CloudSyncResult.Success,
            is CloudSyncResult.Skipped -> Result.success()

            is CloudSyncResult.Error -> {
                Log.w(TAG, "CloudSyncWorker retrying mode=$mode: ${result.message}")
                Result.retry()
            }
        }
    }

    companion object {
        private const val TAG = "MathLockSyncWorker"
        const val KEY_SYNC_MODE = "sync_mode"
        const val MODE_PROGRESS = "progress"
        const val MODE_APPS = "apps"
        const val MODE_ALL = "all"

        fun enqueue(context: Context, mode: String) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = OneTimeWorkRequestBuilder<CloudSyncWorker>()
                .setConstraints(constraints)
                .setInputData(workDataOf(KEY_SYNC_MODE to mode))
                .setBackoffCriteria(
                    BackoffPolicy.EXPONENTIAL,
                    15L,
                    TimeUnit.SECONDS
                )
                .build()

            val uniqueWorkName = "mathlock_cloud_sync_$mode"
            runCatching {
                WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                    uniqueWorkName,
                    ExistingWorkPolicy.REPLACE,
                    request
                )
            }.onFailure { error ->
                Log.w(TAG, "Failed to enqueue CloudSyncWorker for mode=$mode", error)
            }
        }

        fun cancelAll(context: Context) {
            runCatching {
                val manager = WorkManager.getInstance(context.applicationContext)
                manager.cancelUniqueWork("mathlock_cloud_sync_$MODE_PROGRESS")
                manager.cancelUniqueWork("mathlock_cloud_sync_$MODE_APPS")
                manager.cancelUniqueWork("mathlock_cloud_sync_$MODE_ALL")
            }.onFailure { error ->
                Log.w(TAG, "Failed to cancel pending CloudSyncWorker jobs", error)
            }
        }
    }
}
