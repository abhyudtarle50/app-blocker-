package com.mathlock.app.data.local

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mathlock.app.data.local.entity.ChallengeAttemptEntity
import com.mathlock.app.data.repository.ChallengeRepositoryImpl
import com.mathlock.app.domain.math.DifficultyController
import com.mathlock.app.domain.math.MathQuestionGenerator
import com.mathlock.app.domain.model.AnswerSubmissionResult
import com.mathlock.app.domain.model.ChallengeSnapshot
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.random.Random

@RunWith(AndroidJUnit4::class)
class MathLockDatabaseTest {

    private lateinit var database: MathLockDatabase
    private lateinit var repository: ChallengeRepositoryImpl

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, MathLockDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = ChallengeRepositoryImpl(
            database = database,
            profileIdProvider = { "local-test-profile" },
            difficultyController = DifficultyController()
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun uniqueQuestionIdConstraint_blocksDuplicateAttempts() = runBlocking {
        val q = MathQuestionGenerator(Random(1)).generate(difficulty = 1)
        repository.savePendingQuestion(q)

        val attempt1 = ChallengeAttemptEntity(
            id = "attempt-1",
            profileId = "local-test-profile",
            questionId = q.id,
            difficulty = q.difficulty,
            operation = q.operation,
            wasCorrect = true,
            timeTakenMs = 1500L,
            createdAt = 100L
        )
        val attempt2 = attempt1.copy(id = "attempt-2")

        database.attemptDao().insert(attempt1)
        try {
            database.attemptDao().insert(attempt2)
            fail("Expected SQLiteConstraintException for duplicate questionId")
        } catch (_: SQLiteConstraintException) {
            // Expected
        }
        assertEquals(1, database.attemptDao().countForQuestion(q.id))
    }

    @Test
    fun submitAnswer_updatesQuestionAttemptAndProgressAtomically() = runBlocking {
        val q = MathQuestionGenerator(Random(7)).generate(difficulty = 1)
        repository.savePendingQuestion(q)

        val wrongResult = repository.submitAnswer(q.id, q.expectedAnswer + 99L)
        assertTrue(wrongResult is AnswerSubmissionResult.Submitted)
        wrongResult as AnswerSubmissionResult.Submitted
        assertFalse(wrongResult.wasCorrect)
        assertFalse(wrongResult.unlockAllowed)
        assertEquals(2, wrongResult.nextDifficulty)

        val second = repository.submitAnswer(q.id, q.expectedAnswer)
        assertTrue(second is AnswerSubmissionResult.AlreadyAnswered)
        assertEquals(1, database.attemptDao().countForQuestion(q.id))

        val snapshot = repository.getLatestSnapshot()
        assertTrue(snapshot is ChallengeSnapshot.LastAnswered)
    }
}
