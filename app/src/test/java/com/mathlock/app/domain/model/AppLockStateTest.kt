package com.mathlock.app.domain.model

import com.mathlock.app.data.local.dao.AppLockStateDao
import com.mathlock.app.data.local.entity.AppLockStateEntity
import com.mathlock.app.data.repository.AppLockStateRepositoryImpl
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLockStateTest {

    @Test
    fun resolveStatus_nullRecord_returnsChallengeRequiredAttempt1() {
        val status = AppLockPolicy.resolveStatus(null, nowEpochMs = 1_000L)
        assertTrue(status is AppLockStatus.ChallengeRequired)
        assertEquals(1, (status as AppLockStatus.ChallengeRequired).currentAttemptNumber)
    }

    @Test
    fun resolveStatus_activeUnlock_returnsAllowed() {
        val record = AppLockRecord(
            packageName = "com.example.app",
            unlockedUntilEpochMs = 10_000L
        )
        val status = AppLockPolicy.resolveStatus(record, nowEpochMs = 5_000L)
        assertTrue(status is AppLockStatus.Allowed)
        assertEquals(10_000L, (status as AppLockStatus.Allowed).unlockedUntilEpochMs)
    }

    @Test
    fun resolveStatus_expiredUnlock_resetsToChallengeRequired() {
        val record = AppLockRecord(
            packageName = "com.example.app",
            failedAttemptsInSession = 2,
            unlockedUntilEpochMs = 10_000L
        )
        val status = AppLockPolicy.resolveStatus(record, nowEpochMs = 10_000L)
        assertEquals(AppLockStatus.ChallengeRequired(failedAttemptsInSession = 0), status)
    }

    @Test
    fun resolveStatus_activeLockout_returnsLockedOut() {
        val record = AppLockRecord(
            packageName = "com.example.app",
            failedAttemptsInSession = 3,
            lockedUntilEpochMs = 50_000L
        )
        val status = AppLockPolicy.resolveStatus(record, nowEpochMs = 20_000L)
        assertEquals(AppLockStatus.LockedOut(lockedUntilEpochMs = 50_000L), status)
    }

    @Test
    fun resolveStatus_expiredLockout_resetsToChallengeRequired() {
        val record = AppLockRecord(
            packageName = "com.example.app",
            failedAttemptsInSession = 3,
            lockedUntilEpochMs = 50_000L
        )
        val status = AppLockPolicy.resolveStatus(record, nowEpochMs = 50_000L)
        assertEquals(AppLockStatus.ChallengeRequired(failedAttemptsInSession = 0), status)
    }

    @Test
    fun repository_threeStrikeProgression_triggersSixHourLockout() = runTest {
        var now = 1_000_000L
        val dao = InMemoryAppLockStateDao()
        val repo = AppLockStateRepositoryImpl(dao = dao, clock = { now })

        val s1 = repo.recordFailure("com.example.app")
        assertEquals(AppLockStatus.ChallengeRequired(1), s1)
        assertEquals(2, (s1 as AppLockStatus.ChallengeRequired).currentAttemptNumber)

        val s2 = repo.recordFailure("com.example.app")
        assertEquals(AppLockStatus.ChallengeRequired(2), s2)
        assertEquals(3, (s2 as AppLockStatus.ChallengeRequired).currentAttemptNumber)

        val s3 = repo.recordFailure("com.example.app")
        assertTrue(s3 is AppLockStatus.LockedOut)
        assertEquals(
            now + AppLockPolicy.LOCKOUT_DURATION_MS,
            (s3 as AppLockStatus.LockedOut).lockedUntilEpochMs
        )

        // Advance past 6-hour lockout -> resets cleanly to ChallengeRequired(0)
        now += AppLockPolicy.LOCKOUT_DURATION_MS + 1L
        val afterExpiry = repo.getStatus("com.example.app")
        assertEquals(AppLockStatus.ChallengeRequired(0), afterExpiry)
    }

    @Test
    fun repository_successResetsFailuresAndGrantsTemporaryUnlock() = runTest {
        var now = 1_000_000L
        val dao = InMemoryAppLockStateDao()
        val repo = AppLockStateRepositoryImpl(dao = dao, clock = { now })

        repo.recordFailure("com.example.app")
        repo.recordFailure("com.example.app")

        val allowed = repo.recordSuccess("com.example.app", unlockDurationMinutes = 5)
        assertEquals(now + 5 * 60_000L, allowed.unlockedUntilEpochMs)
        assertTrue(repo.getStatus("com.example.app") is AppLockStatus.Allowed)

        // Advance past unlock duration -> expires cleanly to ChallengeRequired(0, appUnlockCount = 1)
        now += 5 * 60_000L
        assertEquals(
            AppLockStatus.ChallengeRequired(failedAttemptsInSession = 0, appUnlockCount = 1),
            repo.getStatus("com.example.app")
        )
    }

    @Test
    fun formatCountdown_formatsHoursMinutesSeconds() {
        assertEquals("06:00:00", AppLockPolicy.formatCountdown(6L * 3600L * 1000L))
        assertEquals("00:05:09", AppLockPolicy.formatCountdown((5L * 60L + 9L) * 1000L))
        assertEquals("00:00:00", AppLockPolicy.formatCountdown(-500L))
    }

    @Test
    fun repository_perPackageIsolation_lockoutOnOneAppDoesNotAffectAnother() = runTest {
        val now = 1_000_000L
        val dao = InMemoryAppLockStateDao()
        val repo = AppLockStateRepositoryImpl(dao = dao, clock = { now })

        // Lock out Instagram after 3 wrong attempts.
        repo.recordFailure("com.instagram.android")
        repo.recordFailure("com.instagram.android")
        val instaLockout = repo.recordFailure("com.instagram.android")
        assertTrue(instaLockout is AppLockStatus.LockedOut)

        // YouTube must remain completely unaffected at Attempt 1 (0 failures).
        val ytStatus = repo.getStatus("com.google.android.youtube")
        assertEquals(AppLockStatus.ChallengeRequired(failedAttemptsInSession = 0), ytStatus)
        assertEquals(1, (ytStatus as AppLockStatus.ChallengeRequired).currentAttemptNumber)

        // Solving YouTube unlocks only YouTube, while Instagram stays locked out.
        val ytUnlock = repo.recordSuccess("com.google.android.youtube", unlockDurationMinutes = 15)
        assertEquals(now + 15 * 60_000L, ytUnlock.unlockedUntilEpochMs)
        assertTrue(repo.getStatus("com.google.android.youtube") is AppLockStatus.Allowed)
        assertTrue(repo.getStatus("com.instagram.android") is AppLockStatus.LockedOut)
    }

    @Test
    fun repository_unlockCountIncrementsOnlyOnSuccess_andClearUnlockPreservesIt() = runTest {
        val now = 1_000_000L
        val dao = InMemoryAppLockStateDao()
        val repo = AppLockStateRepositoryImpl(dao = dao, clock = { now })

        // Wrong answers must NEVER increment appUnlockCount.
        val fail1 = repo.recordFailure("com.instagram.android") as AppLockStatus.ChallengeRequired
        assertEquals(0, fail1.appUnlockCount)

        // Solving increments appUnlockCount to 1.
        repo.recordSuccess("com.instagram.android", unlockDurationMinutes = 5)
        repo.clearUnlock("com.instagram.android")

        val afterExpiry = repo.getStatus("com.instagram.android") as AppLockStatus.ChallengeRequired
        assertEquals(0, afterExpiry.failedAttemptsInSession)
        assertEquals(1, afterExpiry.appUnlockCount)
    }

    private class InMemoryAppLockStateDao : AppLockStateDao {
        private val map = MutableStateFlow<Map<String, AppLockStateEntity>>(emptyMap())

        override suspend fun getByPackage(packageName: String): AppLockStateEntity? =
            map.value[packageName]

        override fun observeByPackage(packageName: String): Flow<AppLockStateEntity?> =
            map.map { it[packageName] }

        override suspend fun upsert(entity: AppLockStateEntity) {
            map.value = map.value + (entity.packageName to entity)
        }

        override suspend fun deleteByPackage(packageName: String) {
            map.value = map.value - packageName
        }
    }
}
