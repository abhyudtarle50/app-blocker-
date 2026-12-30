package com.mathlock.app.data.local

import android.content.Context
import java.util.UUID

/**
 * Creates and persists a single random local installation profile identifier.
 * Real multi-account separation belongs to the later Supabase phase.
 */
class LocalProfileProvider(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    @Volatile
    private var cachedId: String? = null

    fun getOrCreateProfileId(): String {
        cachedId?.let { return it }
        return synchronized(this) {
            cachedId ?: run {
                val existing = prefs.getString(KEY_PROFILE_ID, null)
                val resolved = if (!existing.isNullOrBlank()) {
                    existing
                } else {
                    UUID.randomUUID().toString().also { generated ->
                        prefs.edit().putString(KEY_PROFILE_ID, generated).apply()
                    }
                }
                cachedId = resolved
                resolved
            }
        }
    }

    private companion object {
        const val PREFS_NAME = "mathlock_local_profile"
        const val KEY_PROFILE_ID = "local_profile_id"
    }
}
