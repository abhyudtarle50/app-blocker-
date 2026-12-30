package com.mathlock.app.ui.onboarding

import com.mathlock.app.domain.model.PermissionHealthState
import com.mathlock.app.domain.model.PermissionStatus
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingSessionStateTest {

    private val missingHealth = PermissionHealthState(
        accessibilityService = PermissionStatus.MISSING,
        overlayPermission = PermissionStatus.MISSING,
        notificationPermission = PermissionStatus.MISSING,
        batteryOptimizationExempt = PermissionStatus.MISSING
    )

    private val completeHealth = PermissionHealthState(
        accessibilityService = PermissionStatus.GRANTED,
        overlayPermission = PermissionStatus.GRANTED,
        notificationPermission = PermissionStatus.NOT_REQUIRED,
        batteryOptimizationExempt = PermissionStatus.GRANTED
    )

    @Test
    fun shouldShow_whenPermissionsMissing_andNotSkipped() {
        val state = OnboardingSessionState()
        assertTrue(state.shouldShow(missingHealth))
    }

    @Test
    fun shouldHide_whenAllPermissionsGrantedOrNotRequired() {
        val state = OnboardingSessionState()
        assertFalse(state.shouldShow(completeHealth))
    }

    @Test
    fun shouldHide_whenSkippedForCurrentSession() {
        val state = OnboardingSessionState().onSkip()
        assertFalse(state.shouldShow(missingHealth))
    }

    @Test
    fun shouldShowAgain_whenManuallyReopened_evenAfterSkipOrComplete() {
        val afterSkip = OnboardingSessionState().onSkip().onReopen()
        assertTrue(afterSkip.shouldShow(missingHealth))

        val afterComplete = OnboardingSessionState().onReopen()
        assertTrue(afterComplete.shouldShow(completeHealth))
    }

    @Test
    fun onDone_dismissesOnboarding_evenIfOtherPermissionsAreStillMissing() {
        val overlayOnly = PermissionHealthState(
            accessibilityService = PermissionStatus.MISSING,
            overlayPermission = PermissionStatus.GRANTED,
            notificationPermission = PermissionStatus.MISSING,
            batteryOptimizationExempt = PermissionStatus.MISSING
        )
        val done = OnboardingSessionState().onDone()
        assertFalse(done.shouldShow(overlayOnly))
        assertFalse(overlayOnly.isProtectionActive)
    }

    @Test
    fun shouldHide_whenOnboardingCompletedPersisted_evenIfPermissionsMissing() {
        val state = OnboardingSessionState()
        assertFalse(state.shouldShow(missingHealth, onboardingCompleted = true))
    }

    @Test
    fun onDone_clearsManualOpenFlag() {
        val done = OnboardingSessionState().onReopen().onDone()
        assertFalse(done.shouldShow(completeHealth))
    }
}
