package com.mathlock.app.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import com.mathlock.app.domain.model.NoNutNeverPolicy
import com.mathlock.app.domain.model.PermanentBlockPolicy
import com.mathlock.app.domain.model.UserSettings
import com.mathlock.app.domain.repository.PreferencesRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

/**
 * Jetpack Preferences DataStore implementation of [PreferencesRepository].
 *
 * Stored in app-private filesDir/datastore/ (never cacheDir), so clearing app cache
 * or clearing other apps' data does not erase MathLock settings.
 */
class PreferencesRepositoryImpl(
    private val dataStore: DataStore<Preferences>
) : PreferencesRepository {

    override val settings: Flow<UserSettings> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs -> prefs.toUserSettings() }

    override suspend fun getSettings(): UserSettings = settings.first()

    override suspend fun setAudioMuted(muted: Boolean) {
        dataStore.edit { prefs ->
            prefs[MathLockPreferences.AUDIO_MUTED] = muted
        }
    }

    override suspend fun setUnlockDurationMinutes(minutes: Int) {
        val clamped = UserSettings.clampUnlockDuration(minutes)
        dataStore.edit { prefs ->
            prefs[MathLockPreferences.UNLOCK_DURATION_MINUTES] = clamped
        }
    }

    override suspend fun setHyperOsTipAcknowledged(acknowledged: Boolean) {
        dataStore.edit { prefs ->
            prefs[MathLockPreferences.HYPER_OS_TIP_ACKNOWLEDGED] = acknowledged
        }
    }

    override suspend fun setOnboardingCompleted(completed: Boolean) {
        dataStore.edit { prefs ->
            prefs[MathLockPreferences.ONBOARDING_COMPLETED] = completed
        }
    }

    override suspend fun setHasDismissedWelcome(dismissed: Boolean) {
        dataStore.edit { prefs ->
            prefs[MathLockPreferences.HAS_DISMISSED_WELCOME] = dismissed
        }
    }

    override suspend fun getChallengeDeadlineEpochMs(packageName: String): Long {
        if (packageName.isBlank()) return 0L
        return dataStore.data
            .catch { exception ->
                if (exception is IOException) emit(emptyPreferences()) else throw exception
            }
            .first()[challengeDeadlineKey(packageName)] ?: 0L
    }

    override suspend fun setChallengeDeadlineEpochMs(packageName: String, deadlineEpochMs: Long) {
        if (packageName.isBlank()) return
        dataStore.edit { prefs ->
            prefs[challengeDeadlineKey(packageName)] = deadlineEpochMs
        }
    }

    override suspend fun clearChallengeDeadline(packageName: String) {
        if (packageName.isBlank()) return
        dataStore.edit { prefs ->
            prefs.remove(challengeDeadlineKey(packageName))
        }
    }

    override fun observePermanentBlockedApps(): Flow<Map<String, Long>> = dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { prefs ->
            val result = mutableMapOf<String, Long>()
            for ((key, value) in prefs.asMap()) {
                val name = key.name
                if (name.startsWith(LEGACY_STRICT_BLOCK_PREFIX) && value is Long && value > 0L) {
                    val pkg = name.removePrefix(LEGACY_STRICT_BLOCK_PREFIX)
                    if (pkg.isNotBlank()) {
                        result.putIfAbsent(pkg, value)
                    }
                } else if (name.startsWith(PERMANENT_BLOCK_PREFIX) && value is Long && value > 0L) {
                    val pkg = name.removePrefix(PERMANENT_BLOCK_PREFIX)
                    if (pkg.isNotBlank()) {
                        result[pkg] = value
                    }
                }
            }
            result
        }

    override suspend fun getPermanentBlockedUntilEpochMs(packageName: String): Long {
        if (packageName.isBlank()) return 0L
        val prefs = dataStore.data
            .catch { exception ->
                if (exception is IOException) emit(emptyPreferences()) else throw exception
            }
            .first()
        val stored = prefs[permanentBlockKey(packageName)]
            ?: prefs[legacyStrictBlockKey(packageName)]
            ?: 0L
        if (stored > 0L && System.currentTimeMillis() >= stored) {
            clearPermanentBlock(packageName)
            return 0L
        }
        return stored
    }

    override suspend fun setPermanentBlockedUntilEpochMs(packageName: String, untilEpochMs: Long) {
        if (packageName.isBlank()) return
        val clamped = PermanentBlockPolicy.clampUntilEpochMs(untilEpochMs, System.currentTimeMillis())
        dataStore.edit { prefs ->
            prefs.remove(legacyStrictBlockKey(packageName))
            if (clamped > 0L) {
                prefs[permanentBlockKey(packageName)] = clamped
            } else {
                prefs.remove(permanentBlockKey(packageName))
            }
        }
    }

    override suspend fun clearPermanentBlock(packageName: String) {
        if (packageName.isBlank()) return
        dataStore.edit { prefs ->
            prefs.remove(permanentBlockKey(packageName))
            prefs.remove(legacyStrictBlockKey(packageName))
        }
    }

    override fun observeAppUnlockDurations(): Flow<Map<String, Int>> = dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { prefs ->
            val result = mutableMapOf<String, Int>()
            for ((key, value) in prefs.asMap()) {
                val name = key.name
                if (name.startsWith(APP_UNLOCK_DURATION_PREFIX) && value is Int) {
                    val pkg = name.removePrefix(APP_UNLOCK_DURATION_PREFIX)
                    if (pkg.isNotBlank()) {
                        result[pkg] = UserSettings.clampUnlockDuration(value)
                    }
                }
            }
            result
        }

    override suspend fun getAppUnlockDurationMinutes(packageName: String): Int {
        if (packageName.isBlank()) return UserSettings.DEFAULT_UNLOCK_DURATION_MINUTES
        val saved = dataStore.data
            .catch { exception ->
                if (exception is IOException) emit(emptyPreferences()) else throw exception
            }
            .first()[appUnlockDurationKey(packageName)]
        return if (saved != null) {
            UserSettings.clampUnlockDuration(saved)
        } else {
            getSettings().unlockDurationMinutes
        }
    }

    override suspend fun setAppUnlockDurationMinutes(packageName: String, minutes: Int) {
        if (packageName.isBlank()) return
        val clamped = UserSettings.clampUnlockDuration(minutes)
        dataStore.edit { prefs ->
            prefs[appUnlockDurationKey(packageName)] = clamped
        }
    }

    override fun observeNoNutNeverLockedUntilEpochMs(): Flow<Long> = dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { prefs -> prefs[MathLockPreferences.NO_NUT_NEVER_LOCKED_UNTIL_EPOCH_MS] ?: 0L }

    override suspend fun getNoNutNeverLockedUntilEpochMs(): Long {
        val stored = observeNoNutNeverLockedUntilEpochMs().first()
        if (stored > 0L && !NoNutNeverPolicy.isActivelyLocked(stored, System.currentTimeMillis())) {
            dataStore.edit { prefs ->
                prefs.remove(MathLockPreferences.NO_NUT_NEVER_LOCKED_UNTIL_EPOCH_MS)
            }
            return 0L
        }
        return stored
    }

    override suspend fun setNoNutNeverLockedUntilEpochMs(untilEpochMs: Long) {
        val now = System.currentTimeMillis()
        dataStore.edit { prefs ->
            val current = prefs[MathLockPreferences.NO_NUT_NEVER_LOCKED_UNTIL_EPOCH_MS] ?: 0L
            val resolved = NoNutNeverPolicy.resolveLockedUntilEpochMs(
                currentUntilEpochMs = current,
                requestedUntilEpochMs = untilEpochMs,
                nowEpochMs = now
            )
            if (resolved > 0L) {
                prefs[MathLockPreferences.NO_NUT_NEVER_LOCKED_UNTIL_EPOCH_MS] = resolved
            } else {
                prefs.remove(MathLockPreferences.NO_NUT_NEVER_LOCKED_UNTIL_EPOCH_MS)
            }
        }
    }

    private fun challengeDeadlineKey(packageName: String): Preferences.Key<Long> =
        longPreferencesKey("challenge_deadline_$packageName")

    private fun permanentBlockKey(packageName: String): Preferences.Key<Long> =
        longPreferencesKey("$PERMANENT_BLOCK_PREFIX$packageName")

    private fun legacyStrictBlockKey(packageName: String): Preferences.Key<Long> =
        longPreferencesKey("$LEGACY_STRICT_BLOCK_PREFIX$packageName")

    private fun appUnlockDurationKey(packageName: String): Preferences.Key<Int> =
        androidx.datastore.preferences.core.intPreferencesKey("$APP_UNLOCK_DURATION_PREFIX$packageName")

    companion object {
        private const val PERMANENT_BLOCK_PREFIX = "permanent_block_until_"
        private const val LEGACY_STRICT_BLOCK_PREFIX = "strict_block_until_"
        private const val APP_UNLOCK_DURATION_PREFIX = "app_unlock_duration_"
    }

    private fun Preferences.toUserSettings(): UserSettings {
        val rawDuration = this[MathLockPreferences.UNLOCK_DURATION_MINUTES]
            ?: UserSettings.DEFAULT_UNLOCK_DURATION_MINUTES
        return UserSettings(
            audioMuted = this[MathLockPreferences.AUDIO_MUTED]
                ?: UserSettings.DEFAULT_AUDIO_MUTED,
            unlockDurationMinutes = UserSettings.clampUnlockDuration(rawDuration),
            hyperOsTipAcknowledged = this[MathLockPreferences.HYPER_OS_TIP_ACKNOWLEDGED]
                ?: UserSettings.DEFAULT_HYPER_OS_TIP_ACKNOWLEDGED,
            onboardingCompleted = this[MathLockPreferences.ONBOARDING_COMPLETED]
                ?: UserSettings.DEFAULT_ONBOARDING_COMPLETED,
            hasDismissedWelcome = this[MathLockPreferences.HAS_DISMISSED_WELCOME]
                ?: UserSettings.DEFAULT_HAS_DISMISSED_WELCOME,
            noNutNeverLockedUntilEpochMs = this[MathLockPreferences.NO_NUT_NEVER_LOCKED_UNTIL_EPOCH_MS]
                ?: UserSettings.DEFAULT_NO_NUT_NEVER_LOCKED_UNTIL_EPOCH_MS
        )
    }
}
