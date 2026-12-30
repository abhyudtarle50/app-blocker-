package com.mathlock.app.domain.model

data class InstalledApp(
    val packageName: String,
    val displayName: String,
    val isProtected: Boolean,
    val permanentBlockedUntilEpochMs: Long = 0L,
    val unlockDurationMinutes: Int = UserSettings.DEFAULT_UNLOCK_DURATION_MINUTES
) {
    fun isPermanentlyBlocked(now: Long = System.currentTimeMillis()): Boolean =
        permanentBlockedUntilEpochMs > now
}
