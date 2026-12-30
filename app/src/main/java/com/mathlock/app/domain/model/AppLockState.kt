package com.mathlock.app.domain.model

sealed interface AppLockStatus {
    data class Allowed(val unlockedUntilEpochMs: Long) : AppLockStatus
    data class ChallengeRequired(
        val failedAttemptsInSession: Int,
        val appUnlockCount: Int = 0
    ) : AppLockStatus {
        val currentAttemptNumber: Int
            get() = (failedAttemptsInSession + 1).coerceIn(1, AppLockPolicy.MAX_FAILED_ATTEMPTS)
    }
    data class LockedOut(val lockedUntilEpochMs: Long) : AppLockStatus
}

data class AppLockRecord(
    val packageName: String,
    val failedAttemptsInSession: Int = 0,
    val unlockedUntilEpochMs: Long = 0L,
    val lockedUntilEpochMs: Long = 0L,
    val updatedAt: Long = 0L,
    val appUnlockCount: Int = 0
)

object AppLockPolicy {
    const val MAX_FAILED_ATTEMPTS = 3
    const val LOCKOUT_DURATION_MS = 6L * 60L * 60L * 1000L // 6 hours

    fun resolveStatus(record: AppLockRecord?, nowEpochMs: Long): AppLockStatus {
        if (record == null) {
            return AppLockStatus.ChallengeRequired(failedAttemptsInSession = 0)
        }
        if (record.lockedUntilEpochMs > nowEpochMs) {
            return AppLockStatus.LockedOut(lockedUntilEpochMs = record.lockedUntilEpochMs)
        }
        if (record.unlockedUntilEpochMs > nowEpochMs) {
            return AppLockStatus.Allowed(unlockedUntilEpochMs = record.unlockedUntilEpochMs)
        }
        // Expired unlock or expired lockout resets cleanly to ChallengeRequired with 0 failures.
        val hadExpiredState = record.lockedUntilEpochMs > 0L || record.unlockedUntilEpochMs > 0L
        val effectiveFailures = if (hadExpiredState) {
            0
        } else {
            record.failedAttemptsInSession.coerceIn(0, MAX_FAILED_ATTEMPTS - 1)
        }
        return AppLockStatus.ChallengeRequired(
            failedAttemptsInSession = effectiveFailures,
            appUnlockCount = record.appUnlockCount
        )
    }

    fun formatCountdown(remainingMs: Long): String {
        val totalSeconds = (remainingMs / 1000L).coerceAtLeast(0L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return "%02d:%02d:%02d".format(hours, minutes, seconds)
    }
}
