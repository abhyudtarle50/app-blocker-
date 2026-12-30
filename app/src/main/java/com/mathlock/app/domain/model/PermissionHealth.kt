package com.mathlock.app.domain.model

enum class PermissionStatus(val displayLabel: String) {
    GRANTED("Granted"),
    MISSING("Missing"),
    NOT_CONFIGURED("Not configured"),
    NOT_REQUIRED("Not required")
}

data class PermissionHealthState(
    val accessibilityService: PermissionStatus = PermissionStatus.MISSING,
    val overlayPermission: PermissionStatus = PermissionStatus.MISSING,
    val notificationPermission: PermissionStatus = PermissionStatus.MISSING,
    val batteryOptimizationExempt: PermissionStatus = PermissionStatus.MISSING,
    val checkedAtMs: Long = 0L
) {
    /**
     * Phase 4 monitors foreground launches via `MathLockAccessibilityService` and opens
     * the Challenge screen via an Activity Intent. Protection is only reported active
     * when the Accessibility service is actually enabled in Android Settings.
     */
    val isProtectionActive: Boolean
        get() = accessibilityService == PermissionStatus.GRANTED

    val onboardingStatuses: List<PermissionStatus>
        get() = listOf(
            accessibilityService,
            overlayPermission,
            notificationPermission,
            batteryOptimizationExempt
        )

    val grantedOnboardingCount: Int
        get() = onboardingStatuses.count {
            it == PermissionStatus.GRANTED || it == PermissionStatus.NOT_REQUIRED
        }

    val totalOnboardingCount: Int
        get() = onboardingStatuses.size

    val hasMissingOnboardingPermissions: Boolean
        get() = onboardingStatuses.any {
            it != PermissionStatus.GRANTED && it != PermissionStatus.NOT_REQUIRED
        }

    val isOnboardingComplete: Boolean
        get() = !hasMissingOnboardingPermissions

    val statusHeadline: String
        get() = if (isProtectionActive) {
            "Protection active"
        } else {
            "Protection inactive — required permission missing."
        }

    val statusDetail: String
        get() = if (isProtectionActive) {
            if (batteryOptimizationExempt == PermissionStatus.MISSING) {
                "Accessibility monitoring is enabled. Note: battery optimization is still active — Android may stop background monitoring."
            } else {
                "Accessibility monitoring is enabled and battery optimization is exempted. Normal Android apps can still be force-stopped or uninstalled."
            }
        } else {
            "Accessibility service is ${accessibilityService.displayLabel.lowercase()}. Enable Burchatta Blocker in Accessibility Settings to monitor selected apps."
        }
}
