package com.mathlock.app.platform.accessibility

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class TamperDetectorTest {

    @Before
    fun setUp() {
        LockCoordinator.clearPendingChallenge()
        LockCoordinator.markChallengeCleared()
        LockCoordinator.challengeCurrentlyVisible = false
        LockCoordinator.allowTemporarySettingsAccess(durationMs = 0L)
    }

    @Test
    fun isTamperPackage_matchesStrictAllowlistOnly() {
        assertTrue(TamperDetector.isTamperPackage("com.android.settings"))
        assertTrue(TamperDetector.isTamperPackage("com.miui.securitycenter"))
        assertTrue(TamperDetector.isTamperPackage("com.google.android.settings.intelligence"))

        // Reject wildcard "settings" substrings, launchers, SystemUI, own app, and regular apps.
        assertFalse(TamperDetector.isTamperPackage("com.miui.settings"))
        assertFalse(TamperDetector.isTamperPackage("com.oem.custom.settings"))
        assertFalse(TamperDetector.isTamperPackage("com.instagram.android"))
        assertFalse(TamperDetector.isTamperPackage("com.miui.home"))
        assertFalse(TamperDetector.isTamperPackage("com.android.systemui"))
        assertFalse(TamperDetector.isTamperPackage("com.mathlock.app"))
        assertFalse(TamperDetector.isTamperPackage(null))
        assertFalse(TamperDetector.isTamperPackage(""))
    }

    @Test
    fun isTamperScreen_requiresExactIdentityAndAtLeastTwoDistinctAppInfoMarkers() {
        // Valid: exact identity + 2+ distinct specific App Info markers.
        assertTrue(TamperDetector.isTamperScreen(listOf("Burchatta Blocker", "Force stop", "Clear data")))
        assertTrue(TamperDetector.isTamperScreen(listOf("MathLock", "App info", "Force stop")))
        assertTrue(TamperDetector.isTamperScreen(listOf("com.mathlock.app", "CLEAR DATA", "Clear cache")))
        assertTrue(TamperDetector.isTamperScreen(listOf("Burchatta Blocker", "Clear all data", "Uninstall")))
        assertTrue(TamperDetector.isTamperScreen(listOf("Burchatta Blocker", "Clear storage", "Clear cache")))
        assertTrue(TamperDetector.isTamperScreen(listOf("MathLock", "Force stop", "Uninstall")))

        // Invalid: single marker only, duplicate marker, or "Storage" / "Disable" alone.
        assertFalse(TamperDetector.isTamperScreen(listOf("MathLock", "App info")))
        assertFalse(TamperDetector.isTamperScreen(listOf("MathLock", "Force stop")))
        assertFalse(TamperDetector.isTamperScreen(listOf("MathLock", "Storage")))
        assertFalse(TamperDetector.isTamperScreen(listOf("MathLock", "App info", "Storage")))
        assertFalse(TamperDetector.isTamperScreen(listOf("MathLock", "Disable")))
        assertFalse(TamperDetector.isTamperScreen(listOf("Burchatta Blocker", "Clear data", "Clear all data")))
        assertFalse(TamperDetector.isTamperScreen(listOf("Burchatta Blocker", "App info", "App info")))
        assertFalse(TamperDetector.isTamperScreen(listOf("Use Burchatta Blocker", "Force stop", "Clear data")))
    }

    @Test
    fun isTamperScreen_rejectsGeneralSettingsAccessibilityAppsListAndOtherApps() {
        assertFalse(TamperDetector.isTamperScreen(listOf("Wi-Fi", "Display", "Battery", "Sound", "Private DNS")))
        assertFalse(TamperDetector.isTamperScreen(listOf("MathLock", "Accessibility", "Downloaded apps")))
        assertFalse(TamperDetector.isTamperScreen(listOf("Chrome", "Force stop", "Clear data", "Uninstall")))
        assertFalse(TamperDetector.isTamperScreen(listOf("Instagram", "Force stop", "Clear data")))
        assertFalse(TamperDetector.isTamperScreen(emptyList()))

        // Apps list containing Burchatta Blocker among other apps (with list indicator).
        assertFalse(
            TamperDetector.isTamperScreen(
                texts = listOf("Manage apps", "Search apps", "Chrome", "WhatsApp", "Burchatta Blocker", "Uninstall", "App info")
            )
        )
        // Apps list flagged as multi-app list from RecyclerView/ListView metadata.
        assertFalse(
            TamperDetector.isTamperScreen(
                texts = listOf("Burchatta Blocker", "Force stop", "Clear data"),
                headerTexts = listOf("Burchatta Blocker"),
                isMultiAppList = true
            )
        )
        // App name only appears deep in a scrollable list, not in header region.
        val longList = (1..20).map { "App $it" } + listOf("Burchatta Blocker", "Force stop", "Clear data")
        assertFalse(TamperDetector.isTamperScreen(texts = longList))
        assertFalse(
            TamperDetector.isTamperScreen(
                texts = listOf("Chrome", "Force stop", "Clear data", "Burchatta Blocker"),
                headerTexts = listOf("Chrome")
            )
        )
    }

    @Test
    fun shouldBlockAppInfo_enforcesForegroundPackageGateAndScreenRules() {
        val ownPkg = "com.mathlock.app"
        val launchers = setOf("com.miui.home", "com.android.launcher3")
        val imes = setOf("com.google.android.inputmethod.latin")

        // Home screen / SystemUI / swiping / IME / own app -> ALWAYS false.
        assertFalse(
            LockCoordinator.shouldBlockAppInfo(
                eventType = LockCoordinator.EVENT_TYPE_WINDOW_STATE_CHANGED,
                eventPackageName = "com.miui.home",
                activeWindowPackageName = "com.miui.home",
                shouldGuardAppInfo = true,
                screenTexts = listOf("Burchatta Blocker", "Force stop", "Clear data"),
                ownPackageName = ownPkg,
                launcherPackages = launchers,
                imePackages = imes
            )
        )
        assertFalse(
            LockCoordinator.shouldBlockAppInfo(
                eventType = LockCoordinator.EVENT_TYPE_WINDOW_CONTENT_CHANGED,
                eventPackageName = "com.android.systemui",
                activeWindowPackageName = "com.android.systemui",
                shouldGuardAppInfo = true,
                screenTexts = listOf("Burchatta Blocker", "Force stop", "Clear data"),
                ownPackageName = ownPkg,
                launcherPackages = launchers,
                imePackages = imes
            )
        )
        // Stale Settings background event while user is on Home screen or activeWindow is null -> false.
        assertFalse(
            LockCoordinator.shouldBlockAppInfo(
                eventType = LockCoordinator.EVENT_TYPE_WINDOW_CONTENT_CHANGED,
                eventPackageName = "com.android.settings",
                activeWindowPackageName = "com.miui.home",
                shouldGuardAppInfo = true,
                screenTexts = listOf("Burchatta Blocker", "Force stop", "Clear data"),
                ownPackageName = ownPkg,
                launcherPackages = launchers,
                imePackages = imes
            )
        )
        assertFalse(
            LockCoordinator.shouldBlockAppInfo(
                eventType = LockCoordinator.EVENT_TYPE_WINDOW_CONTENT_CHANGED,
                eventPackageName = "com.android.settings",
                activeWindowPackageName = null,
                shouldGuardAppInfo = true,
                screenTexts = listOf("Burchatta Blocker", "Force stop", "Clear data"),
                ownPackageName = ownPkg,
                launcherPackages = launchers,
                imePackages = imes
            )
        )
        // Own app / IME -> false.
        assertFalse(
            LockCoordinator.shouldBlockAppInfo(
                eventType = LockCoordinator.EVENT_TYPE_WINDOW_STATE_CHANGED,
                eventPackageName = ownPkg,
                activeWindowPackageName = ownPkg,
                shouldGuardAppInfo = true,
                screenTexts = listOf("Burchatta Blocker", "Force stop", "Clear data"),
                ownPackageName = ownPkg,
                launcherPackages = launchers,
                imePackages = imes
            )
        )
        assertFalse(
            LockCoordinator.shouldBlockAppInfo(
                eventType = LockCoordinator.EVENT_TYPE_WINDOW_CONTENT_CHANGED,
                eventPackageName = "com.google.android.inputmethod.latin",
                activeWindowPackageName = "com.android.settings",
                shouldGuardAppInfo = true,
                screenTexts = listOf("Burchatta Blocker", "Force stop", "Clear data"),
                ownPackageName = ownPkg,
                launcherPackages = launchers,
                imePackages = imes
            )
        )

        // Normal Settings (Wi-Fi, Display, Private DNS) -> false.
        assertFalse(
            LockCoordinator.shouldBlockAppInfo(
                eventType = LockCoordinator.EVENT_TYPE_WINDOW_STATE_CHANGED,
                eventPackageName = "com.android.settings",
                activeWindowPackageName = "com.android.settings",
                shouldGuardAppInfo = true,
                screenTexts = listOf("Settings", "Wi-Fi", "Display", "Private DNS", "Storage"),
                ownPackageName = ownPkg,
                launcherPackages = launchers,
                imePackages = imes
            )
        )

        // Settings Apps list containing Burchatta Blocker among other apps -> false.
        assertFalse(
            LockCoordinator.shouldBlockAppInfo(
                eventType = LockCoordinator.EVENT_TYPE_WINDOW_STATE_CHANGED,
                eventPackageName = "com.android.settings",
                activeWindowPackageName = "com.android.settings",
                shouldGuardAppInfo = true,
                screenTexts = listOf("All apps", "Search apps", "Chrome", "WhatsApp", "Burchatta Blocker", "Force stop", "Clear data"),
                ownPackageName = ownPkg,
                launcherPackages = launchers,
                imePackages = imes
            )
        )

        // Another app's App Info (Chrome with Force stop + Clear data) -> false.
        assertFalse(
            LockCoordinator.shouldBlockAppInfo(
                eventType = LockCoordinator.EVENT_TYPE_WINDOW_STATE_CHANGED,
                eventPackageName = "com.android.settings",
                activeWindowPackageName = "com.android.settings",
                shouldGuardAppInfo = true,
                screenTexts = listOf("App info", "Chrome", "Force stop", "Clear data", "Uninstall"),
                headerTexts = listOf("App info", "Chrome"),
                ownPackageName = ownPkg,
                launcherPackages = launchers,
                imePackages = imes
            )
        )

        // Burchatta Blocker's own App Info when shouldGuardAppInfo == true -> true.
        assertTrue(
            LockCoordinator.shouldBlockAppInfo(
                eventType = LockCoordinator.EVENT_TYPE_WINDOW_STATE_CHANGED,
                eventPackageName = "com.android.settings",
                activeWindowPackageName = "com.android.settings",
                shouldGuardAppInfo = true,
                screenTexts = listOf("App info", "Burchatta Blocker", "Force stop", "Clear data"),
                headerTexts = listOf("App info", "Burchatta Blocker"),
                ownPackageName = ownPkg,
                launcherPackages = launchers,
                imePackages = imes
            )
        )
        assertTrue(
            LockCoordinator.shouldBlockAppInfo(
                eventType = LockCoordinator.EVENT_TYPE_WINDOW_CONTENT_CHANGED,
                eventPackageName = "com.miui.securitycenter",
                activeWindowPackageName = "com.miui.securitycenter",
                shouldGuardAppInfo = true,
                screenTexts = listOf("Burchatta Blocker", "Force stop", "Clear data"),
                headerTexts = listOf("Burchatta Blocker"),
                ownPackageName = ownPkg,
                launcherPackages = launchers,
                imePackages = imes
            )
        )

        // Guard disabled or unsupported event type -> false.
        assertFalse(
            LockCoordinator.shouldBlockAppInfo(
                eventType = LockCoordinator.EVENT_TYPE_WINDOW_STATE_CHANGED,
                eventPackageName = "com.android.settings",
                activeWindowPackageName = "com.android.settings",
                shouldGuardAppInfo = false,
                screenTexts = listOf("Burchatta Blocker", "Force stop", "Clear data"),
                headerTexts = listOf("Burchatta Blocker"),
                ownPackageName = ownPkg,
                launcherPackages = launchers,
                imePackages = imes
            )
        )
        assertFalse(
            LockCoordinator.shouldBlockAppInfo(
                eventType = 9999,
                eventPackageName = "com.android.settings",
                activeWindowPackageName = "com.android.settings",
                shouldGuardAppInfo = true,
                screenTexts = listOf("Burchatta Blocker", "Force stop", "Clear data"),
                headerTexts = listOf("Burchatta Blocker"),
                ownPackageName = ownPkg,
                launcherPackages = launchers,
                imePackages = imes
            )
        )
    }

    @Test
    fun lockCoordinator_tracksActiveChallengeLifecycle() {
        assertFalse(LockCoordinator.hasActiveChallenge())
        assertNull(LockCoordinator.getActiveChallengePackage())

        LockCoordinator.markChallengeStarted("com.instagram.android")
        assertTrue(LockCoordinator.hasActiveChallenge())
        assertEquals("com.instagram.android", LockCoordinator.getActiveChallengePackage())

        LockCoordinator.markChallengeCleared()
        assertFalse(LockCoordinator.hasActiveChallenge())
        assertNull(LockCoordinator.getActiveChallengePackage())
    }

    @Test
    fun lockCoordinator_tracksTemporarySettingsBypass() {
        assertFalse(LockCoordinator.isTemporarySettingsAccessAllowed())

        LockCoordinator.allowTemporarySettingsAccess(durationMs = 60_000L)
        assertTrue(LockCoordinator.isTemporarySettingsAccessAllowed())

        LockCoordinator.clearTemporarySettingsAccess()
        assertFalse(LockCoordinator.isTemporarySettingsAccessAllowed())

        LockCoordinator.allowTemporarySettingsAccess(durationMs = 0L)
        assertFalse(LockCoordinator.isTemporarySettingsAccessAllowed())
    }

    @Test
    fun lockCoordinator_pendingChallengeSurvivesUiVisibilityReset() {
        LockCoordinator.startPendingChallenge("com.instagram.android")
        LockCoordinator.markChallengeStarted("com.instagram.android")
        LockCoordinator.challengeCurrentlyVisible = true

        // Simulate ChallengeActivity.onDestroy() / Home minimization.
        LockCoordinator.challengeCurrentlyVisible = false
        LockCoordinator.markChallengeCleared()

        assertTrue(LockCoordinator.hasPendingChallenge())
        assertEquals("com.instagram.android", LockCoordinator.pendingChallengePackage)
        assertTrue(LockCoordinator.hasActiveChallenge())
        assertEquals("com.instagram.android", LockCoordinator.getActiveChallengePackage())

        // Only explicit solve or 3-strike lockout clears pendingChallengePackage.
        LockCoordinator.clearPendingChallenge()
        assertFalse(LockCoordinator.hasPendingChallenge())
        assertNull(LockCoordinator.pendingChallengePackage)
        assertEquals(0L, LockCoordinator.pendingChallengeDeadlineEpochMs)
        assertFalse(LockCoordinator.hasActiveChallenge())
    }

    @Test
    fun lockCoordinator_tracksPendingDeadlineEpochMs() {
        LockCoordinator.startPendingChallenge("com.instagram.android", deadlineEpochMs = 500_000L)
        assertEquals("com.instagram.android", LockCoordinator.pendingChallengePackage)
        assertEquals(500_000L, LockCoordinator.pendingChallengeDeadlineEpochMs)

        LockCoordinator.updatePendingDeadline(650_000L)
        assertEquals(650_000L, LockCoordinator.pendingChallengeDeadlineEpochMs)

        LockCoordinator.clearPendingChallenge()
        assertEquals(0L, LockCoordinator.pendingChallengeDeadlineEpochMs)
    }

    @Test
    fun matchesCalculatorApp_detectsDefaultAndThirdPartyCalculatorsWithoutFalsePositives() {
        assertTrue(MathLockAccessibilityService.matchesCalculatorApp("com.miui.calculator", "Calculator"))
        assertTrue(MathLockAccessibilityService.matchesCalculatorApp("com.google.android.calculator", null))
        assertTrue(MathLockAccessibilityService.matchesCalculatorApp("com.example.calc", "Math Tool"))
        assertTrue(MathLockAccessibilityService.matchesCalculatorApp("com.example.my_calc", null))
        assertTrue(MathLockAccessibilityService.matchesCalculatorApp("com.example.calci", null))
        assertTrue(MathLockAccessibilityService.matchesCalculatorApp("com.random.tool", "Smart Calculator Pro"))

        assertFalse(MathLockAccessibilityService.matchesCalculatorApp("com.instagram.android", "Instagram"))
        assertFalse(MathLockAccessibilityService.matchesCalculatorApp("com.android.calendar", "Calendar"))
        assertFalse(MathLockAccessibilityService.matchesCalculatorApp("com.garena.game.ffi", "Free Fire"))
    }

    @Test
    fun shouldGuardAppInfo_activeForEitherMathProtectionOrPermanentBlock() {
        val now = 1_700_000_000_000L

        assertFalse(TamperDetector.shouldGuardAppInfo(emptySet(), emptyMap(), now))
        assertFalse(
            TamperDetector.shouldGuardAppInfo(
                emptySet(),
                mapOf("com.dts.freefireth" to now - 1_000L),
                now
            )
        )
        assertTrue(
            TamperDetector.shouldGuardAppInfo(
                setOf("com.instagram.android"),
                emptyMap(),
                now
            )
        )
        assertTrue(
            TamperDetector.shouldGuardAppInfo(
                emptySet(),
                mapOf("com.dts.freefireth" to now + 60_000L),
                now
            )
        )
    }
}
