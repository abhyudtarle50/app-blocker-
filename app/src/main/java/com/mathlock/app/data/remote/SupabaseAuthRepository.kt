package com.mathlock.app.data.remote

import com.mathlock.app.domain.repository.AuthActionResult
import com.mathlock.app.domain.repository.AuthRepository
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.io.IOException
import java.net.UnknownHostException

object AuthErrorMapper {
    fun map(error: Throwable): String {
        val raw = error.message.orEmpty()
        val lower = raw.lowercase()
        return when {
            error is UnknownHostException ||
                error is IOException ||
                lower.contains("unable to resolve host") ||
                lower.contains("failed to connect") ||
                lower.contains("timeout") ->
                "No internet connection. Please check your network and try again."

            lower.contains("invalid login credentials") ||
                lower.contains("invalid_credentials") ->
                "Invalid email or password."

            lower.contains("email not confirmed") ||
                lower.contains("confirm your email") ->
                "Email confirmation required. Please check your inbox before signing in."

            lower.contains("weak_password") ||
                lower.contains("password should be at least") ||
                lower.contains("password is too short") ->
                "Password is too weak. Use at least 6 characters."

            lower.contains("user already registered") ||
                lower.contains("already been registered") ->
                "An account with this email already exists. Try signing in."

            lower.contains("invalid email") ||
                lower.contains("unable to validate email") ->
                "Please enter a valid email address."

            raw.isNotBlank() -> raw.lineSequence().first().take(160)
            else -> "Authentication failed. Please try again."
        }
    }
}

class SupabaseAuthRepository(
    private val clientProvider: () -> SupabaseClient? = { SupabaseProvider.clientOrNull }
) : AuthRepository {

    override val isAuthenticated: Flow<Boolean> =
        clientProvider()?.auth?.sessionStatus?.map { status ->
            status is SessionStatus.Authenticated
        } ?: flowOf(false)

    override val currentUserEmail: Flow<String?> =
        clientProvider()?.auth?.sessionStatus?.map { status ->
            if (status is SessionStatus.Authenticated) {
                status.session.user?.email
            } else {
                null
            }
        } ?: flowOf(null)

    override fun currentUserId(): String? =
        clientProvider()?.auth?.currentUserOrNull()?.id

    override suspend fun signUpWithEmail(email: String, password: String): AuthActionResult {
        val client = clientProvider()
            ?: return AuthActionResult.Error("Supabase is not configured in local.properties.")
        val trimmedEmail = email.trim()
        if (trimmedEmail.isBlank() || password.length < 6) {
            return AuthActionResult.Error("Enter a valid email and a password of at least 6 characters.")
        }
        return runCatching {
            client.auth.signUpWith(Email, redirectUrl = AUTH_REDIRECT_URL) {
                this.email = trimmedEmail
                this.password = password
            }
        }.fold(
            onSuccess = {
                if (client.auth.currentSessionOrNull() != null) {
                    AuthActionResult.Success("Account created and signed in.")
                } else {
                    AuthActionResult.Success(
                        "Account created. Check your email to confirm before signing in."
                    )
                }
            },
            onFailure = { AuthActionResult.Error(AuthErrorMapper.map(it)) }
        )
    }

    override suspend fun signInWithEmail(email: String, password: String): AuthActionResult {
        val client = clientProvider()
            ?: return AuthActionResult.Error("Supabase is not configured in local.properties.")
        val trimmedEmail = email.trim()
        if (trimmedEmail.isBlank() || password.isBlank()) {
            return AuthActionResult.Error("Please enter both email and password.")
        }
        return runCatching {
            client.auth.signInWith(Email) {
                this.email = trimmedEmail
                this.password = password
            }
        }.fold(
            onSuccess = { AuthActionResult.Success("Signed in.") },
            onFailure = { AuthActionResult.Error(AuthErrorMapper.map(it)) }
        )
    }

    override suspend fun signOut(): AuthActionResult {
        val client = clientProvider()
            ?: return AuthActionResult.Success()
        return runCatching {
            client.auth.signOut()
        }.fold(
            onSuccess = { AuthActionResult.Success("Signed out.") },
            onFailure = { AuthActionResult.Error(AuthErrorMapper.map(it)) }
        )
    }

    companion object {
        const val AUTH_REDIRECT_URL = "mathlock://auth/callback"
    }
}
