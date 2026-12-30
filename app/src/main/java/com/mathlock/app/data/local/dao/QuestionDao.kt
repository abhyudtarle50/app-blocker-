package com.mathlock.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.mathlock.app.data.local.entity.MathQuestionEntity

@Dao
interface QuestionDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(question: MathQuestionEntity)

    @Query("SELECT * FROM math_questions WHERE id = :questionId LIMIT 1")
    suspend fun getById(questionId: String): MathQuestionEntity?

    @Query(
        """
        SELECT * FROM math_questions
        WHERE profileId = :profileId
          AND status = 'PENDING'
          AND ((:targetPackageName IS NULL AND targetPackageName IS NULL) OR targetPackageName = :targetPackageName)
        ORDER BY createdAt DESC
        LIMIT 1
        """
    )
    suspend fun getLatestPendingForPackage(
        profileId: String,
        targetPackageName: String?
    ): MathQuestionEntity?

    @Query(
        """
        SELECT * FROM math_questions
        WHERE profileId = :profileId AND status = 'PENDING'
        ORDER BY createdAt DESC
        LIMIT 1
        """
    )
    suspend fun getLatestPending(profileId: String): MathQuestionEntity?

    @Query(
        """
        SELECT * FROM math_questions
        WHERE profileId = :profileId
        ORDER BY createdAt DESC
        LIMIT 1
        """
    )
    suspend fun getLatest(profileId: String): MathQuestionEntity?

    @Query(
        """
        SELECT fingerprint FROM math_questions
        WHERE profileId = :profileId
        ORDER BY createdAt DESC
        LIMIT :limit
        """
    )
    suspend fun getRecentFingerprints(profileId: String, limit: Int): List<String>

    @Query(
        """
        SELECT fingerprint FROM math_questions
        WHERE profileId = :profileId
          AND ((:targetPackageName IS NULL AND targetPackageName IS NULL) OR targetPackageName = :targetPackageName)
        ORDER BY createdAt DESC
        LIMIT :limit
        """
    )
    suspend fun getRecentFingerprintsForPackage(
        profileId: String,
        targetPackageName: String?,
        limit: Int
    ): List<String>

    /**
     * One-way transition from PENDING to ANSWERED.
     * Returns 1 when this call consumed the question, 0 if it was already ANSWERED or missing.
     */
    @Query(
        """
        UPDATE math_questions
        SET status = 'ANSWERED', answeredAt = :answeredAt
        WHERE id = :questionId AND status = 'PENDING'
        """
    )
    suspend fun markAnsweredIfPending(questionId: String, answeredAt: Long): Int
}
