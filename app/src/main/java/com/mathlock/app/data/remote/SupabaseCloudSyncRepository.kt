package com.mathlock.app.data.remote

import android.util.Log
import com.mathlock.app.data.local.dao.ProtectedAppDao
import com.mathlock.app.data.local.dao.UserProgressDao
import com.mathlock.app.data.local.entity.ProtectedAppEntity
import com.mathlock.app.data.local.entity.toEntity
import com.mathlock.app.domain.math.DifficultyController
import com.mathlock.app.domain.model.PermanentBlockPolicy
import com.mathlock.app.domain.model.UserSettings
import com.mathlock.app.domain.repository.AuthRepository
import com.mathlock.app.domain.repository.CloudSyncRepository
import com.mathlock.app.domain.repository.CloudSyncResult
import com.mathlock.app.domain.repository.PreferencesRepository
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Instant

/**
 * Offline-first Supabase Postgres sync & reinstall recovery.
 *
 * Local Room and DataStore remain the immediate source of truth; all cloud calls
 * are wrapped in `runCatching` and never block app-lock enforcement offline.
 */
class SupabaseCloudSyncRepository(
    private val authRepository: AuthRepository,
    private val userProgressDao: UserProgressDao,
    private val protectedAppDao: ProtectedAppDao,
    private val preferencesRepository: PreferencesRepository,
    private val profileIdProvider: () -> String,
    private val difficultyController: DifficultyController,
    private val clientProvider: () -> SupabaseClient? = { SupabaseProvider.clientOrNull },
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val syncScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val debounceMs: Long = DEFAULT_DEBOUNCE_MS,
    private val onOfflineRetryNeeded: ((mode: String) -> Unit)? = null,
    private val onCancelPendingSync: (() -> Unit)? = null
) : CloudSyncRepository {

    private val _lastSyncStatus = MutableStateFlow<String?>(null)
    override val lastSyncStatus: StateFlow<String?> = _lastSyncStatus.asStateFlow()

    private val _lastSyncedAtEpochMs = MutableStateFlow<Long?>(null)
    override val lastSyncedAtEpochMs: StateFlow<Long?> = _lastSyncedAtEpochMs.asStateFlow()

    private var progressPushJob: Job? = null
    private var appsPushJob: Job? = null

    override fun scheduleProgressPush() {
        if (authRepository.currentUserId() == null) return
        progressPushJob?.cancel()
        progressPushJob = syncScope.launch {
            delay(debounceMs)
            val result = pushProgressToCloud()
            if (result is CloudSyncResult.Error) {
                onOfflineRetryNeeded?.invoke(CloudSyncWorker.MODE_PROGRESS)
            }
        }
    }

    override fun scheduleProtectedAppsPush() {
        if (authRepository.currentUserId() == null) return
        appsPushJob?.cancel()
        appsPushJob = syncScope.launch {
            delay(debounceMs)
            val result = pushProtectedAppsToCloud()
            if (result is CloudSyncResult.Error) {
                onOfflineRetryNeeded?.invoke(CloudSyncWorker.MODE_APPS)
            }
        }
    }

    override fun cancelPendingSync() {
        progressPushJob?.cancel()
        progressPushJob = null
        appsPushJob?.cancel()
        appsPushJob = null
        _lastSyncStatus.value = null
        _lastSyncedAtEpochMs.value = null
        onCancelPendingSync?.invoke()
    }

    override suspend fun restoreFromCloud(): CloudSyncResult {
        val client = clientProvider()
            ?: return CloudSyncResult.Skipped("Supabase not configured")
        val userId = authRepository.currentUserId()
            ?: return CloudSyncResult.Skipped("Not signed in")

        return runCatching {
            val remoteProgress = client.postgrest[TABLE_USER_PROGRESS]
                .select {
                    filter { eq("user_id", userId) }
                    limit(1)
                }
                .decodeList<UserProgressDto>()
                .firstOrNull()

            if (remoteProgress != null) {
                val clampedDifficulty = clampDifficulty(remoteProgress.current_difficulty)
                val clampedDuration = UserSettings.clampUnlockDuration(
                    remoteProgress.unlock_duration_minutes
                )
                val profileId = profileIdProvider()
                val existing = userProgressDao.getByProfileId(profileId)
                val now = clock()
                if (existing != null) {
                    userProgressDao.upsert(
                        existing.copy(
                            currentDifficulty = clampedDifficulty,
                            updatedAt = now
                        )
                    )
                } else {
                    val initial = difficultyController.initialProgress(profileId, now)
                        .copy(currentDifficulty = clampedDifficulty)
                    userProgressDao.upsert(initial.toEntity())
                }
                preferencesRepository.setUnlockDurationMinutes(clampedDuration)
            }

            val remoteApps = client.postgrest[TABLE_PROTECTED_APPS]
                .select {
                    filter { eq("user_id", userId) }
                }
                .decodeList<ProtectedAppDto>()

            val now = clock()
            for (app in remoteApps) {
                val createdAt = protectedAppDao.getCreatedAt(app.package_name) ?: now
                protectedAppDao.upsert(
                    ProtectedAppEntity(
                        packageName = app.package_name,
                        displayName = app.app_name.ifBlank { app.package_name },
                        isProtected = true,
                        createdAt = createdAt
                    )
                )
            }

            // Best-effort restore of Permanent Block timers when remote table exists.
            runCatching {
                val remotePermanent = client.postgrest[TABLE_PERMANENT_BLOCKED_APPS]
                    .select {
                        filter { eq("user_id", userId) }
                    }
                    .decodeList<PermanentBlockedAppDto>()
                for (entry in remotePermanent) {
                    if (PermanentBlockPolicy.isActivelyBlocked(entry.permanent_blocked_until_epoch_ms, now)) {
                        preferencesRepository.setPermanentBlockedUntilEpochMs(
                            entry.package_name,
                            entry.permanent_blocked_until_epoch_ms
                        )
                        protectedAppDao.upsert(
                            ProtectedAppEntity(
                                packageName = entry.package_name,
                                displayName = entry.package_name,
                                isProtected = false,
                                createdAt = protectedAppDao.getCreatedAt(entry.package_name) ?: now
                            )
                        )
                    }
                }
            }

            val appWord = if (remoteApps.size == 1) "app" else "apps"
            val msg = "Restored ${remoteApps.size} protected $appWord" +
                if (remoteProgress != null) " & Level ${clampDifficulty(remoteProgress.current_difficulty)}" else ""
            _lastSyncStatus.value = msg
            _lastSyncedAtEpochMs.value = clock()
            Log.d(TAG, "restoreFromCloud success: $msg")
            CloudSyncResult.Success(msg)
        }.getOrElse { error ->
            val msg = "Restore failed: ${AuthErrorMapper.map(error)}"
            _lastSyncStatus.value = msg
            Log.e(TAG, "restoreFromCloud failed", error)
            CloudSyncResult.Error(msg)
        }
    }

    override suspend fun pushProgressToCloud(): CloudSyncResult {
        val client = clientProvider()
            ?: return CloudSyncResult.Skipped("Supabase not configured")
        val userId = authRepository.currentUserId()
            ?: return CloudSyncResult.Skipped("Not signed in")

        return runCatching {
            val profileId = profileIdProvider()
            val localProgress = userProgressDao.getByProfileId(profileId)
            val difficulty = clampDifficulty(
                localProgress?.currentDifficulty ?: DifficultyController.MIN_LEVEL
            )
            val duration = UserSettings.clampUnlockDuration(
                preferencesRepository.getSettings().unlockDurationMinutes
            )
            val dto = UserProgressDto(
                user_id = userId,
                current_difficulty = difficulty,
                unlock_duration_minutes = duration,
                updated_at = Instant.ofEpochMilli(clock()).toString()
            )
            client.postgrest[TABLE_USER_PROGRESS].upsert(dto)

            val msg = "Synced Level $difficulty (${duration}m)"
            _lastSyncStatus.value = msg
            _lastSyncedAtEpochMs.value = clock()
            Log.d(TAG, "pushProgressToCloud success: $msg")
            CloudSyncResult.Success(msg)
        }.getOrElse { error ->
            val msg = "Sync failed: ${AuthErrorMapper.map(error)}"
            _lastSyncStatus.value = msg
            Log.e(TAG, "pushProgressToCloud failed", error)
            CloudSyncResult.Error(msg)
        }
    }

    override suspend fun pushProtectedAppsToCloud(): CloudSyncResult {
        val client = clientProvider()
            ?: return CloudSyncResult.Skipped("Supabase not configured")
        val userId = authRepository.currentUserId()
            ?: return CloudSyncResult.Skipped("Not signed in")

        return runCatching {
            val protectedApps = protectedAppDao.getProtectedApps()
            val nowIso = Instant.ofEpochMilli(clock()).toString()
            if (protectedApps.isNotEmpty()) {
                val dtos = protectedApps.map { app ->
                    ProtectedAppDto(
                        user_id = userId,
                        package_name = app.packageName,
                        app_name = app.displayName,
                        updated_at = nowIso
                    )
                }
                client.postgrest[TABLE_PROTECTED_APPS].upsert(dtos)
            }

            // Remove cloud entries for apps that are no longer protected locally.
            val remoteApps = client.postgrest[TABLE_PROTECTED_APPS]
                .select {
                    filter { eq("user_id", userId) }
                }
                .decodeList<ProtectedAppDto>()
            val localProtectedSet = protectedApps.mapTo(mutableSetOf()) { it.packageName }
            for (remote in remoteApps) {
                if (remote.package_name !in localProtectedSet) {
                    client.postgrest[TABLE_PROTECTED_APPS].delete {
                        filter {
                            eq("user_id", userId)
                            eq("package_name", remote.package_name)
                        }
                    }
                }
            }

            // Best-effort push of active Permanent Block timers when remote table exists.
            runCatching {
                val now = clock()
                val activeBlocks = preferencesRepository.observePermanentBlockedApps().first()
                    .filterValues { PermanentBlockPolicy.isActivelyBlocked(it, now) }
                if (activeBlocks.isNotEmpty()) {
                    val blockDtos = activeBlocks.map { (pkg, until) ->
                        PermanentBlockedAppDto(
                            user_id = userId,
                            package_name = pkg,
                            permanent_blocked_until_epoch_ms = until,
                            updated_at = nowIso
                        )
                    }
                    client.postgrest[TABLE_PERMANENT_BLOCKED_APPS].upsert(blockDtos)
                }
                val remoteBlocks = client.postgrest[TABLE_PERMANENT_BLOCKED_APPS]
                    .select {
                        filter { eq("user_id", userId) }
                    }
                    .decodeList<PermanentBlockedAppDto>()
                for (remoteBlock in remoteBlocks) {
                    if (remoteBlock.package_name !in activeBlocks) {
                        client.postgrest[TABLE_PERMANENT_BLOCKED_APPS].delete {
                            filter {
                                eq("user_id", userId)
                                eq("package_name", remoteBlock.package_name)
                            }
                        }
                    }
                }
            }

            val appWord = if (protectedApps.size == 1) "app" else "apps"
            val msg = "${protectedApps.size} $appWord synced"
            _lastSyncStatus.value = msg
            _lastSyncedAtEpochMs.value = clock()
            Log.d(TAG, "pushProtectedAppsToCloud success: $msg")
            CloudSyncResult.Success(msg)
        }.getOrElse { error ->
            val msg = "Sync failed: ${AuthErrorMapper.map(error)}"
            _lastSyncStatus.value = msg
            Log.e(TAG, "pushProtectedAppsToCloud failed", error)
            CloudSyncResult.Error(msg)
        }
    }

    override suspend fun syncAll(): CloudSyncResult {
        val restore = restoreFromCloud()
        if (restore is CloudSyncResult.Error) return restore
        val pushProgress = pushProgressToCloud()
        if (pushProgress is CloudSyncResult.Error) return pushProgress
        return pushProtectedAppsToCloud()
    }

    companion object {
        private const val TAG = "MathLockSync"
        private const val TABLE_USER_PROGRESS = "user_progress"
        private const val TABLE_PROTECTED_APPS = "protected_apps"
        private const val TABLE_PERMANENT_BLOCKED_APPS = "permanent_blocked_apps"
        const val DEFAULT_DEBOUNCE_MS = 1_500L

        fun clampDifficulty(value: Int): Int =
            value.coerceIn(DifficultyController.MIN_LEVEL, DifficultyController.MAX_LEVEL)
    }
}
