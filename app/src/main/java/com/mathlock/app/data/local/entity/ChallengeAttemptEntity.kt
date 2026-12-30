package com.mathlock.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "challenge_attempts",
    indices = [
        Index(value = ["questionId"], unique = true),
        Index(value = ["profileId", "createdAt"])
    ]
)
data class ChallengeAttemptEntity(
    @PrimaryKey
    val id: String,
    val profileId: String,
    val questionId: String,
    val difficulty: Int,
    val operation: String,
    val wasCorrect: Boolean,
    val timeTakenMs: Long?,
    val createdAt: Long
)
