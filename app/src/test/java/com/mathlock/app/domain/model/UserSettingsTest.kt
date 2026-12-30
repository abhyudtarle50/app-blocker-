package com.mathlock.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class UserSettingsTest {

    @Test
    fun defaults_matchProductSpec() {
        val defaults = UserSettings()
        assertFalse(defaults.audioMuted)
        assertEquals(15, defaults.unlockDurationMinutes)
    }

    @Test
    fun clampUnlockDuration_clampsBetween1And60() {
        assertEquals(1, UserSettings.clampUnlockDuration(-15))
        assertEquals(1, UserSettings.clampUnlockDuration(0))
        assertEquals(1, UserSettings.clampUnlockDuration(1))
        assertEquals(5, UserSettings.clampUnlockDuration(5))
        assertEquals(30, UserSettings.clampUnlockDuration(30))
        assertEquals(60, UserSettings.clampUnlockDuration(60))
        assertEquals(60, UserSettings.clampUnlockDuration(120))
    }

    @Test(expected = IllegalArgumentException::class)
    fun constructor_rejectsOutOfRangeDuration() {
        UserSettings(unlockDurationMinutes = 0)
    }
}
