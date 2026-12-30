package com.mathlock.app.platform.accessibility

import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChallengeAntiCheatMatcherTest {

    @After
    fun tearDown() {
        ChallengeAntiCheatMatcher.setCachedBrowsersForTest(emptySet())
    }

    @Test
    fun browsers_matchExplicitKeywordsAndDynamicDiscovery() {
        assertTrue(ChallengeAntiCheatMatcher.isBlockedDuringChallenge("com.android.chrome"))
        assertTrue(ChallengeAntiCheatMatcher.isBlockedDuringChallenge("com.brave.browser"))
        assertTrue(ChallengeAntiCheatMatcher.isBlockedDuringChallenge("org.mozilla.firefox"))
        assertTrue(ChallengeAntiCheatMatcher.isBlockedDuringChallenge("com.sec.android.app.sbrowser"))

        // Dynamically discovered unknown browser package
        ChallengeAntiCheatMatcher.setCachedBrowsersForTest(setOf("com.custom.webview.app"))
        assertTrue(ChallengeAntiCheatMatcher.isBlockedDuringChallenge("com.custom.webview.app"))
    }

    @Test
    fun searchAndLens_matchDuringActiveChallenge() {
        assertTrue(ChallengeAntiCheatMatcher.isBlockedDuringChallenge("com.google.android.googlequicksearchbox"))
        assertTrue(ChallengeAntiCheatMatcher.isBlockedDuringChallenge("com.google.ar.lens"))
        assertTrue(ChallengeAntiCheatMatcher.isBlockedDuringChallenge("com.google.android.apps.searchlite"))
    }

    @Test
    fun aiChatbots_matchDuringActiveChallenge() {
        assertTrue(ChallengeAntiCheatMatcher.isBlockedDuringChallenge("com.openai.chatgpt"))
        assertTrue(ChallengeAntiCheatMatcher.isBlockedDuringChallenge("com.google.android.apps.bard"))
        assertTrue(ChallengeAntiCheatMatcher.isBlockedDuringChallenge("com.deepseek.chat"))
        assertTrue(ChallengeAntiCheatMatcher.isBlockedDuringChallenge("ai.perplexity.app.android"))
        assertTrue(ChallengeAntiCheatMatcher.isBlockedDuringChallenge("com.anthropic.claude"))
        assertTrue(ChallengeAntiCheatMatcher.isBlockedDuringChallenge("com.microsoft.copilot"))
        assertTrue(ChallengeAntiCheatMatcher.isBlockedDuringChallenge("ai.x.grok"))
    }

    @Test
    fun calculatorsAndMathSolvers_matchDuringActiveChallenge() {
        assertTrue(ChallengeAntiCheatMatcher.isBlockedDuringChallenge("com.google.android.calculator"))
        assertTrue(ChallengeAntiCheatMatcher.isBlockedDuringChallenge("com.miui.calculator"))
        assertTrue(ChallengeAntiCheatMatcher.isBlockedDuringChallenge("com.microblink.photomath"))
        assertTrue(ChallengeAntiCheatMatcher.isBlockedDuringChallenge("com.bagatrix.mathway.android"))
        assertTrue(ChallengeAntiCheatMatcher.isBlockedDuringChallenge("com.google.android.apps.socratic"))
        assertTrue(ChallengeAntiCheatMatcher.isBlockedDuringChallenge("com.symbolab.app"))
    }

    @Test
    fun normalAppsAndMathLock_doNotMatch() {
        val ownPkg = "com.mathlock.app"
        val launchers = setOf("com.miui.home")

        assertFalse(
            ChallengeAntiCheatMatcher.isBlockedDuringChallenge(
                packageName = "com.whatsapp",
                ownPackageName = ownPkg,
                launcherPackages = launchers
            )
        )
        assertFalse(
            ChallengeAntiCheatMatcher.isBlockedDuringChallenge(
                packageName = "com.android.dialer",
                ownPackageName = ownPkg,
                launcherPackages = launchers
            )
        )
        assertFalse(
            ChallengeAntiCheatMatcher.isBlockedDuringChallenge(
                packageName = "com.android.settings",
                ownPackageName = ownPkg,
                launcherPackages = launchers
            )
        )
        assertFalse(
            ChallengeAntiCheatMatcher.isBlockedDuringChallenge(
                packageName = ownPkg,
                ownPackageName = ownPkg,
                launcherPackages = launchers
            )
        )
        assertFalse(
            ChallengeAntiCheatMatcher.isBlockedDuringChallenge(
                packageName = "com.miui.home",
                ownPackageName = ownPkg,
                launcherPackages = launchers
            )
        )
        assertFalse(
            ChallengeAntiCheatMatcher.isBlockedDuringChallenge(
                packageName = "com.google.android.inputmethod.latin",
                ownPackageName = ownPkg,
                launcherPackages = launchers,
                imePackages = setOf("com.google.android.inputmethod.latin")
            )
        )
        assertFalse(
            ChallengeAntiCheatMatcher.isBlockedDuringChallenge(
                packageName = "com.miui.systemui",
                ownPackageName = ownPkg,
                launcherPackages = launchers
            )
        )
        // Narrowed keyword checks: avoid false positives on unrelated apps containing "edge", "poe", "opera", "calc".
        assertFalse(ChallengeAntiCheatMatcher.isBlockedDuringChallenge("com.sec.android.app.edgelighting"))
        assertFalse(ChallengeAntiCheatMatcher.isBlockedDuringChallenge("com.example.poetry"))
        assertFalse(ChallengeAntiCheatMatcher.isBlockedDuringChallenge("com.carrier.operator"))
        assertFalse(ChallengeAntiCheatMatcher.isBlockedDuringChallenge("com.example.recalculate"))
        // Still block real browsers/Poe/Edge.
        assertTrue(ChallengeAntiCheatMatcher.isBlockedDuringChallenge("com.microsoft.emmx"))
        assertTrue(ChallengeAntiCheatMatcher.isBlockedDuringChallenge("com.opera.browser"))
        assertTrue(ChallengeAntiCheatMatcher.isBlockedDuringChallenge("com.quora.poe"))
    }
}
