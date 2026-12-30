package com.mathlock.app.domain.repository

import com.mathlock.app.domain.model.AnswerSubmissionResult
import com.mathlock.app.domain.model.ChallengeSnapshot
import com.mathlock.app.domain.model.MathQuestion
import com.mathlock.app.domain.model.UserProgress
import kotlinx.coroutines.flow.Flow

interface ChallengeRepository {
    suspend fun getOrCreateProgress(): UserProgress

    fun observeProgress(): Flow<UserProgress?>

    suspend fun getPendingQuestion(): MathQuestion?

    suspend fun getPendingQuestionForPackage(targetPackageName: String?): MathQuestion? =
        getPendingQuestion()

    suspend fun getLatestSnapshot(): ChallengeSnapshot?

    suspend fun getRecentFingerprints(limit: Int): Set<String>

    suspend fun getRecentFingerprintsForPackage(
        targetPackageName: String?,
        limit: Int
    ): Set<String> = getRecentFingerprints(limit)

    suspend fun savePendingQuestion(question: MathQuestion): MathQuestion

    suspend fun savePendingQuestionForPackage(
        question: MathQuestion,
        targetPackageName: String?
    ): MathQuestion = savePendingQuestion(question)

    /**
     * Atomically checks the question is PENDING, validates [submittedAnswer],
     * records exactly one attempt, marks the question ANSWERED, and updates
     * progress using DifficultyController.
     */
    suspend fun submitAnswer(
        questionId: String,
        submittedAnswer: Long
    ): AnswerSubmissionResult
}
