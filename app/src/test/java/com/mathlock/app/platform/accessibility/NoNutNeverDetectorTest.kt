package com.mathlock.app.platform.accessibility

import com.mathlock.app.domain.model.NoNutNeverPolicy
import com.mathlock.app.domain.model.NoNutNeverUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class NoNutNeverDetectorTest {

    @Before
    fun setUp() {
        NoNutNeverDetector.setDomainsForTest(
            setOf(
                "pornhub.com",
                "xhamster.com",
                "some-obscure-adult-site.xyz"
            )
        )
        ChallengeAntiCheatMatcher.setCachedBrowsersForTest(setOf("org.example.custombrowser"))
    }

    @Test
    fun extractHost_normalizesValidUrlsAndRejectsNonHostInputs() {
        assertEquals("xhamster.desi", NoNutNeverDetector.extractHost("https://xhamster.desi/videos/123?a=1#top"))
        assertEquals("m.pornhub.com", NoNutNeverDetector.extractHost("http://m.pornhub.com:443/view"))
        assertEquals("xhamster1.com", NoNutNeverDetector.extractHost("xhamster1.com/trending"))
        assertEquals("example.org", NoNutNeverDetector.extractHost("  Example.ORG.  "))
        assertEquals("xvideos.es", NoNutNeverDetector.extractHost("https://user@xvideos.es/home"))

        // Search queries and internal browser URIs must not be parsed as hosts.
        assertNull(NoNutNeverDetector.extractHost("how to block porn"))
        assertNull(NoNutNeverDetector.extractHost("chrome://newtab"))
        assertNull(NoNutNeverDetector.extractHost("about:blank"))
        assertNull(NoNutNeverDetector.extractHost("file:///sdcard/notes.txt"))
        assertNull(NoNutNeverDetector.extractHost("localhost"))
        assertNull(NoNutNeverDetector.extractHost(""))
        assertNull(NoNutNeverDetector.extractHost(null))
        assertNull(NoNutNeverDetector.extractHost("http://[::1]:8080/"))
    }

    @Test
    fun isBlockedHost_matchesExactSubdomainAndMirrorVariants() {
        // Exact & subdomain match from loaded domain list
        assertTrue(NoNutNeverDetector.isBlockedHost("pornhub.com"))
        assertTrue(NoNutNeverDetector.isBlockedHost("www.pornhub.com"))
        assertTrue(NoNutNeverDetector.isBlockedHost("de.some-obscure-adult-site.xyz"))

        // Mirror / TLD / numbered proxy domains via brand-stem & prefix matching
        assertTrue(NoNutNeverDetector.isBlockedHost("xhamster.desi"))
        assertTrue(NoNutNeverDetector.isBlockedHost("xhamster1.com"))
        assertTrue(NoNutNeverDetector.isBlockedHost("m.xhamster42.live"))
        assertTrue(NoNutNeverDetector.isBlockedHost("xhamsterdesi.com"))
        assertTrue(NoNutNeverDetector.isBlockedHost("pornhubproxy.org"))
        assertTrue(NoNutNeverDetector.isBlockedHost("x-videos-3.es"))
        assertTrue(NoNutNeverDetector.isBlockedHost("xnxx2.tv"))
        assertTrue(NoNutNeverDetector.isBlockedHost("spankbanglive.net"))
    }

    @Test
    fun isBlockedHost_allowsBenignSitesAndIncognitoSafePages() {
        assertFalse(NoNutNeverDetector.isBlockedHost("google.com"))
        assertFalse(NoNutNeverDetector.isBlockedHost("duckduckgo.com"))
        assertFalse(NoNutNeverDetector.isBlockedHost("youtube.com"))
        assertFalse(NoNutNeverDetector.isBlockedHost("wikipedia.org"))
        assertFalse(NoNutNeverDetector.isBlockedHost("github.com"))
        assertFalse(NoNutNeverDetector.isBlockedHost("essex.ac.uk"))
        assertFalse(NoNutNeverDetector.isBlockedHost("sussex.ac.uk"))
        assertFalse(NoNutNeverDetector.isBlockedHost("middlesex.gov.uk"))
        assertFalse(NoNutNeverDetector.isBlockedHost("analysis.com"))
        assertFalse(NoNutNeverDetector.isBlockedHost("classic.com"))
        assertFalse(NoNutNeverDetector.isBlockedHost("cocktails.com"))
        assertFalse(NoNutNeverDetector.isBlockedHost("deeper.ai"))
    }

    @Test
    fun findBlockedHost_ignoresIncognitoSafeUrlsAndReturnsFirstBlockedHost() {
        assertNull(
            NoNutNeverDetector.findBlockedHost(
                listOf("You've gone incognito", "google.com", "https://en.wikipedia.org/wiki/Privacy")
            )
        )
        assertEquals(
            "xhamster.desi",
            NoNutNeverDetector.findBlockedHost(
                listOf("about:blank", "https://xhamster.desi/videos", "google.com")
            )
        )
    }

    @Test
    fun parseDomainList_ignoresCommentsAndInvalidEntries() {
        val parsed = NoNutNeverDetector.parseDomainList(
            sequenceOf(
                "# header comment",
                "",
                "www.ExampleAdult.com # inline comment",
                "invalid_no_dot",
                "sub.test.xxx."
            )
        )
        assertEquals(setOf("exampleadult.com", "sub.test.xxx"), parsed)
    }

    @Test
    fun isBrowserPackage_recognizesKnownDiscoveredAndExcludesSystemApps() {
        val launchers = setOf("com.miui.home")
        val imes = setOf("com.google.android.inputmethod.latin")

        assertTrue(NoNutNeverDetector.isBrowserPackage("com.android.chrome", launcherPackages = launchers, imePackages = imes))
        assertTrue(NoNutNeverDetector.isBrowserPackage("org.mozilla.firefox", launcherPackages = launchers, imePackages = imes))
        assertTrue(NoNutNeverDetector.isBrowserPackage("com.brave.browser", launcherPackages = launchers, imePackages = imes))
        assertTrue(NoNutNeverDetector.isBrowserPackage("org.example.custombrowser", launcherPackages = launchers, imePackages = imes))

        assertFalse(NoNutNeverDetector.isBrowserPackage("com.mathlock.app", ownPackageName = "com.mathlock.app", launcherPackages = launchers, imePackages = imes))
        assertFalse(NoNutNeverDetector.isBrowserPackage("com.android.settings", launcherPackages = launchers, imePackages = imes))
        assertFalse(NoNutNeverDetector.isBrowserPackage("com.miui.home", launcherPackages = launchers, imePackages = imes))
        assertFalse(NoNutNeverDetector.isBrowserPackage("com.google.android.inputmethod.latin", launcherPackages = launchers, imePackages = imes))
        assertFalse(NoNutNeverDetector.isBrowserPackage("com.whatsapp", launcherPackages = launchers, imePackages = imes))
    }

    @Test
    fun isUrlBarNode_matchesKnownBrowserAddressBarIdsOnly() {
        assertTrue(NoNutNeverDetector.isUrlBarNode("com.android.chrome:id/url_bar"))
        assertTrue(NoNutNeverDetector.isUrlBarNode("org.mozilla.firefox:id/mozac_browser_toolbar_url_view"))
        assertTrue(NoNutNeverDetector.isUrlBarNode("com.sec.android.app.sbrowser:id/location_bar_edit_text"))
        assertTrue(NoNutNeverDetector.isUrlBarNode("com.duckduckgo.mobile.android:id/omnibarTextInput"))
        assertTrue(NoNutNeverDetector.isUrlBarNode("com.opera.browser:id/url_field"))

        assertFalse(NoNutNeverDetector.isUrlBarNode("com.whatsapp:id/entry"))
        assertFalse(NoNutNeverDetector.isUrlBarNode("com.android.chrome:id/webpage_content"))
        assertFalse(NoNutNeverDetector.isUrlBarNode(null))
        assertFalse(NoNutNeverDetector.isUrlBarNode(""))
    }

    @Test
    fun isPrivateDnsSettingsScreen_blocksDialogOnlyNotGeneralSettings() {
        assertTrue(
            TamperDetector.isPrivateDnsSettingsScreen(
                listOf("Private DNS", "Off", "Automatic", "Private DNS provider hostname", "Save")
            )
        )
        assertTrue(
            TamperDetector.isPrivateDnsSettingsScreen(
                listOf("Select Private DNS mode", "Off", "Automatic", "Designated Private DNS", "Cancel", "Save")
            )
        )
        assertTrue(
            TamperDetector.isPrivateDnsSettingsScreen(
                listOf("Private DNS", "Off", "Automatic", "Save")
            )
        )

        // General Network & internet screen that only lists "Private DNS" row must stay accessible.
        assertFalse(
            TamperDetector.isPrivateDnsSettingsScreen(
                listOf("Network & internet", "Internet", "SIMs", "Airplane mode", "Private DNS", "VPN")
            )
        )
        assertFalse(
            TamperDetector.isPrivateDnsSettingsScreen(
                listOf("Settings", "Wi-Fi", "Display", "Private DNS", "Storage")
            )
        )
    }

    @Test
    fun noNutNeverPolicy_enforcesMinimumOneWeekAndNoEarlyUnlock() {
        val now = 1_700_000_000_000L

        assertEquals(NoNutNeverPolicy.MIN_LOCK_MS, NoNutNeverPolicy.clampNewLockDurationMs(1_000L))
        assertEquals(NoNutNeverPolicy.MAX_LOCK_MS, NoNutNeverPolicy.clampNewLockDurationMs(NoNutNeverPolicy.MAX_LOCK_MS + 99_999L))
        assertEquals(NoNutNeverPolicy.ONE_WEEK_MS, NoNutNeverPolicy.durationMsFor(NoNutNeverUnit.WEEKS, 1))
        assertEquals("1 week", NoNutNeverPolicy.formatDurationLabel(NoNutNeverUnit.WEEKS, 1))
        assertEquals("3 months", NoNutNeverPolicy.formatDurationLabel(NoNutNeverUnit.MONTHS, 3))

        // Enabling while inactive forces at least 1 week.
        assertEquals(
            now + NoNutNeverPolicy.MIN_LOCK_MS,
            NoNutNeverPolicy.resolveLockedUntilEpochMs(
                currentUntilEpochMs = 0L,
                requestedUntilEpochMs = now + 60_000L,
                nowEpochMs = now
            )
        )

        // Attempting to disable or shorten while active keeps the existing lock.
        val activeUntil = now + 14L * NoNutNeverPolicy.ONE_DAY_MS
        assertEquals(
            activeUntil,
            NoNutNeverPolicy.resolveLockedUntilEpochMs(
                currentUntilEpochMs = activeUntil,
                requestedUntilEpochMs = 0L,
                nowEpochMs = now
            )
        )
        assertEquals(
            activeUntil,
            NoNutNeverPolicy.resolveLockedUntilEpochMs(
                currentUntilEpochMs = activeUntil,
                requestedUntilEpochMs = now + 7L * NoNutNeverPolicy.ONE_DAY_MS,
                nowEpochMs = now
            )
        )

        // Once expired, clearing succeeds.
        val expired = now - 1_000L
        assertEquals(
            0L,
            NoNutNeverPolicy.resolveLockedUntilEpochMs(
                currentUntilEpochMs = expired,
                requestedUntilEpochMs = 0L,
                nowEpochMs = now
            )
        )
        assertFalse(NoNutNeverPolicy.isActivelyLocked(expired, now))
        assertTrue(NoNutNeverPolicy.isActivelyLocked(activeUntil, now))
    }

    @Test
    fun shouldGuardAppInfo_activeWhenOnlyNoNutNeverIsLocked() {
        val now = 1_700_000_000_000L
        assertFalse(
            TamperDetector.shouldGuardAppInfo(
                protectedPackages = emptySet(),
                permanentBlockedApps = emptyMap(),
                nowEpochMs = now,
                noNutNeverLockedUntilEpochMs = now - 1_000L
            )
        )
        assertTrue(
            TamperDetector.shouldGuardAppInfo(
                protectedPackages = emptySet(),
                permanentBlockedApps = emptyMap(),
                nowEpochMs = now,
                noNutNeverLockedUntilEpochMs = now + NoNutNeverPolicy.MIN_LOCK_MS
            )
        )
    }
}
