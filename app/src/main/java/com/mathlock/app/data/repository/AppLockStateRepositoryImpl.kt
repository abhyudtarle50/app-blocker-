package com.mathlock.app.data.repository

import com.mathlock.app.data.local.dao.AppLockStateDao
import com.mathlock.app.data.local.entity.AppLockStateEntity
import com.mathlock.app.domain.model.AppLockPolicy
import com.mathlock.app.domain.model.AppLockRecord
import com.mathlock.app.domain.model.AppLockStatus
import com.mathlock.app.domain.repository.AppLockStateRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class AppLockStateRepositoryImpl(
    private val dao: AppLockStateDao,
    private val clock: () -> Long = { System.currentTimeMillis() }
) : AppLockStateRepository {

    override suspend fun getStatus(packageName: String): AppLockStatus {
        val now = clock()
        val entity = dao.getByPackage(packageName)
        val status = AppLockPolicy.resolveStatus(entity?.toDomain(), now)
        // Clean up expired unlock or lockout rows so future queries start fresh at 0 failures.
        if (entity != null && status is AppLockStatus.ChallengeRequired &&
            (entity.lockedUntilEpochMs > 0L || entity.unlockedUntilEpochMs > 0L)
        ) {
            dao.upsert(
                AppLockStateEntity(
                    packageName = packageName,
                    failedAttemptsInSession = 0,
                    unlockedUntilEpochMs = 0L,
                    lockedUntilEpochMs = 0L,
                    updatedAt = now,
                    appUnlockCount = entity.appUnlockCount
                )
            )
        }
        return status
    }

    override fun observeStatus(packageName: String): Flow<AppLockStatus> {
        return dao.observeByPackage(packageName).map { entity ->
            AppLockPolicy.resolveStatus(entity?.toDomain(), clock())
        }
    }

    override suspend fun recordSuccess(
        packageName: String,
        unlockDurationMinutes: Int
    ): AppLockStatus.Allowed {
        val now = clock()
        val existingCount = dao.getByPackage(packageName)?.appUnlockCount ?: 0
        val durationMs = unlockDurationMinutes.coerceAtLeast(1) * 60_000L
        val unlockedUntil = now + durationMs
        dao.upsert(
            AppLockStateEntity(
                packageName = packageName,
                failedAttemptsInSession = 0,
                unlockedUntilEpochMs = unlockedUntil,
                lockedUntilEpochMs = 0L,
                updatedAt = now,
                appUnlockCount = existingCount + 1
            )
        )
        return AppLockStatus.Allowed(unlockedUntilEpochMs = unlockedUntil)
    }

    override suspend fun recordFailure(packageName: String): AppLockStatus {
        val now = clock()
        val currentStatus = getStatus(packageName)
        if (currentStatus is AppLockStatus.LockedOut) {
            return currentStatus
        }
        val previousFailures = when (currentStatus) {
            is AppLockStatus.ChallengeRequired -> currentStatus.failedAttemptsInSession
            else -> 0
        }
        val existingCount = dao.getByPackage(packageName)?.appUnlockCount ?: 0
        val nextFailures = previousFailures + 1
        return if (nextFailures >= AppLockPolicy.MAX_FAILED_ATTEMPTS) {
            val lockedUntil = now + AppLockPolicy.LOCKOUT_DURATION_MS
            dao.upsert(
                AppLockStateEntity(
                    packageName = packageName,
                    failedAttemptsInSession = nextFailures,
                    unlockedUntilEpochMs = 0L,
                    lockedUntilEpochMs = lockedUntil,
                    updatedAt = now,
                    appUnlockCount = existingCount
                )
            )
            AppLockStatus.LockedOut(lockedUntilEpochMs = lockedUntil)
        } else {
            dao.upsert(
                AppLockStateEntity(
                    packageName = packageName,
                    failedAttemptsInSession = nextFailures,
                    unlockedUntilEpochMs = 0L,
                    lockedUntilEpochMs = 0L,
                    updatedAt = now,
                    appUnlockCount = existingCount
                )
            )
            AppLockStatus.ChallengeRequired(
                failedAttemptsInSession = nextFailures,
                appUnlockCount = existingCount
            )
        }
    }

    override suspend fun clearUnlock(packageName: String) {
        val now = clock()
        val existing = dao.getByPackage(packageName) ?: return
        dao.upsert(
            existing.copy(
                unlockedUntilEpochMs = 0L,
                failedAttemptsInSession = 0,
                updatedAt = now
            )
        )
    }

    override suspend fun clearAllState(packageName: String) {
        val now = clock()
        val existing = dao.getByPackage(packageName) ?: return
        dao.upsert(
            existing.copy(
                unlockedUntilEpochMs = 0L,
                lockedUntilEpochMs = 0L,
                failedAttemptsInSession = 0,
                updatedAt = now
            )
        )
    }

    private fun AppLockStateEntity.toDomain(): AppLockRecord = AppLockRecord(
        packageName = packageName,
        failedAttemptsInSession = failedAttemptsInSession,
        unlockedUntilEpochMs = unlockedUntilEpochMs,
        lockedUntilEpochMs = lockedUntilEpochMs,
        updatedAt = updatedAt,
        appUnlockCount = appUnlockCount
    )
}
