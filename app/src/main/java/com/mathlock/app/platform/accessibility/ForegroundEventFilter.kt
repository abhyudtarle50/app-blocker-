package com.mathlock.app.platform.accessibility

/**
 * Pure Kotlin filter and debouncer for Accessibility `TYPE_WINDOW_STATE_CHANGED` events.
 *
 * Prevents self-trigger loops, ignores empty/system/launcher/keyboard packages,
 * and suppresses rapid duplicate launches for the same foreground package.
 */
class ForegroundEventFilter(
    private val ownPackageName: String,
    private val debounceWindowMs: Long = DEFAULT_DEBOUNCE_WINDOW_MS,
    private val ignoredPackages: Set<String> = DEFAULT_IGNORED_PACKAGES
) {
    private var lastLaunchedPackage: String? = null
    private var lastLaunchTimeMs: Long = Long.MIN_VALUE

    @Synchronized
    fun shouldLaunchChallenge(
        packageName: String?,
        protectedPackages: Set<String>,
        nowMs: Long,
        extraIgnoredPackages: Set<String> = emptySet()
    ): Boolean {
        val candidate = packageName?.trim().orEmpty()
        if (candidate.isEmpty()) return false
        if (candidate == ownPackageName) return false
        if (candidate in ignoredPackages || candidate in extraIgnoredPackages) return false
        if (candidate !in protectedPackages) return false

        val elapsedMs = nowMs - lastLaunchTimeMs
        if (candidate == lastLaunchedPackage && elapsedMs in 0L until debounceWindowMs) {
            return false
        }

        lastLaunchedPackage = candidate
        lastLaunchTimeMs = nowMs
        return true
    }

    @Synchronized
    fun reset() {
        lastLaunchedPackage = null
        lastLaunchTimeMs = Long.MIN_VALUE
    }

    companion object {
        const val DEFAULT_DEBOUNCE_WINDOW_MS = 1_000L

        val DEFAULT_IGNORED_PACKAGES: Set<String> = setOf(
            "android",
            "com.android.systemui",
            "com.miui.home",
            "com.google.android.apps.nexuslauncher",
            "com.android.launcher3",
            "com.google.android.inputmethod.latin",
            "com.miui.securitycenter"
        )
    }
}
