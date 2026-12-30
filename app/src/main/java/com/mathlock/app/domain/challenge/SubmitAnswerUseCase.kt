package com.mathlock.app.domain.challenge

import com.mathlock.app.domain.model.AnswerSubmissionResult
import com.mathlock.app.domain.repository.ChallengeRepository

/**
 * Validates raw user input and delegates atomic single-attempt submission to the repository.
 *
 * Blank, non-numeric, or out-of-range inputs return [AnswerSubmissionResult.InvalidInput]
 * without touching the database or consuming the active question.
 */
class SubmitAnswerUseCase(
    private val repository: ChallengeRepository
) {
    suspend operator fun invoke(
        questionId: String,
        rawInput: String
    ): AnswerSubmissionResult {
        val parsed = parseNumericAnswer(rawInput)
            ?: return AnswerSubmissionResult.InvalidInput(
                when {
                    rawInput.isBlank() -> "Enter a whole number before submitting."
                    rawInput.trim().matches(OPTIONAL_SIGNED_DIGITS) ->
                        "That number is outside the supported range."
                    else -> "Enter a valid whole number (digits only)."
                }
            )

        return repository.submitAnswer(
            questionId = questionId,
            submittedAnswer = parsed
        )
    }

    private fun parseNumericAnswer(rawInput: String): Long? {
        val trimmed = rawInput.trim()
        if (!trimmed.matches(OPTIONAL_SIGNED_DIGITS)) return null
        return trimmed.toLongOrNull()
    }

    private companion object {
        val OPTIONAL_SIGNED_DIGITS = Regex("^-?\\d+$")
    }
}
