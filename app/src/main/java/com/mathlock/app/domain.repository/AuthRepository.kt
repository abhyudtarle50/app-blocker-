package com.mathlock.app.domain.repository

import kotlinx.coroutines.flow.Flow

sealed interface AuthActionResult {
    data class Success(val message: String? = null) : AuthActionResult
    data class Error(val message: String) : AuthActionResult
}

interface AuthRepository {
    val isAuthenticated: Flow<Boolean>
    val currentUserEmail: Flow<String?>

    fun currentUserId(): String?

    suspend fun signUpWithEmail(email: String, password: String): AuthActionResult

    suspend fun signInWithEmail(email: String, password: String): AuthActionResult

    suspend fun signOut(): AuthActionResult
}
