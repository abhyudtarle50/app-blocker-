package com.mathlock.app.platform.accessibility

/**
 * Coordinates MathLock challenge state across AccessibilityService and ChallengeActivity.
 *
 * Separates transient UI visibility (`challengeCurrentlyVisible` / `activeChallengePackage`)
 * from the persistent unsolved session (`pendingChallengePackage`) so minimizing
 * `ChallengeActivity` (with `noHistory="true"`) to open a Calculator cannot bypass
 * the challenge bounce-back.
 */
object LockCoordinator {

    @Volatile
    private var activeChallengePackage: String? = null

    @Volatile
    var pendingChallengePackage: String? = null
        private set

    @Volatile
    var pendingChallengeDeadlineEpochMs: Long = 0L
        private set

    @Volatile
    var challengeCurrentlyVisible: Boolean = false

    @Volatile
    private var allowSettingsUntilMs: Long = 0L

    fun startPendingChallenge(packageName: String, deadlineEpochMs: Long = 0L) {
        if (packageName.isNotBlank()) {
            pendingChallengePackage = packageName
            if (deadlineEpochMs > 0L) {
                pendingChallengeDeadlineEpochMs = deadlineEpochMs
            }
        }
    }

    fun updatePendingDeadline(deadlineEpochMs: Long) {
        pendingChallengeDeadlineEpochMs = deadlineEpochMs
    }

    fun clearPendingChallenge() {
        pendingChallengePackage = null
        pendingChallengeDeadlineEpochMs = 0L
    }

    fun hasPendingChallenge(): Boolean = !pendingChallengePackage.isNullOrBlank()

    fun hasActiveChallenge(): Boolean =
        hasPendingChallenge() || !activeChallengePackage.isNullOrBlank()

    fun getActiveChallengePackage(): String? =
        pendingChallengePackage ?: activeChallengePackage

    fun markChallengeStarted(packageName: String) {
        if (packageName.isNotBlank()) {
            activeChallengePackage = packageName
        }
    }

    fun markChallengeCleared() {
        activeChallengePackage = null
    }

    fun allowTemporarySettingsAccess(durationMs: Long = DEFAULT_SETTINGS_BYPASS_MS) {
        allowSettingsUntilMs = System.currentTimeMillis() + durationMs.coerceAtLeast(0L)
    }

    fun clearTemporarySettingsAccess() {
        allowSettingsUntilMs = 0L
    }

    fun isTemporarySettingsAccessAllowed(): Boolean =
        System.currentTimeMillis() < allowSettingsUntilMs

    /**
     * Strict foreground gate run BEFORE inspecting any AccessibilityNodeInfo tree.
     * Immediately rejects null/stale/mismatched events, launchers, SystemUI, IMEs,
     * Burchatta Blocker itself, and any package outside [TamperDetector.TAMPER_PACKAGES].
     */
    fun canInspectForAppInfoTamper(
        eventType: Int,
        eventPackageName: String?,
        activeWindowPackageName: String?,
        shouldGuardAppInfo: Boolean,
        ownPackageName: String? = null,
        launcherPackages: Set<String> = emptySet(),
        imePackages: Set<String> = emptySet()
    ): Boolean {
        if (!shouldGuardAppInfo) return false
        if (isTemporarySettingsAccessAllowed()) return false
        if (eventType != EVENT_TYPE_WINDOW_STATE_CHANGED &&
            eventType != EVENT_TYPE_WINDOW_CONTENT_CHANGED
        ) {
            return false
        }
        if (eventPackageName.isNullOrBlank() || activeWindowPackageName.isNullOrBlank()) {
            return false
        }
        if (activeWindowPackageName != eventPackageName) {
            return false
        }
        if (activeWindowPackageName == ownPackageName ||
            activeWindowPackageName == SYSTEM_UI_PACKAGE ||
            activeWindowPackageName in launcherPackages ||
            activeWindowPackageName in imePackages
        ) {
            return false
        }
        return TamperDetector.isTamperPackage(activeWindowPackageName)
    }

    /**
     * Single-source-of-truth decision for whether to block App Info tampering.
     */
    fun shouldBlockAppInfo(
        eventType: Int,
        eventPackageName: String?,
        activeWindowPackageName: String?,
        shouldGuardAppInfo: Boolean,
        screenTexts: Iterable<String>,
        ownPackageName: String? = null,
        launcherPackages: Set<String> = emptySet(),
        imePackages: Set<String> = emptySet(),
        headerTexts: Iterable<String> = emptyList(),
        isMultiAppList: Boolean = false
    ): Boolean {
        if (!canInspectForAppInfoTamper(
                eventType = eventType,
                eventPackageName = eventPackageName,
                activeWindowPackageName = activeWindowPackageName,
                shouldGuardAppInfo = shouldGuardAppInfo,
                ownPackageName = ownPackageName,
                launcherPackages = launcherPackages,
                imePackages = imePackages
            )
        ) {
            return false
        }
        return TamperDetector.isTamperScreen(
            texts = screenTexts,
            headerTexts = headerTexts,
            isMultiAppList = isMultiAppList
        )
    }

    const val EVENT_TYPE_WINDOW_STATE_CHANGED = 32
    const val EVENT_TYPE_WINDOW_CONTENT_CHANGED = 2048
    const val SYSTEM_UI_PACKAGE = "com.android.systemui"
    const val DEFAULT_SETTINGS_BYPASS_MS = 60_000L
}
