package com.mathlock.app.ui.appselection

import com.mathlock.app.domain.model.InstalledApp
import com.mathlock.app.domain.model.PermanentBlockPolicy
import com.mathlock.app.domain.model.UserSettings
import com.mathlock.app.domain.repository.PreferencesRepository
import com.mathlock.app.domain.repository.ProtectedAppsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ProtectedAppsStateTest {

    @Test
    fun searchFiltersByDisplayNameAndPackageName_caseInsensitive() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val repo = FakeProtectedAppsRepository(
                initialApps = listOf(
                    InstalledApp("com.example.social", "Social Feed", isProtected = true),
                    InstalledApp("com.dts.freefireth", "Free Fire", isProtected = false),
                    InstalledApp("org.example.notes", "Notes", isProtected = false)
                )
            )
            val vm = ProtectedAppsViewModel(repo)
            advanceUntilIdle()

            assertEquals(1, vm.uiState.value.protectedCount)
            assertEquals(3, vm.uiState.value.filteredApps.size)

            vm.onSearchQueryChanged("social")
            assertEquals(listOf("com.example.social"), vm.uiState.value.filteredApps.map { it.packageName })

            vm.onSearchQueryChanged("freefireth")
            assertEquals(listOf("com.dts.freefireth"), vm.uiState.value.filteredApps.map { it.packageName })

            vm.onSearchQueryChanged("")
            assertEquals(3, vm.uiState.value.filteredApps.size)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun toggleProtected_persistsSelection_andUpdatesProtectedCount() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val repo = FakeProtectedAppsRepository(
                initialApps = listOf(
                    InstalledApp("com.example.game", "Example Game", isProtected = false)
                )
            )
            val vm = ProtectedAppsViewModel(repo)
            advanceUntilIdle()

            assertEquals(0, vm.uiState.value.protectedCount)

            val target = vm.uiState.value.apps.first()
            vm.onToggleProtected(target, true)
            advanceUntilIdle()

            assertTrue(repo.isPackageProtected("com.example.game"))
            assertEquals(1, vm.uiState.value.protectedCount)

            vm.onToggleProtected(target.copy(isProtected = true), false)
            advanceUntilIdle()

            assertFalse(repo.isPackageProtected("com.example.game"))
            assertEquals(0, vm.uiState.value.protectedCount)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun toggleProtected_rollsBackOnPersistenceFailure() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val repo = FakeProtectedAppsRepository(
                initialApps = listOf(
                    InstalledApp("com.example.game", "Example Game", isProtected = false)
                ),
                failOnSave = true
            )
            val vm = ProtectedAppsViewModel(repo)
            advanceUntilIdle()

            vm.onToggleProtected(vm.uiState.value.apps.first(), true)
            advanceUntilIdle()

            assertFalse(vm.uiState.value.apps.first().isProtected)
            assertNotNull(vm.uiState.value.errorMessage)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun permanentBlock_clearsMathProtected_andRefusesReEnablingMathUntilExpired() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val repo = FakeProtectedAppsRepository(
                initialApps = listOf(
                    InstalledApp("com.instagram.android", "Instagram", isProtected = true)
                )
            )
            val prefs = FakePreferencesRepository()
            val vm = ProtectedAppsViewModel(repo, preferencesRepository = prefs)
            advanceUntilIdle()

            assertEquals(1, vm.uiState.value.protectedCount)
            assertEquals(0, vm.uiState.value.permanentBlockedCount)

            val app = vm.uiState.value.apps.first()
            vm.onSetPermanentBlock(app, 15L * PermanentBlockPolicy.ONE_DAY_MS)
            advanceUntilIdle()

            val updated = vm.uiState.value.apps.first()
            assertFalse(updated.isProtected)
            assertTrue(updated.isPermanentlyBlocked())
            assertEquals(0, vm.uiState.value.protectedCount)
            assertEquals(1, vm.uiState.value.permanentBlockedCount)

            // Attempting to turn Math Protected ON while permanently blocked is ignored.
            vm.onToggleProtected(updated, true)
            advanceUntilIdle()
            assertFalse(vm.uiState.value.apps.first().isProtected)
        } finally {
            Dispatchers.resetMain()
        }
    }

    private class FakePreferencesRepository : PreferencesRepository {
        private val settingsFlow = MutableStateFlow(UserSettings())
        private val permanentBlocks = MutableStateFlow<Map<String, Long>>(emptyMap())

        override val settings: Flow<UserSettings> = settingsFlow
        override suspend fun getSettings(): UserSettings = settingsFlow.value
        override suspend fun setAudioMuted(muted: Boolean) {}
        override suspend fun setUnlockDurationMinutes(minutes: Int) {}
        override suspend fun setHyperOsTipAcknowledged(acknowledged: Boolean) {}
        override suspend fun setOnboardingCompleted(completed: Boolean) {}
        override suspend fun setHasDismissedWelcome(dismissed: Boolean) {}

        override fun observePermanentBlockedApps(): Flow<Map<String, Long>> = permanentBlocks
        override suspend fun getPermanentBlockedUntilEpochMs(packageName: String): Long =
            permanentBlocks.value[packageName] ?: 0L
        override suspend fun setPermanentBlockedUntilEpochMs(packageName: String, untilEpochMs: Long) {
            permanentBlocks.value = permanentBlocks.value + (packageName to untilEpochMs)
        }
        override suspend fun clearPermanentBlock(packageName: String) {
            permanentBlocks.value = permanentBlocks.value - packageName
        }
    }

    private class FakeProtectedAppsRepository(
        initialApps: List<InstalledApp>,
        private val failOnSave: Boolean = false
    ) : ProtectedAppsRepository {
        private val appsByPkg = linkedMapOf<String, InstalledApp>().apply {
            initialApps.forEach { put(it.packageName, it) }
        }
        private val protectedFlow = MutableStateFlow(
            initialApps.filter { it.isProtected }.map { it.packageName }.toSet()
        )

        override fun observeProtectedPackages(): Flow<Set<String>> = protectedFlow
        override fun observeProtectedAppCount(): Flow<Int> = protectedFlow.map { it.size }
        override suspend fun getProtectedPackages(): Set<String> = protectedFlow.value
        override suspend fun isPackageProtected(packageName: String): Boolean =
            packageName in protectedFlow.value

        override suspend fun setAppProtected(
            packageName: String,
            displayName: String,
            isProtected: Boolean
        ) {
            if (failOnSave) {
                throw IllegalStateException("Simulated DB write failure")
            }
            appsByPkg[packageName] = InstalledApp(packageName, displayName, isProtected)
            protectedFlow.value = appsByPkg.values
                .filter { it.isProtected }
                .map { it.packageName }
                .toSet()
        }

        override suspend fun getInstalledAppsWithProtectionState(): List<InstalledApp> {
            return appsByPkg.values.toList()
        }
    }
}
