package com.mathlock.app.platform.accessibility

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ForegroundEventFilterTest {

    private val ownPkg = "com.mathlock.app"
    private val protectedSet = setOf("com.example.social", "com.example.game")

    @Test
    fun ignoresNullBlankOwnSystemAndUnprotectedPackages() {
        val filter = ForegroundEventFilter(ownPackageName = ownPkg, debounceWindowMs = 1_000L)

        assertFalse(filter.shouldLaunchChallenge(null, protectedSet, nowMs = 1_000L))
        assertFalse(filter.shouldLaunchChallenge("", protectedSet, nowMs = 1_000L))
        assertFalse(filter.shouldLaunchChallenge("   ", protectedSet, nowMs = 1_000L))
        assertFalse(filter.shouldLaunchChallenge(ownPkg, protectedSet, nowMs = 1_000L))
        assertFalse(filter.shouldLaunchChallenge("com.android.systemui", protectedSet, nowMs = 1_000L))
        assertFalse(filter.shouldLaunchChallenge("com.miui.home", protectedSet, nowMs = 1_000L))
        assertFalse(filter.shouldLaunchChallenge("com.other.unprotected", protectedSet, nowMs = 1_000L))
    }

    @Test
    fun ignoresExtraDynamicLauncherOrImePackages() {
        val filter = ForegroundEventFilter(ownPackageName = ownPkg, debounceWindowMs = 1_000L)

        assertFalse(
            filter.shouldLaunchChallenge(
                packageName = "com.example.social",
                protectedPackages = protectedSet,
                nowMs = 1_000L,
                extraIgnoredPackages = setOf("com.example.social")
            )
        )
    }

    @Test
    fun debouncesRapidDuplicatesForSamePackage_andAllowsAfterWindow() {
        val filter = ForegroundEventFilter(ownPackageName = ownPkg, debounceWindowMs = 1_000L)

        assertTrue(filter.shouldLaunchChallenge("com.example.social", protectedSet, nowMs = 5_000L))
        assertFalse(filter.shouldLaunchChallenge("com.example.social", protectedSet, nowMs = 5_200L))
        assertFalse(filter.shouldLaunchChallenge("com.example.social", protectedSet, nowMs = 5_999L))
        assertTrue(filter.shouldLaunchChallenge("com.example.social", protectedSet, nowMs = 6_000L))
    }

    @Test
    fun switchingToDifferentProtectedPackage_launchesImmediately() {
        val filter = ForegroundEventFilter(ownPackageName = ownPkg, debounceWindowMs = 1_000L)

        assertTrue(filter.shouldLaunchChallenge("com.example.social", protectedSet, nowMs = 5_000L))
        assertTrue(filter.shouldLaunchChallenge("com.example.game", protectedSet, nowMs = 5_100L))
        assertFalse(filter.shouldLaunchChallenge("com.example.game", protectedSet, nowMs = 5_500L))
    }

    @Test
    fun reset_clearsDebounceState() {
        val filter = ForegroundEventFilter(ownPackageName = ownPkg, debounceWindowMs = 1_000L)

        assertTrue(filter.shouldLaunchChallenge("com.example.social", protectedSet, nowMs = 5_000L))
        assertFalse(filter.shouldLaunchChallenge("com.example.social", protectedSet, nowMs = 5_100L))

        filter.reset()
        assertTrue(filter.shouldLaunchChallenge("com.example.social", protectedSet, nowMs = 5_200L))
    }
}
