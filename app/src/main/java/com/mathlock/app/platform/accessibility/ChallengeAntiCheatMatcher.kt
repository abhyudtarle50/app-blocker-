package com.mathlock.app.platform.accessibility

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build

/**
 * Three-layer anti-cheat matcher used ONLY during an active math challenge
 * (`pendingChallengePackage != null && challengeDeadlineEpochMs > now`).
 *
 * Layer 1: Dynamic browser discovery via `ACTION_VIEW` `https://example.com`.
 * Layer 2: Explicit known Search / Lens / Circle to Search / AI / Math Solver packages.
 * Layer 3: Case-insensitive keyword fallback on `packageName` (and optional `appLabel` for calculators).
 */
object ChallengeAntiCheatMatcher {

    @Volatile
    private var cachedBrowserPackages: Set<String> = emptySet()

    val EXPLICIT_BLOCKED_PACKAGES: Set<String> = setOf(
        // Search / Lens / Circle to Search / Assistant
        "com.google.android.googlequicksearchbox",
        "com.google.ar.lens",
        "com.google.android.apps.searchlite",
        "com.google.android.apps.googleassistant",
        // Browsers with non-obvious package names
        "com.microsoft.emmx",
        // AI Chatbots
        "com.openai.chatgpt",
        "com.google.android.apps.bard",
        "com.deepseek.chat",
        "ai.perplexity.app.android",
        "com.anthropic.claude",
        "com.microsoft.copilot",
        "ai.x.grok",
        // Math Solvers
        "com.microblink.photomath",
        "com.bagatrix.mathway.android",
        "com.google.android.apps.socratic"
    )

    private val KEYWORD_TOKENS: List<String> = listOf(
        // Browsers / Search
        "browser",
        "chrome",
        "brave",
        "firefox",
        "emmx",
        "com.opera.",
        "duckduckgo",
        "sbrowser",
        "yandex",
        "vivaldi",
        "kiwibrowser",
        "torproject",
        "ecosia",
        "searchbox",
        // AI Chatbots
        "chatgpt",
        "openai",
        "gemini",
        "bard",
        "deepseek",
        "perplexity",
        "claude",
        "anthropic",
        "copilot",
        "grok",
        "com.quora.poe",
        "meta.ai",
        "qwen",
        "mistral",
        // Calculators / Math Solvers
        "calculator",
        ".calc",
        "_calc",
        "calci",
        "photomath",
        "mathway",
        "symbolab",
        "socratic"
    )

    fun refreshInstalledBrowsers(
        packageManager: PackageManager,
        excludedPackageName: String? = null
    ): Set<String> {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
        val resolved = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.queryIntentActivities(
                    intent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            }
        }.getOrDefault(emptyList())

        val browsers = resolved
            .mapNotNull { it.activityInfo?.packageName?.lowercase() }
            .filter { pkg -> pkg.isNotBlank() && pkg != excludedPackageName?.lowercase() }
            .toSet()

        cachedBrowserPackages = browsers
        return browsers
    }

    fun getCachedBrowsers(): Set<String> = cachedBrowserPackages

    internal fun setCachedBrowsersForTest(browsers: Set<String>) {
        cachedBrowserPackages = browsers.map { it.lowercase() }.toSet()
    }

    fun isBlockedDuringChallenge(
        packageName: String,
        appLabel: String? = null,
        ownPackageName: String? = null,
        launcherPackages: Set<String> = emptySet(),
        imePackages: Set<String> = emptySet()
    ): Boolean {
        val lowerPkg = packageName.trim().lowercase()
        if (lowerPkg.isEmpty()) return false
        if (lowerPkg == ownPackageName?.lowercase() ||
            lowerPkg == LockCoordinator.SYSTEM_UI_PACKAGE ||
            lowerPkg == "com.miui.systemui" ||
            lowerPkg == "com.android.permissioncontroller" ||
            lowerPkg in TamperDetector.TAMPER_PACKAGES ||
            launcherPackages.any { it.equals(lowerPkg, ignoreCase = true) } ||
            imePackages.any { it.equals(lowerPkg, ignoreCase = true) }
        ) {
            return false
        }

        // Layer 1: Dynamically discovered browsers
        if (lowerPkg in cachedBrowserPackages) return true

        // Layer 2: Explicit known packages
        if (lowerPkg in EXPLICIT_BLOCKED_PACKAGES) return true

        // Layer 3: Case-insensitive keyword fallback
        if (KEYWORD_TOKENS.any { token -> lowerPkg.contains(token) }) return true

        // Optional app-label check for OEM calculators with non-standard package names
        return appLabel?.lowercase()?.contains("calculator") == true
    }
}
