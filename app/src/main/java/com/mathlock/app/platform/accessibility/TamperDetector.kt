package com.mathlock.app.platform.accessibility

/**
 * Pure text-matching helper for detecting Settings / HyperOS Security screens
 * that specifically show MathLock's / Burchatta Blocker's own App Info screen.
 */
object TamperDetector {

    /**
     * Strict allowlist of system packages permitted to trigger App Info detection.
     * No wildcard substring matching is performed.
     */
    val TAMPER_PACKAGES: Set<String> = setOf(
        "com.android.settings",
        "com.miui.securitycenter",
        "com.google.android.settings.intelligence"
    )

    /**
     * Exact normalized app identity labels/package name matched on the screen header/title.
     */
    val APP_IDENTITY_EXACT_VALUES: Set<String> = setOf(
        "burchatta blocker",
        "mathlock",
        "com.mathlock.app"
    )

    /**
     * Unambiguous App Info action buttons / screen markers.
     * At least [MIN_MATCHED_KEYWORDS] distinct markers must appear in the same window.
     */
    val APP_INFO_MARKERS: Set<String> = setOf(
        "force stop",
        "uninstall",
        "clear data",
        "clear cache",
        "clear storage",
        "app info"
    )

    /**
     * Phrases that identify an Apps-list screen rather than a single app's App Info screen.
     */
    private val APPS_LIST_INDICATORS: List<String> = listOf(
        "search apps",
        "search installed apps",
        "manage apps",
        "see all apps",
        "all apps",
        "show system apps",
        "show system",
        "recently opened apps",
        "installed apps",
        "sort by"
    )

    const val MIN_MATCHED_KEYWORDS = 2
    const val MAX_INSPECTED_NODES = 120
    const val MAX_TREE_DEPTH = 12
    const val MAX_HEADER_TEXT_INDEX = 12
    const val MULTI_APP_LIST_MIN_ROW_COUNT = 25

    fun isTamperPackage(packageName: String?): Boolean =
        !packageName.isNullOrBlank() && packageName in TAMPER_PACKAGES

    fun shouldGuardAppInfo(
        protectedPackages: Set<String>,
        permanentBlockedApps: Map<String, Long>,
        nowEpochMs: Long = System.currentTimeMillis(),
        noNutNeverLockedUntilEpochMs: Long = 0L
    ): Boolean {
        val hasActiveMathProtection = protectedPackages.isNotEmpty()
        val hasActivePermanentBlock = permanentBlockedApps.values.any { it > nowEpochMs }
        val hasActiveNoNutNever = noNutNeverLockedUntilEpochMs > nowEpochMs
        return hasActiveMathProtection || hasActivePermanentBlock || hasActiveNoNutNever
    }

    /**
     * Matches Android's Private DNS configuration dialog so users cannot disable
     * Private DNS while the No Nut Never commitment lock is active.
     * Deliberately separate from [isTamperScreen] so normal Settings navigation
     * (including rows that merely mention "Private DNS") is never blocked.
     */
    fun isPrivateDnsSettingsScreen(texts: Iterable<String>): Boolean {
        var sawPrivateDns = false
        var sawProviderHostnameField = false
        var sawOff = false
        var sawAutomatic = false
        var sawSave = false
        var sawModeOption = false

        for (raw in texts) {
            val normalized = raw.trim().lowercase()
            if (normalized.isEmpty()) continue
            if (normalized.contains("private dns")) {
                sawPrivateDns = true
            }
            if (normalized.contains("private dns provider hostname") ||
                normalized.contains("enter hostname of dns provider") ||
                normalized.contains("specified dns") ||
                normalized.contains("designated private dns")
            ) {
                sawProviderHostnameField = true
            }
            if (normalized == "off") sawOff = true
            if (normalized == "automatic" || normalized == "auto" || normalized == "opportunistic") {
                sawAutomatic = true
            }
            if (normalized == "save") sawSave = true
            if (normalized == "on" || normalized.contains("hostname")) {
                sawModeOption = true
            }
        }

        if (!sawPrivateDns) return false
        if (sawProviderHostnameField) return true
        return sawOff && sawAutomatic && (sawSave || sawModeOption)
    }

    /**
     * Matches ONLY when the foreground Settings/Security window simultaneously shows:
     * 1. Not an Apps-list screen (`isMultiAppList == false` and no list-screen indicators).
     * 2. Exact app identity match (`"Burchatta Blocker"`, `"MathLock"`, or `"com.mathlock.app"`),
     *    preferring header/title nodes (never matching a row buried in a scrollable list of apps).
     * 3. At least two distinct specific App Info markers from [APP_INFO_MARKERS].
     */
    fun isTamperScreen(
        texts: Iterable<String>,
        headerTexts: Iterable<String> = emptyList(),
        isMultiAppList: Boolean = false
    ): Boolean {
        if (isMultiAppList) return false

        val matchedMarkers = mutableSetOf<String>()
        var nonEmptyIndex = 0
        var foundExactIdentityInHeaderRegion = false
        var foundExactIdentityAnywhere = false
        var hasExplicitHeaderTexts = false

        for (rawHeader in headerTexts) {
            val normalizedHeader = rawHeader.trim().lowercase()
            if (normalizedHeader.isEmpty()) continue
            hasExplicitHeaderTexts = true
            if (normalizedHeader in APP_IDENTITY_EXACT_VALUES) {
                foundExactIdentityInHeaderRegion = true
                foundExactIdentityAnywhere = true
            }
        }

        for (raw in texts) {
            val normalized = raw.trim().lowercase()
            if (normalized.isEmpty()) continue

            if (APPS_LIST_INDICATORS.any { indicator -> normalized.contains(indicator) }) {
                return false
            }

            if (normalized in APP_IDENTITY_EXACT_VALUES) {
                foundExactIdentityAnywhere = true
                if (!hasExplicitHeaderTexts && nonEmptyIndex < MAX_HEADER_TEXT_INDEX) {
                    foundExactIdentityInHeaderRegion = true
                }
            }

            canonicalAppInfoMarker(normalized)?.let { marker ->
                matchedMarkers.add(marker)
            }

            nonEmptyIndex++
        }

        if (!foundExactIdentityAnywhere) return false
        // Reject when the app name only appears buried deep in a scrollable list rather than the header.
        if (!foundExactIdentityInHeaderRegion) return false

        return matchedMarkers.size >= MIN_MATCHED_KEYWORDS
    }

    private fun canonicalAppInfoMarker(normalized: String): String? = when (normalized) {
        "force stop" -> "force stop"
        "uninstall" -> "uninstall"
        "clear data", "clear all data" -> "clear data"
        "clear cache" -> "clear cache"
        "clear storage" -> "clear storage"
        "app info" -> "app info"
        else -> null
    }
}
