package com.mathlock.app.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore

val Context.mathLockDataStore: DataStore<Preferences> by preferencesDataStore(
    name = MathLockPreferences.STORE_NAME
)

object MathLockPreferences {
    const val STORE_NAME = "mathlock_settings"

    val AUDIO_MUTED = booleanPreferencesKey("audio_muted")
    val UNLOCK_DURATION_MINUTES = intPreferencesKey("unlock_duration_minutes")
    val HYPER_OS_TIP_ACKNOWLEDGED = booleanPreferencesKey("hyper_os_tip_acknowledged")
    val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
    val HAS_DISMISSED_WELCOME = booleanPreferencesKey("has_dismissed_welcome")
    val LOCAL_PROFILE_METADATA = stringPreferencesKey("local_profile_metadata")
}
