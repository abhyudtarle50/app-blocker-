package com.mathlock.app.data.remote

import kotlinx.serialization.Serializable

@Serializable
data class UserProgressDto(
    val user_id: String,
    val current_difficulty: Int,
    val unlock_duration_minutes: Int,
    val updated_at: String
)

@Serializable
data class ProtectedAppDto(
    val user_id: String,
    val package_name: String,
    val app_name: String,
    val updated_at: String
)

@Serializable
data class PermanentBlockedAppDto(
    val user_id: String,
    val package_name: String,
    val permanent_blocked_until_epoch_ms: Long,
    val updated_at: String
)
