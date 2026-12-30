package com.mathlock.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.mathlock.app.domain.model.UserProgress

@Entity(tableName = "user_progress")
data class UserProgressEntity(
    @PrimaryKey
    val profileId: String,
    val currentDifficulty: Int,
    val correctStreak: Int,
    val incorrectStreak: Int,
    val totalAttempts: Long,
    val totalCorrect: Long,
    val updatedAt: Long
)

fun UserProgressEntity.toDomain(): UserProgress = UserProgress(
    profileId = profileId,
    currentDifficulty = currentDifficulty,
    correctStreak = correctStreak,
    incorrectStreak = incorrectStreak,
    totalAttempts = totalAttempts,
    totalCorrect = totalCorrect,
    updatedAt = updatedAt
)

fun UserProgress.toEntity(): UserProgressEntity = UserProgressEntity(
    profileId = profileId,
    currentDifficulty = currentDifficulty,
    correctStreak = correctStreak,
    incorrectStreak = incorrectStreak,
    totalAttempts = totalAttempts,
    totalCorrect = totalCorrect,
    updatedAt = updatedAt
)
