package com.mathlock.app.domain.math

import org.junit.Assert.assertEquals
import org.junit.Test

class DifficultyControllerTest {

    private val controller = DifficultyController()

    @Test
    fun newProgress_startsAtLevel1() {
        val progress = controller.initialProgress(profileId = "p1", nowMs = 100L)
        assertEquals(1, progress.currentDifficulty)
        assertEquals(0, progress.correctStreak)
        assertEquals(0, progress.incorrectStreak)
        assertEquals(0L, progress.totalAttempts)
        assertEquals(0L, progress.totalCorrect)
    }

    @Test
    fun tenCorrectSolves_promotesOneLevelAndResetsSolvedCount() {
        var progress = controller.initialProgress("p1", 10L)

        repeat(9) { idx ->
            progress = controller.applyResult(progress, wasCorrect = true, nowMs = 20L + idx)
            assertEquals(1, progress.currentDifficulty)
            assertEquals(idx + 1, progress.correctStreak)
        }

        progress = controller.applyResult(progress, wasCorrect = true, nowMs = 40L)
        assertEquals(2, progress.currentDifficulty)
        assertEquals(0, progress.correctStreak)
        assertEquals(10L, progress.totalAttempts)
        assertEquals(10L, progress.totalCorrect)
    }

    @Test
    fun wrongAnswers_neverAdvanceLevelOrSolvedCount() {
        var progress = controller.initialProgress("p1", 10L)
        repeat(4) { idx ->
            progress = controller.applyResult(progress, wasCorrect = true, nowMs = 20L + idx)
        }
        assertEquals(1, progress.currentDifficulty)
        assertEquals(4, progress.correctStreak)

        progress = controller.applyResult(progress, wasCorrect = false, nowMs = 40L)
        assertEquals(1, progress.currentDifficulty)
        assertEquals(4, progress.correctStreak)
        assertEquals(1, progress.incorrectStreak)
        assertEquals(5L, progress.totalAttempts)
        assertEquals(4L, progress.totalCorrect)
    }

    @Test
    fun level6_keepsLevelAt6AndCountsTotalSolves() {
        var progress = controller.initialProgress("p1", 10L).copy(currentDifficulty = 6)

        progress = controller.applyResult(progress, wasCorrect = false, nowMs = 20L)
        assertEquals(6, progress.currentDifficulty)

        repeat(12) { idx ->
            progress = controller.applyResult(progress, wasCorrect = true, nowMs = 30L + idx)
        }
        assertEquals(6, progress.currentDifficulty)
        assertEquals(12, progress.correctStreak)
        assertEquals(12L, progress.totalCorrect)

        val lowProgress = controller.initialProgress("p1", 10L).copy(currentDifficulty = 0)
        val afterLowCorrect = controller.applyResult(lowProgress, wasCorrect = true, nowMs = 20L)
        assertEquals(1, afterLowCorrect.currentDifficulty)
    }

    @Test
    fun correctAfterWrong_resetsIncorrectStreakAndKeepsProgress() {
        var progress = controller.initialProgress("p1", 10L)
        progress = controller.applyResult(progress, wasCorrect = false, nowMs = 20L)
        assertEquals(1, progress.incorrectStreak)
        assertEquals(1, progress.currentDifficulty)
        assertEquals(0, progress.correctStreak)

        progress = controller.applyResult(progress, wasCorrect = true, nowMs = 30L)
        assertEquals(0, progress.incorrectStreak)
        assertEquals(1, progress.correctStreak)
        assertEquals(1, progress.currentDifficulty)
    }
}
