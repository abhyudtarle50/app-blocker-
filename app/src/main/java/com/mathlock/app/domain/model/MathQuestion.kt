package com.mathlock.app.domain.model

enum class QuestionStatus(val storageValue: String) {
    PENDING("PENDING"),
    ANSWERED("ANSWERED");

    companion object {
        fun fromStorage(value: String): QuestionStatus {
            return entries.firstOrNull { it.storageValue == value } ?: PENDING
        }
    }
}

data class MathQuestion(
    val id: String,
    val expression: String,
    val expectedAnswer: Long,
    val difficulty: Int,
    val operation: String,
    val createdAt: Long,
    val fingerprint: String,
    val status: QuestionStatus = QuestionStatus.PENDING,
    val answeredAt: Long? = null
)

/**
 * UI-safe projection that intentionally omits expectedAnswer so it is never
 * rendered, logged, or leaked outside the domain/data validation path.
 */
data class ActiveQuestionPrompt(
    val id: String,
    val expression: String,
    val difficulty: Int,
    val operation: String,
    val createdAt: Long
)

fun MathQuestion.toPrompt(): ActiveQuestionPrompt = ActiveQuestionPrompt(
    id = id,
    expression = expression,
    difficulty = difficulty,
    operation = operation,
    createdAt = createdAt
)

data class UserProgress(
    val profileId: String,
    val currentDifficulty: Int,
    val correctStreak: Int,
    val incorrectStreak: Int,
    val totalAttempts: Long,
    val totalCorrect: Long,
    val updatedAt: Long
)

data class ChallengeAttempt(
    val id: String,
    val questionId: String,
    val difficulty: Int,
    val operation: String,
    val wasCorrect: Boolean,
    val timeTakenMs: Long?,
    val createdAt: Long
)

sealed interface ChallengeSnapshot {
    data class Pending(
        val question: ActiveQuestionPrompt,
        val progress: UserProgress
    ) : ChallengeSnapshot

    data class LastAnswered(
        val questionId: String,
        val expression: String,
        val questionDifficulty: Int,
        val wasCorrect: Boolean,
        val progress: UserProgress,
        val answeredAt: Long
    ) : ChallengeSnapshot
}
