package com.mathlock.app.domain.math

import com.mathlock.app.domain.model.UserProgress

/**
 * Mastery-based difficulty progression (10 correct solves per level, Levels 1..6).
 *
 * Rules:
 * - Bounds: Level 1..6, starting at Level 1.
 * - ONLY a correct answer increments `correctStreak` (levelSolvedCount) by 1.
 * - Wrong answers, timeouts, and newly generated questions NEVER advance `currentDifficulty`
 *   or `correctStreak`.
 * - When `correctStreak` reaches 10 (and `currentDifficulty < 6`), promote by +1 and reset
 *   `correctStreak = 0`.
 * - At Level 6, keep `currentDifficulty = 6` and keep counting total solves.
 */
class DifficultyController(
    val minLevel: Int = MIN_LEVEL,
    val maxLevel: Int = MAX_LEVEL,
    val correctStreakForPromotion: Int = CORRECT_STREAK_FOR_PROMOTION
) {
    init {
        require(minLevel >= 1) { "minLevel must be >= 1" }
        require(maxLevel >= minLevel) { "maxLevel must be >= minLevel" }
        require(correctStreakForPromotion >= 1) { "correctStreakForPromotion must be >= 1" }
    }

    fun initialProgress(profileId: String, nowMs: Long): UserProgress = UserProgress(
        profileId = profileId,
        currentDifficulty = minLevel,
        correctStreak = 0,
        incorrectStreak = 0,
        totalAttempts = 0L,
        totalCorrect = 0L,
        updatedAt = nowMs
    )

    fun clampLevel(level: Int): Int = level.coerceIn(minLevel, maxLevel)

    fun applyResult(
        current: UserProgress,
        wasCorrect: Boolean,
        nowMs: Long
    ): UserProgress {
        val currentLevel = clampLevel(current.currentDifficulty)

        return if (wasCorrect) {
            val nextSolved = current.correctStreak + 1
            if (currentLevel < maxLevel && nextSolved >= correctStreakForPromotion) {
                UserProgress(
                    profileId = current.profileId,
                    currentDifficulty = clampLevel(currentLevel + 1),
                    correctStreak = 0,
                    incorrectStreak = 0,
                    totalAttempts = current.totalAttempts + 1L,
                    totalCorrect = current.totalCorrect + 1L,
                    updatedAt = nowMs
                )
            } else {
                UserProgress(
                    profileId = current.profileId,
                    currentDifficulty = currentLevel,
                    correctStreak = nextSolved,
                    incorrectStreak = 0,
                    totalAttempts = current.totalAttempts + 1L,
                    totalCorrect = current.totalCorrect + 1L,
                    updatedAt = nowMs
                )
            }
        } else {
            // Wrong answers never advance level or levelSolvedCount.
            UserProgress(
                profileId = current.profileId,
                currentDifficulty = currentLevel,
                correctStreak = current.correctStreak,
                incorrectStreak = current.incorrectStreak + 1,
                totalAttempts = current.totalAttempts + 1L,
                totalCorrect = current.totalCorrect,
                updatedAt = nowMs
            )
        }
    }

    companion object {
        const val MIN_LEVEL = 1
        const val MAX_LEVEL = 6
        const val CORRECT_STREAK_FOR_PROMOTION = 10

        fun topicLabel(level: Int): String = when (level.coerceIn(MIN_LEVEL, MAX_LEVEL)) {
            1 -> "Addition & Subtraction"
            2 -> "Times Tables & Division"
            3 -> "Division & 2-Digit × 1-Digit"
            4 -> "Order of Operations"
            5 -> "Squares, Roots & Percentages"
            else -> "2-Digit Multiplication & Algebra"
        }
    }
}
