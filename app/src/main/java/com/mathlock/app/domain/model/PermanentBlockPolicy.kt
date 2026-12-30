package com.mathlock.app.domain.model

data class PermanentBlockPreset(
    val label: String,
    val durationMs: Long
)

enum class PermanentBlockUnit(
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
    HOURS(
        tabLabel = "Hours",
        chipSuffix = "h",
        singularLabel = "hour",
        pluralLabel = "hours",
        minValue = 1,
        maxValue = 23,
        unitMs = PermanentBlockPolicy.ONE_HOUR_MS,
        quickSelectValues = listOf(1, 3, 6, 12),
        defaultValue = 6
    ),
    DAYS(
        tabLabel = "Days",
        chipSuffix = "d",
        singularLabel = "day",
        pluralLabel = "days",
        minValue = 1,
        maxValue = 30,
        unitMs = PermanentBlockPolicy.ONE_DAY_MS,
        quickSelectValues = listOf(1, 3, 7, 15),
        defaultValue = 15
    ),
    MONTHS(
        tabLabel = "Months",
        chipSuffix = "m",
        singularLabel = "month",
        pluralLabel = "months",
        minValue = 1,
        maxValue = 6,
        unitMs = PermanentBlockPolicy.ONE_MONTH_MS,
        quickSelectValues = listOf(1, 2, 3, 6),
        defaultValue = 1
    )
}

/**
 * Pure policy helpers for irreversible "Permanent Block" mode.
 *
 * Caps duration strictly at 6 months (180 days) and provides human-readable
 * remaining-time formatting for the Apps screen and blocked overlay.
 */
object PermanentBlockPolicy {
    const val ONE_HOUR_MS = 60L * 60L * 1000L
    const val ONE_DAY_MS = 24L * ONE_HOUR_MS
    const val ONE_MONTH_MS = 30L * ONE_DAY_MS
    const val MIN_DURATION_MS = ONE_HOUR_MS
    const val MAX_DURATION_DAYS = 180L
    const val MAX_DURATION_MS = MAX_DURATION_DAYS * ONE_DAY_MS

    val PRESETS: List<PermanentBlockPreset> = listOf(
        PermanentBlockPreset(label = "15 days", durationMs = 15L * ONE_DAY_MS),
        PermanentBlockPreset(label = "1 month", durationMs = 30L * ONE_DAY_MS),
        PermanentBlockPreset(label = "3 months", durationMs = 90L * ONE_DAY_MS),
        PermanentBlockPreset(label = "6 months (Max)", durationMs = MAX_DURATION_MS)
    )

    fun clampUnitValue(unit: PermanentBlockUnit, value: Int): Int =
        value.coerceIn(unit.minValue, unit.maxValue)

    fun durationMsFor(unit: PermanentBlockUnit, value: Int): Long {
        val clamped = clampUnitValue(unit, value)
        return (clamped.toLong() * unit.unitMs).coerceIn(MIN_DURATION_MS, MAX_DURATION_MS)
    }

    fun formatDurationLabel(unit: PermanentBlockUnit, value: Int): String {
        val clamped = clampUnitValue(unit, value)
        val unitWord = if (clamped == 1) unit.singularLabel else unit.pluralLabel
        return "$clamped $unitWord"
    }

    fun toPreset(unit: PermanentBlockUnit, value: Int): PermanentBlockPreset =
        PermanentBlockPreset(
            label = formatDurationLabel(unit, value),
            durationMs = durationMsFor(unit, value)
        )

    fun clampDurationMs(durationMs: Long): Long =
        durationMs.coerceIn(0L, MAX_DURATION_MS)

    fun clampUntilEpochMs(untilEpochMs: Long, nowEpochMs: Long): Long {
        if (untilEpochMs <= nowEpochMs) return 0L
        return untilEpochMs.coerceAtMost(nowEpochMs + MAX_DURATION_MS)
    }

    fun isActivelyBlocked(untilEpochMs: Long, nowEpochMs: Long): Boolean =
        untilEpochMs > nowEpochMs

    fun formatRemaining(untilEpochMs: Long, nowEpochMs: Long): String {
        val remainingMs = (untilEpochMs - nowEpochMs).coerceAtLeast(0L)
        if (remainingMs == 0L) return "Block ended"

        val totalMinutes = (remainingMs + 59_999L) / 60_000L
        val days = totalMinutes / (24L * 60L)
        val hours = (totalMinutes % (24L * 60L)) / 60L
        val minutes = totalMinutes % 60L

        return when {
            days > 0L && hours > 0L -> {
                val dayWord = if (days == 1L) "day" else "days"
                val hrWord = if (hours == 1L) "hr" else "hrs"
                "$days $dayWord $hours $hrWord left"
            }
            days > 0L -> {
                val dayWord = if (days == 1L) "day" else "days"
                "$days $dayWord left"
            }
            hours > 0L && minutes > 0L -> {
                val hrWord = if (hours == 1L) "hr" else "hrs"
                "$hours $hrWord $minutes min left"
            }
            hours > 0L -> {
                val hrWord = if (hours == 1L) "hr" else "hrs"
                "$hours $hrWord left"
            }
            else -> "$minutes min left"
        }
    }
}
