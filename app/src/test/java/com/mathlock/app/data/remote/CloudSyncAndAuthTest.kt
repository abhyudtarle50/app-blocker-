package com.mathlock.app.data.remote

import com.mathlock.app.domain.model.PermissionHealthState
import com.mathlock.app.domain.model.UserSettings
import com.mathlock.app.domain.repository.AuthActionResult
import com.mathlock.app.domain.repository.AuthRepository
import com.mathlock.app.domain.repository.CloudSyncRepository
import com.mathlock.app.domain.repository.CloudSyncResult
import com.mathlock.app.domain.repository.PreferencesRepository
import com.mathlock.app.domain.security.PermissionHealthChecker
import com.mathlock.app.ui.settings.SettingsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.UnknownHostException

@OptIn(ExperimentalCoroutinesApi::class)
class CloudSyncAndAuthTest {

    @Test
    fun authErrorMapper_mapsCommonErrorsCleanly() {
        assertTrue(
            AuthErrorMapper.map(UnknownHostException("supabase.co"))
                .contains("No internet", ignoreCase = true)
        )
        assertEquals(
            "Invalid email or password.",
            AuthErrorMapper.map(IllegalStateException("Invalid login credentials"))
        )
        assertTrue(
            AuthErrorMapper.map(IllegalStateException("Email not confirmed"))
                .contains("Email confirmation required", ignoreCase = true)
        )
        assertTrue(
            AuthErrorMapper.map(IllegalStateException("Password should be at least 6 characters"))
                .contains("too weak", ignoreCase = true)
        )
    }

    @Test
    fun dtos_serializeExpectedPostgresColumnNames() {
        val progressJson = Json.encodeToString(
            UserProgressDto(
                user_id = "u-1",
                current_difficulty = 4,
                unlock_duration_minutes = 15,
                updated_at = "2026-12-27T12:00:00Z"
            )
        )
        assertTrue(progressJson.contains("\"user_id\":\"u-1\""))
        assertTrue(progressJson.contains("\"current_difficulty\":4"))
        assertTrue(progressJson.contains("\"unlock_duration_minutes\":15"))

        val appJson = Json.encodeToString(
            ProtectedAppDto(
                user_id = "u-1",
                package_name = "com.instagram.android",
                app_name = "Instagram",
                updated_at = "2026-12-27T12:00:00Z"
            )
        )
        assertTrue(appJson.contains("\"package_name\":\"com.instagram.android\""))
        assertTrue(appJson.contains("\"app_name\":\"Instagram\""))
    }

    @Test
    fun clampDifficulty_boundsToLevel1Through6() {
        assertEquals(1, SupabaseCloudSyncRepository.clampDifficulty(0))
        assertEquals(3, SupabaseCloudSyncRepository.clampDifficulty(3))
        assertEquals(6, SupabaseCloudSyncRepository.clampDifficulty(99))
    }

    @Test
    fun settingsViewModel_gatesUnlockDurationBehindAuth_andRestoresOnSignIn() {
        val testDispatcher = UnconfinedTestDispatcher()
        Dispatchers.setMain(testDispatcher)
        try {
            runTest(testDispatcher) {
                val prefs = FakePreferencesRepository()
                val health = FakePermissionHealthChecker()
                val auth = FakeAuthRepository()
                val sync = FakeCloudSyncRepository()

                val vm = SettingsViewModel(
                    preferencesRepository = prefs,
                    permissionHealthChecker = health,
                    authRepository = auth,
                    cloudSyncRepository = sync
                )
                val collectJob = backgroundScope.launch(testDispatcher) {
                    vm.uiState.collect()
                }

                // Signed out: duration edits are ignored, keeping the 15-minute default.
                assertFalse(vm.uiState.value.isAuthenticated)
                vm.onUnlockDurationChanged(20)
                assertEquals(15, prefs.getSettings().unlockDurationMinutes)

                // Inline validation blocks invalid email / short password before hitting network.
                vm.onEmailChanged("bad-email")
                vm.onPasswordChanged("123")
                vm.onSubmitAuth()
                assertTrue(vm.uiState.value.account.emailError != null)
                assertTrue(vm.uiState.value.account.passwordError != null)
                assertFalse(vm.uiState.value.isAuthenticated)

                // Sign in triggers restoreFromCloud() and enables duration customization.
                vm.onEmailChanged("student@gate.in")
                vm.onPasswordChanged("secret123")
                vm.onSubmitAuth()

                assertTrue(vm.uiState.value.isAuthenticated)
                assertEquals(1, sync.restoreCalls)

                vm.onUnlockDurationChanged(90)
                assertEquals(60, prefs.getSettings().unlockDurationMinutes)
                assertEquals(1, sync.pushProgressCalls)

                // Signing out cancels pending background sync jobs cleanly.
                vm.onSignOut()
                assertFalse(vm.uiState.value.isAuthenticated)
                assertEquals(1, sync.cancelCalls)

                collectJob.cancel()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    private class FakePreferencesRepository : PreferencesRepository {
        private val flow = MutableStateFlow(UserSettings())
        override val settings: Flow<UserSettings> = flow
        override suspend fun getSettings(): UserSettings = flow.value
        override suspend fun setAudioMuted(muted: Boolean) {
            flow.value = flow.value.copy(audioMuted = muted)
        }
        override suspend fun setUnlockDurationMinutes(minutes: Int) {
            flow.value = flow.value.copy(unlockDurationMinutes = UserSettings.clampUnlockDuration(minutes))
        }
        override suspend fun setHyperOsTipAcknowledged(acknowledged: Boolean) {
            flow.value = flow.value.copy(hyperOsTipAcknowledged = acknowledged)
        }
        override suspend fun setOnboardingCompleted(completed: Boolean) {
            flow.value = flow.value.copy(onboardingCompleted = completed)
        }
        override suspend fun setHasDismissedWelcome(dismissed: Boolean) {
            flow.value = flow.value.copy(hasDismissedWelcome = dismissed)
        }
    }

    private class FakePermissionHealthChecker : PermissionHealthChecker {
        override val state: StateFlow<PermissionHealthState> = MutableStateFlow(PermissionHealthState())
        override fun refresh(): PermissionHealthState = state.value
    }

    private class FakeAuthRepository : AuthRepository {
        private val authFlow = MutableStateFlow(false)
        private val emailFlow = MutableStateFlow<String?>(null)
        override val isAuthenticated: Flow<Boolean> = authFlow
        override val currentUserEmail: Flow<String?> = emailFlow
        override fun currentUserId(): String? = if (authFlow.value) "user-123" else null
        override suspend fun signUpWithEmail(email: String, password: String): AuthActionResult {
            authFlow.value = true
            emailFlow.value = email
            return AuthActionResult.Success("Signed up")
        }
        override suspend fun signInWithEmail(email: String, password: String): AuthActionResult {
            authFlow.value = true
            emailFlow.value = email
            return AuthActionResult.Success("Signed in")
        }
        override suspend fun signOut(): AuthActionResult {
            authFlow.value = false
            emailFlow.value = null
            return AuthActionResult.Success("Signed out")
        }
    }

    private class FakeCloudSyncRepository : CloudSyncRepository {
        var restoreCalls = 0
        var pushProgressCalls = 0
        var pushAppsCalls = 0
        var cancelCalls = 0
        override val lastSyncStatus: StateFlow<String?> = MutableStateFlow(null)
        override suspend fun restoreFromCloud(): CloudSyncResult {
            restoreCalls++
            return CloudSyncResult.Success("Restored")
        }
        override suspend fun pushProgressToCloud(): CloudSyncResult {
            pushProgressCalls++
            return CloudSyncResult.Success("Pushed progress")
        }
        override suspend fun pushProtectedAppsToCloud(): CloudSyncResult {
            pushAppsCalls++
            return CloudSyncResult.Success("Pushed apps")
        }
        override suspend fun syncAll(): CloudSyncResult = CloudSyncResult.Success("Synced")
        override fun scheduleProgressPush() {
            pushProgressCalls++
        }
        override fun scheduleProtectedAppsPush() {
            pushAppsCalls++
        }
        override fun cancelPendingSync() {
            cancelCalls++
        }
    }
}
