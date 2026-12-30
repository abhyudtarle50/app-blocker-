package com.mathlock.app.data.repository

import android.database.sqlite.SQLiteConstraintException
import androidx.room.withTransaction
import com.mathlock.app.data.local.MathLockDatabase
import com.mathlock.app.data.local.entity.ChallengeAttemptEntity
import com.mathlock.app.data.local.entity.toDomain
import com.mathlock.app.data.local.entity.toEntity
import com.mathlock.app.domain.math.DifficultyController
import com.mathlock.app.domain.model.AnswerSubmissionResult
import com.mathlock.app.domain.model.ChallengeSnapshot
import com.mathlock.app.domain.model.MathQuestion
import com.mathlock.app.domain.model.QuestionStatus
import com.mathlock.app.domain.model.UserProgress
import com.mathlock.app.domain.model.toPrompt
import com.mathlock.app.domain.repository.ChallengeRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

/**
 * Room-backed implementation of [ChallengeRepository].
 *
 * Single-attempt enforcement relies on three layers inside one atomic Room transaction:
 * 1. Explicit status check (`status == PENDING`).
 * 2. Conditional SQL UPDATE (`WHERE id = :id AND status = 'PENDING'`) checking rows affected == 1.
 * 3. UNIQUE index on `challenge_attempts.questionId` (rolls back on constraint violation).
 */
class ChallengeRepositoryImpl(
    private val database: MathLockDatabase,
    private val profileIdProvider: () -> String,
    private val difficultyController: DifficultyController,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val idProvider: () -> String = { UUID.randomUUID().toString() }
) : ChallengeRepository {

    private val questionDao = database.questionDao()
    private val attemptDao = database.attemptDao()
    private val progressDao = database.userProgressDao()

    override suspend fun getOrCreateProgress(): UserProgress {
        val profileId = profileIdProvider()
        return database.withTransaction {
            val existing = progressDao.getByProfileId(profileId)
            if (existing != null) {
                existing.toDomain()
            } else {
                val initial = difficultyController.initialProgress(profileId, clock())
                progressDao.upsert(initial.toEntity())
                initial
            }
        }
    }

    override fun observeProgress(): Flow<UserProgress?> {
        return progressDao.observeByProfileId(profileIdProvider()).map { it?.toDomain() }
    }

    override suspend fun getPendingQuestion(): MathQuestion? {
        return questionDao.getLatestPending(profileIdProvider())?.toDomain()
    }

    override suspend fun getPendingQuestionForPackage(targetPackageName: String?): MathQuestion? {
        return questionDao.getLatestPendingForPackage(
            profileId = profileIdProvider(),
            targetPackageName = targetPackageName
        )?.toDomain()
    }

    override suspend fun getLatestSnapshot(): ChallengeSnapshot? {
        val profileId = profileIdProvider()
        return database.withTransaction {
            val progress = progressDao.getByProfileId(profileId)?.toDomain()
                ?: difficultyController.initialProgress(profileId, clock()).also {
                    progressDao.upsert(it.toEntity())
                }

            val pending = questionDao.getLatestPending(profileId)?.toDomain()
            if (pending != null) {
                return@withTransaction ChallengeSnapshot.Pending(
                    question = pending.toPrompt(),
                    progress = progress
                )
            }

            val latest = questionDao.getLatest(profileId)?.toDomain()
                ?: return@withTransaction null
            val attempt = attemptDao.getByQuestionId(latest.id)
                ?: return@withTransaction null

            ChallengeSnapshot.LastAnswered(
                questionId = latest.id,
                expression = latest.expression,
                questionDifficulty = latest.difficulty,
                wasCorrect = attempt.wasCorrect,
                progress = progress,
                answeredAt = latest.answeredAt ?: attempt.createdAt
            )
        }
    }

    override suspend fun getRecentFingerprints(limit: Int): Set<String> {
        if (limit <= 0) return emptySet()
        return questionDao.getRecentFingerprints(profileIdProvider(), limit).toSet()
    }

    override suspend fun getRecentFingerprintsForPackage(
        targetPackageName: String?,
        limit: Int
    ): Set<String> {
        if (limit <= 0) return emptySet()
        return questionDao.getRecentFingerprintsForPackage(
            profileId = profileIdProvider(),
            targetPackageName = targetPackageName,
            limit = limit
        ).toSet()
    }

    override suspend fun savePendingQuestion(question: MathQuestion): MathQuestion {
        return savePendingQuestionForPackage(question, targetPackageName = null)
    }

    override suspend fun savePendingQuestionForPackage(
        question: MathQuestion,
        targetPackageName: String?
    ): MathQuestion {
        val profileId = profileIdProvider()
        return database.withTransaction {
            val existingPending = questionDao.getLatestPendingForPackage(profileId, targetPackageName)
            if (existingPending != null) {
                return@withTransaction existingPending.toDomain()
            }
            val pendingQuestion = question.copy(
                status = QuestionStatus.PENDING,
                answeredAt = null
            )
            questionDao.insert(
                pendingQuestion.toEntity(profileId).copy(targetPackageName = targetPackageName)
            )
            pendingQuestion
        }
    }

    override suspend fun submitAnswer(
        questionId: String,
        submittedAnswer: Long
    ): AnswerSubmissionResult {
        val profileId = profileIdProvider()
        val nowMs = clock()

        return try {
            database.withTransaction {
                val question = questionDao.getById(questionId)
                    ?: return@withTransaction AnswerSubmissionResult.QuestionNotFound(questionId)

                if (question.profileId != profileId) {
                    return@withTransaction AnswerSubmissionResult.QuestionNotFound(questionId)
                }

                if (question.status != QuestionStatus.PENDING.storageValue) {
                    return@withTransaction AnswerSubmissionResult.AlreadyAnswered(questionId)
                }

                val rowsUpdated = questionDao.markAnsweredIfPending(
                    questionId = questionId,
                    answeredAt = nowMs
                )
                if (rowsUpdated != 1) {
                    return@withTransaction AnswerSubmissionResult.AlreadyAnswered(questionId)
                }

                val wasCorrect = submittedAnswer == question.expectedAnswer
                val timeTakenMs = (nowMs - question.createdAt).coerceAtLeast(0L)
                val attemptId = idProvider()

                attemptDao.insert(
                    ChallengeAttemptEntity(
                        id = attemptId,
                        profileId = profileId,
                        questionId = question.id,
                        difficulty = question.difficulty,
                        operation = question.operation,
                        wasCorrect = wasCorrect,
                        timeTakenMs = timeTakenMs,
                        createdAt = nowMs
                    )
                )

                val currentProgress = progressDao.getByProfileId(profileId)?.toDomain()
                    ?: difficultyController.initialProgress(profileId, nowMs)
                val updatedProgress = difficultyController.applyResult(
                    current = currentProgress,
                    wasCorrect = wasCorrect,
                    nowMs = nowMs
                )
                progressDao.upsert(updatedProgress.toEntity())

                AnswerSubmissionResult.Submitted(
                    questionId = question.id,
                    expression = question.expression,
                    questionDifficulty = question.difficulty,
                    wasCorrect = wasCorrect,
                    previousDifficulty = currentProgress.currentDifficulty,
                    nextDifficulty = updatedProgress.currentDifficulty,
                    updatedProgress = updatedProgress,
                    attemptId = attemptId,
                    answeredAt = nowMs
                )
            }
        } catch (_: SQLiteConstraintException) {
            AnswerSubmissionResult.AlreadyAnswered(questionId)
        }
    }
}
