package com.mathlock.app.domain.model

data class UserSettings(
    val audioMuted: Boolean = DEFAULT_AUDIO_MUTED,
    val unlockDurationMinutes: Int = DEFAULT_UNLOCK_DURATION_MINUTES,
    val hyperOsTipAcknowledged: Boolean = DEFAULT_HYPER_OS_TIP_ACKNOWLEDGED,
    val onboardingCompleted: Boolean = DEFAULT_ONBOARDING_COMPLETED,
    val hasDismissedWelcome: Boolean = DEFAULT_HAS_DISMISSED_WELCOME,
    val noNutNeverLockedUntilEpochMs: Long = DEFAULT_NO_NUT_NEVER_LOCKED_UNTIL_EPOCH_MS
) {
    init {
        require(unlockDurationMinutes in MIN_UNLOCK_DURATION_MINUTES..MAX_UNLOCK_DURATION_MINUTES) {
            "unlockDurationMinutes must be in $MIN_UNLOCK_DURATION_MINUTES..$MAX_UNLOCK_DURATION_MINUTES"
        }
    }

    companion object {
        const val DEFAULT_AUDIO_MUTED = false
        const val DEFAULT_UNLOCK_DURATION_MINUTES = 15
        const val DEFAULT_HYPER_OS_TIP_ACKNOWLEDGED = false
        const val DEFAULT_ONBOARDING_COMPLETED = false
        const val DEFAULT_HAS_DISMISSED_WELCOME = false
        const val DEFAULT_NO_NUT_NEVER_LOCKED_UNTIL_EPOCH_MS = 0L
        const val MIN_UNLOCK_DURATION_MINUTES = 1
        const val MAX_UNLOCK_DURATION_MINUTES = 60

        fun clampUnlockDuration(minutes: Int): Int =
            minutes.coerceIn(MIN_UNLOCK_DURATION_MINUTES, MAX_UNLOCK_DURATION_MINUTES)
    }
}
