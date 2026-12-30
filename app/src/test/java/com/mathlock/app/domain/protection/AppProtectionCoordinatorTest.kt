package com.mathlock.app.domain.protection

import com.mathlock.app.domain.model.AppLockStatus
import com.mathlock.app.domain.model.InstalledApp
import com.mathlock.app.domain.model.PermanentBlockPolicy
import com.mathlock.app.domain.model.UserSettings
import com.mathlock.app.domain.repository.AppLockStateRepository
import com.mathlock.app.domain.repository.PreferencesRepository
import com.mathlock.app.domain.repository.ProtectedAppsRepository
import com.mathlock.app.platform.accessibility.LockCoordinator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppProtectionCoordinatorTest {

    @Test
    fun setPermanentBlock_turnsOffMathProtected_andClearsMathTimersAndPendingSession() = runTest {
        val now = 1_700_000_000_000L
        val protectedRepo = FakeProtectedAppsRepo(initial = setOf("com.instagram.android"))
        val prefsRepo = FakePrefsRepo()
        val lockRepo = FakeLockStateRepo()

        prefsRepo.setChallengeDeadlineEpochMs("com.instagram.android", now + 60_000L)
        LockCoordinator.startPendingChallenge("com.instagram.android", now + 60_000L)

        val coordinator = AppProtectionCoordinator(
            protectedAppsRepository = protectedRepo,
            preferencesRepository = prefsRepo,
            appLockStateRepository = lockRepo,
            clock = { now }
        )

        val until = coordinator.setPermanentBlock(
            packageName = "com.instagram.android",
            displayName = "Instagram",
            durationMs = 30L * PermanentBlockPolicy.ONE_DAY_MS
        )

        assertEquals(now + 30L * PermanentBlockPolicy.ONE_DAY_MS, until)
        assertFalse(protectedRepo.isPackageProtected("com.instagram.android"))
        assertEquals(0L, prefsRepo.getChallengeDeadlineEpochMs("com.instagram.android"))
        assertTrue("com.instagram.android" in lockRepo.clearedAllStatePackages)
        assertNull(LockCoordinator.pendingChallengePackage)
    }

    @Test
    fun setMathProtected_refusesToEnableWhilePermanentBlockIsActive() = runTest {
        val now = 1_700_000_000_000L
        val protectedRepo = FakeProtectedAppsRepo()
        val prefsRepo = FakePrefsRepo()
        val until = now + 15L * PermanentBlockPolicy.ONE_DAY_MS
        prefsRepo.setPermanentBlockedUntilEpochMs("com.dts.freefireth", until)

        val coordinator = AppProtectionCoordinator(
            protectedAppsRepository = protectedRepo,
            preferencesRepository = prefsRepo,
            clock = { now }
        )

        coordinator.setMathProtected("com.dts.freefireth", "Free Fire", enabled = true)

        assertFalse(protectedRepo.isPackageProtected("com.dts.freefireth"))
        assertEquals(until, prefsRepo.getPermanentBlockedUntilEpochMs("com.dts.freefireth"))
    }

    @Test
    fun setMathProtected_succeedsAfterPermanentBlockExpires_andClearsExpiredTimer() = runTest {
        val initialNow = 1_700_000_000_000L
        val expiredUntil = initialNow + 15L * PermanentBlockPolicy.ONE_DAY_MS
        val afterExpiryNow = expiredUntil + 1_000L
        val protectedRepo = FakeProtectedAppsRepo()
        val prefsRepo = FakePrefsRepo()
        prefsRepo.setPermanentBlockedUntilEpochMs("com.dts.freefireth", expiredUntil)

        val coordinator = AppProtectionCoordinator(
            protectedAppsRepository = protectedRepo,
            preferencesRepository = prefsRepo,
            clock = { afterExpiryNow }
        )

        coordinator.setMathProtected("com.dts.freefireth", "Free Fire", enabled = true)

        assertTrue(protectedRepo.isPackageProtected("com.dts.freefireth"))
        assertEquals(0L, prefsRepo.getPermanentBlockedUntilEpochMs("com.dts.freefireth"))
    }

    @Test
    fun setPermanentBlock_worksDirectlyForUnprotectedApp_andCapsAt180Days() = runTest {
        val now = 1_700_000_000_000L
        val protectedRepo = FakeProtectedAppsRepo()
        val prefsRepo = FakePrefsRepo()

        val coordinator = AppProtectionCoordinator(
            protectedAppsRepository = protectedRepo,
            preferencesRepository = prefsRepo,
            clock = { now }
        )

        val until = coordinator.setPermanentBlock(
            packageName = "com.dts.freefireth",
            displayName = "Free Fire",
            durationMs = 365L * PermanentBlockPolicy.ONE_DAY_MS
        )

        assertEquals(now + PermanentBlockPolicy.MAX_DURATION_MS, until)
        assertFalse(protectedRepo.isPackageProtected("com.dts.freefireth"))
        assertEquals(until, prefsRepo.getPermanentBlockedUntilEpochMs("com.dts.freefireth"))
        assertEquals(4, PermanentBlockPolicy.PRESETS.size)
    }

    private class FakeProtectedAppsRepo(initial: Set<String> = emptySet()) : ProtectedAppsRepository {
        private val packages = MutableStateFlow(initial)
        override fun observeProtectedPackages(): Flow<Set<String>> = packages
        override fun observeProtectedAppCount(): Flow<Int> = MutableStateFlow(packages.value.size)
        override suspend fun getProtectedPackages(): Set<String> = packages.value
        override suspend fun isPackageProtected(packageName: String): Boolean = packageName in packages.value
        override suspend fun setAppProtected(packageName: String, displayName: String, isProtected: Boolean) {
            packages.value = if (isProtected) packages.value + packageName else packages.value - packageName
        }
        override suspend fun getInstalledAppsWithProtectionState(): List<InstalledApp> = emptyList()
    }

    private class FakePrefsRepo : PreferencesRepository {
        private val deadlines = mutableMapOf<String, Long>()
        private val permanentBlocks = mutableMapOf<String, Long>()
        override val settings: Flow<UserSettings> = MutableStateFlow(UserSettings())
        override suspend fun getSettings(): UserSettings = UserSettings()
        override suspend fun setAudioMuted(muted: Boolean) {}
        override suspend fun setUnlockDurationMinutes(minutes: Int) {}
        override suspend fun setHyperOsTipAcknowledged(acknowledged: Boolean) {}
        override suspend fun setOnboardingCompleted(completed: Boolean) {}
        override suspend fun setHasDismissedWelcome(dismissed: Boolean) {}
        override suspend fun getChallengeDeadlineEpochMs(packageName: String): Long = deadlines[packageName] ?: 0L
        override suspend fun setChallengeDeadlineEpochMs(packageName: String, deadlineEpochMs: Long) {
            deadlines[packageName] = deadlineEpochMs
        }
        override suspend fun clearChallengeDeadline(packageName: String) {
            deadlines.remove(packageName)
        }
        override suspend fun getPermanentBlockedUntilEpochMs(packageName: String): Long =
            permanentBlocks[packageName] ?: 0L
        override suspend fun setPermanentBlockedUntilEpochMs(packageName: String, untilEpochMs: Long) {
            permanentBlocks[packageName] = untilEpochMs
        }
        override suspend fun clearPermanentBlock(packageName: String) {
            permanentBlocks.remove(packageName)
        }
    }

    private class FakeLockStateRepo : AppLockStateRepository {
        val clearedUnlockPackages = mutableSetOf<String>()
        val clearedAllStatePackages = mutableSetOf<String>()
        override fun observeStatus(packageName: String): Flow<AppLockStatus> =
            MutableStateFlow(AppLockStatus.ChallengeRequired(0))
        override suspend fun getStatus(packageName: String): AppLockStatus = AppLockStatus.ChallengeRequired(0)
        override suspend fun recordFailure(packageName: String): AppLockStatus = AppLockStatus.ChallengeRequired(1)
        override suspend fun recordSuccess(packageName: String, unlockDurationMinutes: Int): AppLockStatus.Allowed =
            AppLockStatus.Allowed(0L)
        override suspend fun clearUnlock(packageName: String) {
            clearedUnlockPackages.add(packageName)
        }
        override suspend fun clearAllState(packageName: String) {
            clearedAllStatePackages.add(packageName)
        }
    }
}
