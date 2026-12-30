package com.mathlock.app.domain.challenge

import com.mathlock.app.domain.math.DifficultyController
import com.mathlock.app.domain.math.MathQuestionGenerator
import com.mathlock.app.domain.model.AnswerSubmissionResult
import com.mathlock.app.domain.model.ChallengeSnapshot
import com.mathlock.app.domain.model.MathQuestion
import com.mathlock.app.domain.model.QuestionStatus
import com.mathlock.app.domain.model.UserProgress
import com.mathlock.app.domain.repository.ChallengeRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ChallengeSubmissionTest {

    @Test
    fun invalidInputs_doNotConsumeQuestion() = runTest {
        val repo = InMemoryTransactionalChallengeRepository()
        val generator = deterministicGenerator()
        val loadUseCase = GetOrCreateActiveQuestionUseCase(repo, generator)
        val submitUseCase = SubmitAnswerUseCase(repo)

        val pending = loadUseCase.loadCurrent() as ChallengeSnapshot.Pending

        assertTrue(submitUseCase(pending.question.id, "") is AnswerSubmissionResult.InvalidInput)
        assertTrue(submitUseCase(pending.question.id, "   ") is AnswerSubmissionResult.InvalidInput)
        assertTrue(submitUseCase(pending.question.id, "12.5") is AnswerSubmissionResult.InvalidInput)
        assertTrue(submitUseCase(pending.question.id, "abc") is AnswerSubmissionResult.InvalidInput)
        assertTrue(
            submitUseCase(pending.question.id, "999999999999999999999999999999")
                is AnswerSubmissionResult.InvalidInput
        )

        assertEquals(0, repo.attemptCountFor(pending.question.id))
        assertEquals(QuestionStatus.PENDING, repo.storedQuestion(pending.question.id)?.status)
    }

    @Test
    fun correctAnswer_isAcceptedOnce_andSecondSubmissionIsRejected() = runTest {
        val repo = InMemoryTransactionalChallengeRepository()
        val loadUseCase = GetOrCreateActiveQuestionUseCase(repo, deterministicGenerator())
        val submitUseCase = SubmitAnswerUseCase(repo)

        val pending = loadUseCase.loadCurrent() as ChallengeSnapshot.Pending
        val expected = repo.storedQuestion(pending.question.id)!!.expectedAnswer

        val first = submitUseCase(pending.question.id, expected.toString())
        assertTrue(first is AnswerSubmissionResult.Submitted)
        first as AnswerSubmissionResult.Submitted
        assertTrue(first.wasCorrect)
        assertTrue(first.passedChallenge)
        assertEquals(1, repo.attemptCountFor(pending.question.id))

        val second = submitUseCase(pending.question.id, expected.toString())
        assertTrue(second is AnswerSubmissionResult.AlreadyAnswered)
        assertEquals(1, repo.attemptCountFor(pending.question.id))
        assertEquals(1L, repo.getOrCreateProgress().totalAttempts)
    }

    @Test
    fun wrongAnswer_consumesQuestion_neverUnlocks_andPromotesDifficulty() = runTest {
        val repo = InMemoryTransactionalChallengeRepository()
        val loadUseCase = GetOrCreateActiveQuestionUseCase(repo, deterministicGenerator())
        val submitUseCase = SubmitAnswerUseCase(repo)

        val pending = loadUseCase.loadCurrent() as ChallengeSnapshot.Pending
        val expected = repo.storedQuestion(pending.question.id)!!.expectedAnswer

        val result = submitUseCase(pending.question.id, (expected + 1L).toString())
        assertTrue(result is AnswerSubmissionResult.Submitted)
        result as AnswerSubmissionResult.Submitted
        assertFalse(result.wasCorrect)
        assertFalse(result.passedChallenge)
        assertFalse(result.unlockAllowed)
        assertEquals(1, result.previousDifficulty)
        assertEquals(1, result.nextDifficulty)
        assertEquals(0, result.updatedProgress.correctStreak)
        assertEquals(1, result.updatedProgress.incorrectStreak)

        // Question cannot be reopened as pending
        val reloaded = loadUseCase.loadCurrent()
        assertTrue(reloaded is ChallengeSnapshot.LastAnswered)
        reloaded as ChallengeSnapshot.LastAnswered
        assertEquals(pending.question.id, reloaded.questionId)
        assertFalse(reloaded.wasCorrect)

        // Submitting the correct answer afterward is rejected
        val retry = submitUseCase(pending.question.id, expected.toString())
        assertTrue(retry is AnswerSubmissionResult.AlreadyAnswered)
        assertEquals(1, repo.attemptCountFor(pending.question.id))
    }

    @Test
    fun concurrentSubmissions_createExactlyOneAttempt_andUpdateDifficultyOnce() = runTest {
        val repo = InMemoryTransactionalChallengeRepository()
        val loadUseCase = GetOrCreateActiveQuestionUseCase(repo, deterministicGenerator())
        val submitUseCase = SubmitAnswerUseCase(repo)

        val pending = loadUseCase.loadCurrent() as ChallengeSnapshot.Pending
        val expected = repo.storedQuestion(pending.question.id)!!.expectedAnswer

        val results = (1..10).map {
            async {
                submitUseCase(pending.question.id, expected.toString())
            }
        }.awaitAll()

        val submitted = results.filterIsInstance<AnswerSubmissionResult.Submitted>()
        val alreadyAnswered = results.filterIsInstance<AnswerSubmissionResult.AlreadyAnswered>()

        assertEquals(1, submitted.size)
        assertEquals(9, alreadyAnswered.size)
        assertEquals(1, repo.attemptCountFor(pending.question.id))
        assertEquals(1L, repo.getOrCreateProgress().totalAttempts)
    }

    @Test
    fun pendingQuestion_persistsAcrossReload_andContinueCreatesDifferentQuestion() = runTest {
        val repo = InMemoryTransactionalChallengeRepository()
        val loadUseCase = GetOrCreateActiveQuestionUseCase(repo, deterministicGenerator())
        val submitUseCase = SubmitAnswerUseCase(repo)

        val first = loadUseCase.loadCurrent() as ChallengeSnapshot.Pending
        val reloaded = loadUseCase.loadCurrent() as ChallengeSnapshot.Pending
        assertEquals(first.question.id, reloaded.question.id)
        assertEquals(first.question.expression, reloaded.question.expression)

        val expected = repo.storedQuestion(first.question.id)!!.expectedAnswer
        submitUseCase(first.question.id, expected.toString())

        val next = loadUseCase.createNextQuestion()
        assertNotEquals(first.question.id, next.question.id)
        assertNotEquals(
            repo.storedQuestion(first.question.id)!!.fingerprint,
            repo.storedQuestion(next.question.id)!!.fingerprint
        )
    }

    private fun deterministicGenerator(): MathQuestionGenerator {
        var seq = 0
        return MathQuestionGenerator(
            random = Random(99),
            idProvider = { "q-${++seq}" },
            clock = { 1_000L + seq }
        )
    }

    private class InMemoryTransactionalChallengeRepository(
        private val controller: DifficultyController = DifficultyController()
    ) : ChallengeRepository {
        private val mutex = Mutex()
        private var time = 1_000L
        private var attemptSeq = 0
        private val questions = linkedMapOf<String, MathQuestion>()
        private val attemptsByQuestionId = mutableMapOf<String, Boolean>()
        private val progressFlow = MutableStateFlow<UserProgress?>(
            controller.initialProgress("test-profile", time)
        )

        override suspend fun getOrCreateProgress(): UserProgress = mutex.withLock {
            progressFlow.value ?: controller.initialProgress("test-profile", ++time).also {
                progressFlow.value = it
            }
        }

        override fun observeProgress(): Flow<UserProgress?> = progressFlow

        override suspend fun getPendingQuestion(): MathQuestion? = mutex.withLock {
            questions.values.lastOrNull { it.status == QuestionStatus.PENDING }
        }

        override suspend fun getLatestSnapshot(): ChallengeSnapshot? = mutex.withLock {
            val progress = progressFlow.value ?: controller.initialProgress("test-profile", ++time)
            val pending = questions.values.lastOrNull { it.status == QuestionStatus.PENDING }
            if (pending != null) {
                return@withLock ChallengeSnapshot.Pending(
                    question = com.mathlock.app.domain.model.ActiveQuestionPrompt(
                        id = pending.id,
                        expression = pending.expression,
                        difficulty = pending.difficulty,
                        operation = pending.operation,
                        createdAt = pending.createdAt
                    ),
                    progress = progress
                )
            }
            val latest = questions.values.lastOrNull() ?: return@withLock null
            val wasCorrect = attemptsByQuestionId[latest.id] ?: return@withLock null
            ChallengeSnapshot.LastAnswered(
                questionId = latest.id,
                expression = latest.expression,
                questionDifficulty = latest.difficulty,
                wasCorrect = wasCorrect,
                progress = progress,
                answeredAt = latest.answeredAt ?: ++time
            )
        }

        override suspend fun getRecentFingerprints(limit: Int): Set<String> = mutex.withLock {
            questions.values.toList().takeLast(limit).map { it.fingerprint }.toSet()
        }

        override suspend fun savePendingQuestion(question: MathQuestion): MathQuestion =
            mutex.withLock {
                val existing = questions.values.lastOrNull { it.status == QuestionStatus.PENDING }
                if (existing != null) return@withLock existing
                val saved = question.copy(status = QuestionStatus.PENDING, answeredAt = null)
                questions[saved.id] = saved
                saved
            }

        override suspend fun submitAnswer(
            questionId: String,
            submittedAnswer: Long
        ): AnswerSubmissionResult = mutex.withLock {
            val q = questions[questionId]
                ?: return@withLock AnswerSubmissionResult.QuestionNotFound(questionId)
            if (q.status != QuestionStatus.PENDING || attemptsByQuestionId.containsKey(questionId)) {
                return@withLock AnswerSubmissionResult.AlreadyAnswered(questionId)
            }

            val now = ++time
            val wasCorrect = submittedAnswer == q.expectedAnswer
            questions[questionId] = q.copy(status = QuestionStatus.ANSWERED, answeredAt = now)
            attemptsByQuestionId[questionId] = wasCorrect

            val current = progressFlow.value ?: controller.initialProgress("test-profile", now)
            val updated = controller.applyResult(current, wasCorrect, now)
            progressFlow.value = updated

            AnswerSubmissionResult.Submitted(
                questionId = q.id,
                expression = q.expression,
                questionDifficulty = q.difficulty,
                wasCorrect = wasCorrect,
                previousDifficulty = current.currentDifficulty,
                nextDifficulty = updated.currentDifficulty,
                updatedProgress = updated,
                attemptId = "a-${++attemptSeq}",
                answeredAt = now
            )
        }

        fun storedQuestion(id: String): MathQuestion? = questions[id]
        fun attemptCountFor(id: String): Int = if (attemptsByQuestionId.containsKey(id)) 1 else 0
    }
}
