package com.mathlock.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PermissionHealthTest {

    @Test
    fun defaultState_reportsProtectionInactiveHonestly() {
        val state = PermissionHealthState()
        assertEquals(PermissionStatus.MISSING, state.accessibilityService)
        assertFalse(state.isProtectionActive)
        assertEquals("Protection inactive — required permission missing.", state.statusHeadline)
    }

    @Test
    fun overlayGrantedAlone_withoutAccessibility_isStillInactive() {
        val state = PermissionHealthState(
            accessibilityService = PermissionStatus.MISSING,
            overlayPermission = PermissionStatus.GRANTED,
            notificationPermission = PermissionStatus.GRANTED,
            batteryOptimizationExempt = PermissionStatus.GRANTED
        )
        assertFalse(state.isProtectionActive)
        assertEquals("Protection inactive — required permission missing.", state.statusHeadline)
    }

    @Test
    fun accessibilityGranted_reportsActive_andWarnsIfBatteryRestricted() {
        val restricted = PermissionHealthState(
            accessibilityService = PermissionStatus.GRANTED,
            batteryOptimizationExempt = PermissionStatus.MISSING
        )
        assertTrue(restricted.isProtectionActive)
        assertEquals("Protection active", restricted.statusHeadline)
        assertTrue(restricted.statusDetail.contains("battery optimization is still active"))

        val exempt = restricted.copy(batteryOptimizationExempt = PermissionStatus.GRANTED)
        assertTrue(exempt.isProtectionActive)
        assertTrue(exempt.statusDetail.contains("battery optimization is exempted"))
    }
}
