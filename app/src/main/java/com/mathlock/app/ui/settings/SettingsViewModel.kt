package com.mathlock.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.mathlock.app.domain.model.NoNutNeverPolicy
import com.mathlock.app.domain.model.PermissionHealthState
import com.mathlock.app.domain.model.UserSettings
import com.mathlock.app.domain.repository.AuthActionResult
import com.mathlock.app.domain.repository.AuthRepository
import com.mathlock.app.domain.repository.CloudSyncRepository
import com.mathlock.app.domain.repository.PreferencesRepository
import com.mathlock.app.domain.security.PermissionHealthChecker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AuthMode {
    SIGN_IN,
    CREATE_ACCOUNT
}

data class AccountUiState(
    val authMode: AuthMode = AuthMode.SIGN_IN,
    val emailInput: String = "",
    val passwordInput: String = "",
    val passwordVisible: Boolean = false,
    val emailError: String? = null,
    val passwordError: String? = null,
    val currentUserEmail: String? = null,
    val isSubmitting: Boolean = false,
    val statusMessage: String? = null,
    val isError: Boolean = false
)

data class SettingsUiState(
    val userSettings: UserSettings = UserSettings(),
    val permissionHealth: PermissionHealthState = PermissionHealthState(),
    val isAuthenticated: Boolean = false,
    val account: AccountUiState = AccountUiState()
)

class SettingsViewModel(
    private val preferencesRepository: PreferencesRepository,
    private val permissionHealthChecker: PermissionHealthChecker,
    private val authRepository: AuthRepository? = null,
    private val cloudSyncRepository: CloudSyncRepository? = null
) : ViewModel() {

    private val localAccountForm = MutableStateFlow(AccountUiState())

    val uiState: StateFlow<SettingsUiState> = combine(
        preferencesRepository.settings,
        permissionHealthChecker.state,
        authRepository?.isAuthenticated ?: MutableStateFlow(false),
        authRepository?.currentUserEmail ?: MutableStateFlow(null),
        localAccountForm
    ) { settings, permissionHealth, isAuthenticated, userEmail, form ->
        val scopedSettings = if (isAuthenticated) {
            settings
        } else {
            settings.copy(unlockDurationMinutes = UserSettings.DEFAULT_UNLOCK_DURATION_MINUTES)
        }
        SettingsUiState(
            userSettings = scopedSettings,
            permissionHealth = permissionHealth,
            isAuthenticated = isAuthenticated,
            account = form.copy(
                currentUserEmail = userEmail
            )
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = SettingsUiState(
            permissionHealth = permissionHealthChecker.state.value
        )
    )

    fun onAuthModeChanged(mode: AuthMode) {
        localAccountForm.update {
            it.copy(
                authMode = mode,
                emailError = null,
                passwordError = null,
                statusMessage = null,
                isError = false
            )
        }
    }

    fun onTogglePasswordVisibility() {
        localAccountForm.update { it.copy(passwordVisible = !it.passwordVisible) }
    }

    fun onDismissStatusMessage() {
        localAccountForm.update { it.copy(statusMessage = null, isError = false) }
    }

    fun onEmailChanged(value: String) {
        localAccountForm.update {
            it.copy(emailInput = value, emailError = null, statusMessage = null, isError = false)
        }
    }

    fun onPasswordChanged(value: String) {
        localAccountForm.update {
            it.copy(passwordInput = value, passwordError = null, statusMessage = null, isError = false)
        }
    }

    fun onSubmitAuth() {
        val current = localAccountForm.value
        if (current.isSubmitting) return

        val trimmedEmail = current.emailInput.trim()
        val emailErr = when {
            trimmedEmail.isEmpty() -> "Email is required."
            !trimmedEmail.contains("@") || !trimmedEmail.contains(".") ->
                "Enter a valid email address."
            else -> null
        }
        val passwordErr = if (current.passwordInput.length < 6) {
            "Password must be at least 6 characters."
        } else {
            null
        }

        if (emailErr != null || passwordErr != null) {
            localAccountForm.update {
                it.copy(emailError = emailErr, passwordError = passwordErr)
            }
            return
        }

        when (current.authMode) {
            AuthMode.SIGN_IN -> onSignIn()
            AuthMode.CREATE_ACCOUNT -> onSignUp()
        }
    }

    fun onSignIn() {
        val repo = authRepository ?: return
        val current = localAccountForm.value
        if (current.isSubmitting) return

        localAccountForm.update {
            it.copy(isSubmitting = true, statusMessage = null, isError = false)
        }
        viewModelScope.launch {
            when (val result = repo.signInWithEmail(current.emailInput, current.passwordInput)) {
                is AuthActionResult.Success -> {
                    localAccountForm.update {
                        it.copy(
                            isSubmitting = false,
                            passwordInput = "",
                            statusMessage = result.message,
                            isError = false
                        )
                    }
                    cloudSyncRepository?.restoreFromCloud()
                }
                is AuthActionResult.Error -> {
                    localAccountForm.update {
                        it.copy(
                            isSubmitting = false,
                            statusMessage = result.message,
                            isError = true
                        )
                    }
                }
            }
        }
    }

    fun onSignUp() {
        val repo = authRepository ?: return
        val current = localAccountForm.value
        if (current.isSubmitting) return

        localAccountForm.update {
            it.copy(isSubmitting = true, statusMessage = null, isError = false)
        }
        viewModelScope.launch {
            when (val result = repo.signUpWithEmail(current.emailInput, current.passwordInput)) {
                is AuthActionResult.Success -> {
                    localAccountForm.update {
                        it.copy(
                            isSubmitting = false,
                            passwordInput = "",
                            statusMessage = result.message,
                            isError = false
                        )
                    }
                    if (repo.currentUserId() != null) {
                        cloudSyncRepository?.pushProgressToCloud()
                        cloudSyncRepository?.pushProtectedAppsToCloud()
                    }
                }
                is AuthActionResult.Error -> {
                    localAccountForm.update {
                        it.copy(
                            isSubmitting = false,
                            statusMessage = result.message,
                            isError = true
                        )
                    }
                }
            }
        }
    }

    fun onSignOut() {
        val repo = authRepository ?: return
        cloudSyncRepository?.cancelPendingSync()
        localAccountForm.update {
            it.copy(isSubmitting = true, statusMessage = null, isError = false)
        }
        viewModelScope.launch {
            when (val result = repo.signOut()) {
                is AuthActionResult.Success -> {
                    localAccountForm.update {
                        it.copy(
                            isSubmitting = false,
                            statusMessage = result.message,
                            isError = false
                        )
                    }
                }
                is AuthActionResult.Error -> {
                    localAccountForm.update {
                        it.copy(
                            isSubmitting = false,
                            statusMessage = result.message,
                            isError = true
                        )
                    }
                }
            }
        }
    }

    fun onAudioMutedChanged(muted: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setAudioMuted(muted)
        }
    }

    fun onUnlockDurationChanged(minutes: Int) {
        if (!uiState.value.isAuthenticated) return
        val clamped = UserSettings.clampUnlockDuration(minutes)
        viewModelScope.launch {
            preferencesRepository.setUnlockDurationMinutes(clamped)
            cloudSyncRepository?.scheduleProgressPush()
        }
    }

    fun onEnableNoNutNeverLock(durationMs: Long) {
        val now = System.currentTimeMillis()
        val currentUntil = uiState.value.userSettings.noNutNeverLockedUntilEpochMs
        if (NoNutNeverPolicy.isActivelyLocked(currentUntil, now)) {
            return
        }
        val clampedDuration = NoNutNeverPolicy.clampNewLockDurationMs(durationMs)
        viewModelScope.launch {
            preferencesRepository.setNoNutNeverLockedUntilEpochMs(now + clampedDuration)
        }
    }

    fun refreshPermissions() {
        permissionHealthChecker.refresh()
    }

    class Factory(
        private val preferencesRepository: PreferencesRepository,
        private val permissionHealthChecker: PermissionHealthChecker,
        private val authRepository: AuthRepository? = null,
        private val cloudSyncRepository: CloudSyncRepository? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(SettingsViewModel::class.java)) {
                return SettingsViewModel(
                    preferencesRepository = preferencesRepository,
                    permissionHealthChecker = permissionHealthChecker,
                    authRepository = authRepository,
                    cloudSyncRepository = cloudSyncRepository
                ) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
