package com.mathlock.app.ui.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.mathlock.app.domain.math.DifficultyController
import com.mathlock.app.domain.model.PermissionHealthState
import com.mathlock.app.domain.model.PermanentBlockPolicy
import com.mathlock.app.domain.repository.AuthRepository
import com.mathlock.app.domain.repository.ChallengeRepository
import com.mathlock.app.domain.repository.PreferencesRepository
import com.mathlock.app.domain.repository.ProtectedAppsRepository
import com.mathlock.app.domain.security.PermissionHealthChecker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class DashboardUiState(
    val isAuthenticated: Boolean = false,
    val protectedAppCount: Int = 0,
    val permanentBlockedAppCount: Int = 0,
    val currentLevel: Int = DifficultyController.MIN_LEVEL,
    val levelSolvedCount: Int = 0,
    val totalSolvedCount: Long = 0L,
    val permissionHealth: PermissionHealthState = PermissionHealthState()
)

class DashboardViewModel(
    challengeRepository: ChallengeRepository,
    protectedAppsRepository: ProtectedAppsRepository,
    authRepository: AuthRepository,
    permissionHealthChecker: PermissionHealthChecker,
    preferencesRepository: PreferencesRepository? = null
) : ViewModel() {

    val uiState: StateFlow<DashboardUiState> = combine(
        authRepository.isAuthenticated,
        challengeRepository.observeProgress(),
        protectedAppsRepository.observeProtectedAppCount(),
        permissionHealthChecker.state,
        preferencesRepository?.observePermanentBlockedApps() ?: MutableStateFlow(emptyMap())
    ) { isAuthenticated, progress, protectedCount, health, permanentBlocks ->
        if (!isAuthenticated) {
            DashboardUiState(
                isAuthenticated = false,
                protectedAppCount = 0,
                permanentBlockedAppCount = 0,
                currentLevel = DifficultyController.MIN_LEVEL,
                levelSolvedCount = 0,
                totalSolvedCount = 0L,
                permissionHealth = health
            )
        } else {
            val now = System.currentTimeMillis()
            val activePermanentCount = permanentBlocks.values.count {
                PermanentBlockPolicy.isActivelyBlocked(it, now)
            }
            val level = (progress?.currentDifficulty ?: DifficultyController.MIN_LEVEL)
                .coerceIn(DifficultyController.MIN_LEVEL, DifficultyController.MAX_LEVEL)
            DashboardUiState(
                isAuthenticated = true,
                protectedAppCount = protectedCount,
                permanentBlockedAppCount = activePermanentCount,
                currentLevel = level,
                levelSolvedCount = progress?.correctStreak ?: 0,
                totalSolvedCount = progress?.totalCorrect ?: 0L,
                permissionHealth = health
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = DashboardUiState(
            permissionHealth = permissionHealthChecker.state.value
        )
    )

    class Factory(
        private val challengeRepository: ChallengeRepository,
        private val protectedAppsRepository: ProtectedAppsRepository,
        private val authRepository: AuthRepository,
        private val permissionHealthChecker: PermissionHealthChecker,
        private val preferencesRepository: PreferencesRepository? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(DashboardViewModel::class.java)) {
                return DashboardViewModel(
                    challengeRepository = challengeRepository,
                    protectedAppsRepository = protectedAppsRepository,
                    authRepository = authRepository,
                    permissionHealthChecker = permissionHealthChecker,
                    preferencesRepository = preferencesRepository
                ) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
