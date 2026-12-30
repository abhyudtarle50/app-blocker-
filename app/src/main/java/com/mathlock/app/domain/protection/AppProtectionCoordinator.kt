package com.mathlock.app.domain.protection

import com.mathlock.app.domain.model.PermanentBlockPolicy
import com.mathlock.app.domain.repository.AppLockStateRepository
import com.mathlock.app.domain.repository.CloudSyncRepository
import com.mathlock.app.domain.repository.PreferencesRepository
import com.mathlock.app.domain.repository.ProtectedAppsRepository
import com.mathlock.app.platform.accessibility.LockCoordinator

/**
 * Single atomic coordinator enforcing mutually exclusive per-app protection modes:
 * - Turning **Permanent Block** ON clears **Math Protected** and all leftover math timers/lockout state.
 * - **Permanent Block** is irreversible until the timer ends; **Math Protected** cannot be turned ON
 *   while `permanentBlockedUntilEpochMs > now`.
 */
class AppProtectionCoordinator(
    private val protectedAppsRepository: ProtectedAppsRepository,
    private val preferencesRepository: PreferencesRepository,
    private val appLockStateRepository: AppLockStateRepository? = null,
    private val cloudSyncRepository: CloudSyncRepository? = null,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    suspend fun setPermanentBlock(
        packageName: String,
        displayName: String,
        durationMs: Long
    ): Long {
        val now = clock()
        val safeDuration = PermanentBlockPolicy.clampDurationMs(durationMs)
        if (safeDuration <= 0L) {
            return 0L
        }
        val untilEpochMs = PermanentBlockPolicy.clampUntilEpochMs(now + safeDuration, now)

        // 1. Activate Permanent Block.
        LockCoordinator.clearTemporarySettingsAccess()
        preferencesRepository.setPermanentBlockedUntilEpochMs(packageName, untilEpochMs)
        // 2. Turn OFF Math Protected.
        protectedAppsRepository.setAppProtected(
            packageName = packageName,
            displayName = displayName,
            isProtected = false
        )
        // 3. Clear any leftover math challenge timers, pending session, unlock, and lockout state.
        preferencesRepository.clearChallengeDeadline(packageName)
        appLockStateRepository?.clearAllState(packageName)
        if (LockCoordinator.pendingChallengePackage == packageName) {
            LockCoordinator.clearPendingChallenge()
        }
        cloudSyncRepository?.scheduleProtectedAppsPush()
        return untilEpochMs
    }

    suspend fun clearExpiredPermanentBlock(packageName: String) {
        val now = clock()
        val current = preferencesRepository.getPermanentBlockedUntilEpochMs(packageName)
        if (current <= now) {
            preferencesRepository.clearPermanentBlock(packageName)
            cloudSyncRepository?.scheduleProtectedAppsPush()
        }
    }

    suspend fun setMathProtected(
        packageName: String,
        displayName: String,
        enabled: Boolean,
        unlockDurationMinutes: Int? = null
    ) {
        val now = clock()
        if (enabled) {
            val activeBlockUntil = preferencesRepository.getPermanentBlockedUntilEpochMs(packageName)
            if (PermanentBlockPolicy.isActivelyBlocked(activeBlockUntil, now)) {
                // Permanent Block is irreversible until timer ends; refuse to enable Math Protected.
                return
            }
            preferencesRepository.clearPermanentBlock(packageName)
            LockCoordinator.clearTemporarySettingsAccess()
            if (unlockDurationMinutes != null) {
                preferencesRepository.setAppUnlockDurationMinutes(packageName, unlockDurationMinutes)
            }
        }
        protectedAppsRepository.setAppProtected(
            packageName = packageName,
            displayName = displayName,
            isProtected = enabled
        )
        cloudSyncRepository?.scheduleProtectedAppsPush()
    }
}
