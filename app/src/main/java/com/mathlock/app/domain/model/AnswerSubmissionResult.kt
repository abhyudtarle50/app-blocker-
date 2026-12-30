package com.mathlock.app.domain.model

sealed interface AnswerSubmissionResult {
    /**
     * A valid numeric answer was accepted and committed atomically.
     *
     * Note: [passedChallenge] is strictly a local Phase 2 demo result.
     * External app unlocking is NOT implemented in Phase 2, and a wrong answer
     * always has [passedChallenge] = false and [unlockAllowed] = false.
     */
    data class Submitted(
        val questionId: String,
        val expression: String,
        val questionDifficulty: Int,
        val wasCorrect: Boolean,
        val previousDifficulty: Int,
        val nextDifficulty: Int,
        val updatedProgress: UserProgress,
        val attemptId: String,
        val answeredAt: Long
    ) : AnswerSubmissionResult {
        val passedChallenge: Boolean get() = wasCorrect
        val unlockAllowed: Boolean get() = wasCorrect
    }

    /**
     * Returned when a question was already consumed by an earlier submission
     * (including rapid double taps or concurrent callbacks).
     */
    data class AlreadyAnswered(val questionId: String) : AnswerSubmissionResult

    /**
     * Returned when the referenced question ID does not exist locally.
     */
    data class QuestionNotFound(val questionId: String) : AnswerSubmissionResult

    /**
     * Returned when raw text input is blank, non-numeric, or outside Long range.
     * Does NOT consume the question.
     */
    data class InvalidInput(val message: String) : AnswerSubmissionResult
}
