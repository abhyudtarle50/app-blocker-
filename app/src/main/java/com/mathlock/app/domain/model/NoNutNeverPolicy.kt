package com.mathlock.app.domain.model

data class NoNutNeverPreset(
    val label: String,
    val durationMs: Long
)

enum class NoNutNeverUnit(
    val tabLabel: String,
    val chipSuffix: String,
    val singularLabel: String,
    val pluralLabel: String,
    val minValue: Int,
    val maxValue: Int,
    val unitMs: Long,
    val quickSelectValues: List<Int>,
    val defaultValue: Int
) {
    WEEKS(
        tabLabel = "Weeks",
        chipSuffix = "w",
        singularLabel = "week",
        pluralLabel = "weeks",
        minValue = 1,
        maxValue = 4,
        unitMs = NoNutNeverPolicy.ONE_WEEK_MS,
        quickSelectValues = listOf(1, 2, 3, 4),
        defaultValue = 1
    ),
    MONTHS(
        tabLabel = "Months",
        chipSuffix = "m",
        singularLabel = "month",
        pluralLabel = "months",
        minValue = 1,
        maxValue = 12,
        unitMs = NoNutNeverPolicy.ONE_MONTH_MS,
        quickSelectValues = listOf(1, 3, 6, 12),
        defaultValue = 1
    )
}

/**
 * Pure policy helpers for timer-locked "No Nut Never" adult-site filtering.
 *
 * Enforces a minimum commitment lock of 1 week (7 days) and caps at 1 year (365 days).
 * While active, the feature cannot be disabled or shortened until the lock expires.
 */
object NoNutNeverPolicy {
    const val ONE_DAY_MS = PermanentBlockPolicy.ONE_DAY_MS
    const val ONE_WEEK_MS = 7L * ONE_DAY_MS
    const val ONE_MONTH_MS = 30L * ONE_DAY_MS
    const val MIN_LOCK_DAYS = 7L
    const val MAX_LOCK_DAYS = 365L
    const val MIN_LOCK_MS = MIN_LOCK_DAYS * ONE_DAY_MS
    const val MAX_LOCK_MS = MAX_LOCK_DAYS * ONE_DAY_MS

    const val PRIVATE_DNS_HOSTNAME = "family.cloudflare-dns.com"

    val PRESETS: List<NoNutNeverPreset> = listOf(
        NoNutNeverPreset(label = "1 week", durationMs = ONE_WEEK_MS),
        NoNutNeverPreset(label = "2 weeks", durationMs = 2L * ONE_WEEK_MS),
        NoNutNeverPreset(label = "1 month", durationMs = ONE_MONTH_MS),
        NoNutNeverPreset(label = "3 months", durationMs = 3L * ONE_MONTH_MS),
        NoNutNeverPreset(label = "6 months", durationMs = 6L * ONE_MONTH_MS),
        NoNutNeverPreset(label = "1 year", durationMs = MAX_LOCK_MS)
    )

    fun clampUnitValue(unit: NoNutNeverUnit, value: Int): Int =
        value.coerceIn(unit.minValue, unit.maxValue)

    fun durationMsFor(unit: NoNutNeverUnit, value: Int): Long {
        val clamped = clampUnitValue(unit, value)
        return (clamped.toLong() * unit.unitMs).coerceIn(MIN_LOCK_MS, MAX_LOCK_MS)
    }

    fun formatDurationLabel(unit: NoNutNeverUnit, value: Int): String {
        val clamped = clampUnitValue(unit, value)
        val unitWord = if (clamped == 1) unit.singularLabel else unit.pluralLabel
        return "$clamped $unitWord"
    }

    fun clampNewLockDurationMs(durationMs: Long): Long =
        durationMs.coerceIn(MIN_LOCK_MS, MAX_LOCK_MS)

    /**
     * Resolves a requested lock-end epoch timestamp while preventing early cancellation
     * or shortening of an already active lock.
     */
    fun resolveLockedUntilEpochMs(
        currentUntilEpochMs: Long,
        requestedUntilEpochMs: Long,
        nowEpochMs: Long
    ): Long {
        val currentActive = isActivelyLocked(currentUntilEpochMs, nowEpochMs)
        if (requestedUntilEpochMs <= nowEpochMs) {
            return if (currentActive) currentUntilEpochMs else 0L
        }
        val minAllowed = if (currentActive) {
            currentUntilEpochMs
        } else {
            nowEpochMs + MIN_LOCK_MS
        }
        val maxAllowed = nowEpochMs + MAX_LOCK_MS
        return requestedUntilEpochMs.coerceIn(minAllowed, maxAllowed.coerceAtLeast(minAllowed))
    }

    fun isActivelyLocked(untilEpochMs: Long, nowEpochMs: Long): Boolean =
        untilEpochMs > nowEpochMs

    fun formatRemaining(untilEpochMs: Long, nowEpochMs: Long): String {
        if (!isActivelyLocked(untilEpochMs, nowEpochMs)) return "Unlocked"
        return PermanentBlockPolicy.formatRemaining(untilEpochMs, nowEpochMs)
    }
}
