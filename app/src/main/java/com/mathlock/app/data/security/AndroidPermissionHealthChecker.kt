package com.mathlock.app.data.security

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.core.content.ContextCompat
import com.mathlock.app.domain.model.PermissionHealthState
import com.mathlock.app.domain.model.PermissionStatus
import com.mathlock.app.domain.security.PermissionHealthChecker
import com.mathlock.app.platform.accessibility.MathLockAccessibilityService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Inspects real Android APIs for permission and background-health states,
 * including whether [MathLockAccessibilityService] is enabled in system settings.
 */
class AndroidPermissionHealthChecker(
    context: Context,
    private val clock: () -> Long = { System.currentTimeMillis() }
) : PermissionHealthChecker {

    private val appContext = context.applicationContext

    private val _state = MutableStateFlow(inspectCurrentState())
    override val state: StateFlow<PermissionHealthState> = _state.asStateFlow()

    override fun refresh(): PermissionHealthState {
        val updated = inspectCurrentState()
        _state.value = updated
        return updated
    }

    private fun inspectCurrentState(): PermissionHealthState {
        return PermissionHealthState(
            accessibilityService = checkAccessibilityServiceStatus(),
            overlayPermission = checkOverlayPermission(),
            notificationPermission = checkNotificationPermission(),
            batteryOptimizationExempt = checkBatteryOptimizationExemption(),
            checkedAtMs = clock()
        )
    }

    private fun checkAccessibilityServiceStatus(): PermissionStatus {
        val accessibilityEnabled = runCatching {
            Settings.Secure.getInt(
                appContext.contentResolver,
                Settings.Secure.ACCESSIBILITY_ENABLED,
                0
            ) == 1
        }.getOrDefault(false)
        if (!accessibilityEnabled) {
            return PermissionStatus.MISSING
        }

        val enabledServices = runCatching {
            Settings.Secure.getString(
                appContext.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            )
        }.getOrNull().orEmpty()

        val expectedComponent = ComponentName(
            appContext,
            MathLockAccessibilityService::class.java
        )

        val isListedInSettings = enabledServices
            .split(':')
            .any { entry ->
                val parsed = ComponentName.unflattenFromString(entry)
                parsed != null && parsed == expectedComponent
            }

        if (isListedInSettings) {
            return PermissionStatus.GRANTED
        }

        val accessibilityManager =
            appContext.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        val isListedInManager = runCatching {
            accessibilityManager
                ?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                ?.any { info ->
                    val serviceInfo = info.resolveInfo?.serviceInfo ?: return@any false
                    serviceInfo.packageName == expectedComponent.packageName &&
                        serviceInfo.name == expectedComponent.className
                } == true
        }.getOrDefault(false)

        return if (isListedInManager) PermissionStatus.GRANTED else PermissionStatus.MISSING
    }

    private fun checkOverlayPermission(): PermissionStatus {
        return if (runCatching { Settings.canDrawOverlays(appContext) }.getOrDefault(false)) {
            PermissionStatus.GRANTED
        } else {
            PermissionStatus.MISSING
        }
    }

    private fun checkNotificationPermission(): PermissionStatus {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return PermissionStatus.NOT_REQUIRED
        }
        val granted = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        return if (granted) PermissionStatus.GRANTED else PermissionStatus.MISSING
    }

    private fun checkBatteryOptimizationExemption(): PermissionStatus {
        val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
            ?: return PermissionStatus.MISSING
        val ignoring = runCatching {
            powerManager.isIgnoringBatteryOptimizations(appContext.packageName)
        }.getOrDefault(false)
        return if (ignoring) PermissionStatus.GRANTED else PermissionStatus.MISSING
    }
}
