package com.mathlock.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.mathlock.app.data.local.entity.ChallengeAttemptEntity

@Dao
interface AttemptDao {
    /**
     * Unique index on questionId guarantees at most one attempt per question.
     * ABORT ensures any duplicate attempt throws SQLiteConstraintException and rolls back.
     */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(attempt: ChallengeAttemptEntity)

    @Query("SELECT * FROM challenge_attempts WHERE questionId = :questionId LIMIT 1")
    suspend fun getByQuestionId(questionId: String): ChallengeAttemptEntity?

    @Query("SELECT COUNT(*) FROM challenge_attempts WHERE questionId = :questionId")
    suspend fun countForQuestion(questionId: String): Int
}
