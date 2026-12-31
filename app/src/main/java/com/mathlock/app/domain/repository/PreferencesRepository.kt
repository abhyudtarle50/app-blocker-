package com.mathlock.app.domain.repository

import com.mathlock.app.domain.model.UserSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

interface PreferencesRepository {
    val settings: Flow<UserSettings>

    suspend fun getSettings(): UserSettings

    suspend fun setAudioMuted(muted: Boolean)

    suspend fun setUnlockDurationMinutes(minutes: Int)

    suspend fun setHyperOsTipAcknowledged(acknowledged: Boolean)

    suspend fun setOnboardingCompleted(completed: Boolean)

    suspend fun setHasDismissedWelcome(dismissed: Boolean)

    suspend fun getChallengeDeadlineEpochMs(packageName: String): Long = 0L

    suspend fun setChallengeDeadlineEpochMs(packageName: String, deadlineEpochMs: Long) {}

    suspend fun clearChallengeDeadline(packageName: String) {}

    fun observePermanentBlockedApps(): Flow<Map<String, Long>> = flowOf(emptyMap())

    suspend fun getPermanentBlockedUntilEpochMs(packageName: String): Long = 0L

    suspend fun setPermanentBlockedUntilEpochMs(packageName: String, untilEpochMs: Long) {}

    suspend fun clearPermanentBlock(packageName: String) {}

    fun observeAppUnlockDurations(): Flow<Map<String, Int>> = flowOf(emptyMap())

    suspend fun getAppUnlockDurationMinutes(packageName: String): Int =
        UserSettings.DEFAULT_UNLOCK_DURATION_MINUTES

    suspend fun setAppUnlockDurationMinutes(packageName: String, minutes: Int) {}

    fun observeNoNutNeverLockedUntilEpochMs(): Flow<Long> = flowOf(0L)

    suspend fun getNoNutNeverLockedUntilEpochMs(): Long = 0L

    suspend fun setNoNutNeverLockedUntilEpochMs(untilEpochMs: Long) {}
}
