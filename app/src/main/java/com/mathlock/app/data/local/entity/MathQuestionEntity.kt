package com.mathlock.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.mathlock.app.domain.model.MathQuestion
import com.mathlock.app.domain.model.QuestionStatus

@Entity(
    tableName = "math_questions",
    indices = [
        Index(value = ["profileId", "status", "createdAt"]),
        Index(value = ["profileId", "createdAt"])
    ]
)
data class MathQuestionEntity(
    @PrimaryKey
    val id: String,
    val profileId: String,
    val expression: String,
    val expectedAnswer: Long,
    val difficulty: Int,
    val operation: String,
    val fingerprint: String,
    val status: String,
    val createdAt: Long,
    val answeredAt: Long?,
    val targetPackageName: String? = null
)

fun MathQuestionEntity.toDomain(): MathQuestion = MathQuestion(
    id = id,
    expression = expression,
    expectedAnswer = expectedAnswer,
    difficulty = difficulty,
    operation = operation,
    createdAt = createdAt,
    fingerprint = fingerprint,
    status = QuestionStatus.fromStorage(status),
    answeredAt = answeredAt
)

fun MathQuestion.toEntity(profileId: String): MathQuestionEntity = MathQuestionEntity(
    id = id,
    profileId = profileId,
    expression = expression,
    expectedAnswer = expectedAnswer,
    difficulty = difficulty,
    operation = operation,
    fingerprint = fingerprint,
    status = status.storageValue,
    createdAt = createdAt,
    answeredAt = answeredAt
)
