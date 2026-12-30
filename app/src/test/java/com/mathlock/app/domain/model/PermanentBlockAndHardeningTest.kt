package com.mathlock.app.domain.model

import com.mathlock.app.data.remote.SupabaseAuthRepository
import com.mathlock.app.platform.accessibility.MathLockAccessibilityService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PermanentBlockAndHardeningTest {

    @Test
    fun authRedirectUrl_usesMathLockCallbackDeepLink() {
        assertEquals("mathlock://auth/callback", SupabaseAuthRepository.AUTH_REDIRECT_URL)
    }

    @Test
    fun matchesCalculatorOrSolver_blocksGoogleSearchLensGeminiAndCalculators() {
        assertTrue(
            MathLockAccessibilityService.matchesCalculatorOrSolver(
                "com.google.android.googlequicksearchbox",
                "Google"
            )
        )
        assertTrue(
            MathLockAccessibilityService.matchesCalculatorOrSolver(
                "com.google.ar.lens",
                "Lens"
            )
        )
        assertTrue(
            MathLockAccessibilityService.matchesCalculatorOrSolver(
                "com.google.android.apps.bard",
                "Gemini"
            )
        )
        assertTrue(
            MathLockAccessibilityService.matchesCalculatorOrSolver(
                "com.miui.calculator",
                "Calculator"
            )
        )
        assertFalse(
            MathLockAccessibilityService.matchesCalculatorOrSolver(
                "com.whatsapp",
                "WhatsApp"
            )
        )
    }

    @Test
    fun permanentBlockPolicy_clampsToMaxSixMonthsAndFormatsRemaining() {
        val now = 1_000_000_000L
        val oneYear = now + 365L * PermanentBlockPolicy.ONE_DAY_MS
        val clamped = PermanentBlockPolicy.clampUntilEpochMs(oneYear, now)
        assertEquals(now + PermanentBlockPolicy.MAX_DURATION_MS, clamped)

        assertEquals(0L, PermanentBlockPolicy.clampUntilEpochMs(now - 1000L, now))
        assertTrue(PermanentBlockPolicy.isActivelyBlocked(now + 60_000L, now))
        assertFalse(PermanentBlockPolicy.isActivelyBlocked(now, now))

        val twoDaysThreeHrs = now + (2L * 24L + 3L) * PermanentBlockPolicy.ONE_HOUR_MS
        assertEquals("2 days 3 hrs left", PermanentBlockPolicy.formatRemaining(twoDaysThreeHrs, now))
        assertEquals("45 min left", PermanentBlockPolicy.formatRemaining(now + 45L * 60_000L, now))
        assertEquals(
            "3 hrs 15 min left",
            PermanentBlockPolicy.formatRemaining(now + 3L * PermanentBlockPolicy.ONE_HOUR_MS + 15L * 60_000L, now)
        )
    }

    @Test
    fun permanentBlockPolicy_unitHelpersClampAndComputeExactDurations() {
        // Hours: clamped 1..23, quick-select 1h, 3h, 6h, 12h
        assertEquals(listOf(1, 3, 6, 12), PermanentBlockUnit.HOURS.quickSelectValues)
        assertEquals(1, PermanentBlockPolicy.clampUnitValue(PermanentBlockUnit.HOURS, 0))
        assertEquals(23, PermanentBlockPolicy.clampUnitValue(PermanentBlockUnit.HOURS, 48))
        assertEquals(6L * 3_600_000L, PermanentBlockPolicy.durationMsFor(PermanentBlockUnit.HOURS, 6))
        assertEquals("1 hour", PermanentBlockPolicy.formatDurationLabel(PermanentBlockUnit.HOURS, 1))
        assertEquals("6 hours", PermanentBlockPolicy.formatDurationLabel(PermanentBlockUnit.HOURS, 6))

        // Days: clamped 1..30, quick-select 1d, 3d, 7d, 15d
        assertEquals(listOf(1, 3, 7, 15), PermanentBlockUnit.DAYS.quickSelectValues)
        assertEquals(1, PermanentBlockPolicy.clampUnitValue(PermanentBlockUnit.DAYS, -5))
        assertEquals(30, PermanentBlockPolicy.clampUnitValue(PermanentBlockUnit.DAYS, 99))
        assertEquals(15L * 86_400_000L, PermanentBlockPolicy.durationMsFor(PermanentBlockUnit.DAYS, 15))
        assertEquals("1 day", PermanentBlockPolicy.formatDurationLabel(PermanentBlockUnit.DAYS, 1))
        assertEquals("15 days", PermanentBlockPolicy.formatDurationLabel(PermanentBlockUnit.DAYS, 15))

        // Months: clamped 1..6, quick-select 1m, 2m, 3m, 6m, max 180 days
        assertEquals(listOf(1, 2, 3, 6), PermanentBlockUnit.MONTHS.quickSelectValues)
        assertEquals(1, PermanentBlockPolicy.clampUnitValue(PermanentBlockUnit.MONTHS, 0))
        assertEquals(6, PermanentBlockPolicy.clampUnitValue(PermanentBlockUnit.MONTHS, 12))
        assertEquals(3L * 30L * 86_400_000L, PermanentBlockPolicy.durationMsFor(PermanentBlockUnit.MONTHS, 3))
        assertEquals(180L * 86_400_000L, PermanentBlockPolicy.durationMsFor(PermanentBlockUnit.MONTHS, 12))
        assertEquals("1 month", PermanentBlockPolicy.formatDurationLabel(PermanentBlockUnit.MONTHS, 1))
        assertEquals("3 months", PermanentBlockPolicy.formatDurationLabel(PermanentBlockUnit.MONTHS, 3))
    }

    @Test
    fun installedApp_isPermanentlyBlockedHelper_checksAgainstNow() {
        val now = 1_700_000_000_000L
        val activeApp = InstalledApp(
            packageName = "com.instagram.android",
            displayName = "Instagram",
            isProtected = false,
            permanentBlockedUntilEpochMs = now + 60_000L
        )
        assertTrue(activeApp.isPermanentlyBlocked(now))
        assertFalse(activeApp.isPermanentlyBlocked(now + 60_000L))
        assertFalse(activeApp.isPermanentlyBlocked(now + 120_000L))
    }
}
