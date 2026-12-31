package com.mathlock.app.platform.permissions

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.mathlock.app.domain.model.PermissionHealthState
import com.mathlock.app.domain.model.PermissionStatus
import com.mathlock.app.platform.accessibility.LockCoordinator

/**
 * Safe, crash-proof system Settings launchers for MathLock permission onboarding
 * and Settings shortcuts. Every launcher falls back to App Details if an OEM or
 * Android build cannot resolve the target screen.
 */
object SystemPermissionIntents {

    private const val MIUI_PERM_EDITOR_ACTION = "miui.intent.action.APP_PERM_EDITOR"
    private const val MIUI_SECURITY_CENTER_PKG = "com.miui.securitycenter"
    private const val MIUI_PERM_EDITOR_ACTIVITY =
        "com.miui.permcenter.permissions.PermissionsEditorActivity"
    private const val MIUI_EXTRA_PKG_NAME = "extra_pkgname"

    fun openAccessibilitySettings(context: Context): Boolean {
        LockCoordinator.allowTemporarySettingsAccess()
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        return startWithFallback(context, intent)
    }

    fun openOverlayPermissionSettings(context: Context): Boolean {
        LockCoordinator.allowTemporarySettingsAccess()
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            packageUri(context)
        )
        return startWithFallback(context, intent)
    }

    fun openBatteryOptimizationSettings(context: Context): Boolean {
        LockCoordinator.allowTemporarySettingsAccess()
        val directRequestIntent = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            packageUri(context)
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (tryStart(context, directRequestIntent)) {
            return true
        }
        val listIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        return startWithFallback(context, listIntent)
    }

    fun openNotificationSettings(context: Context): Boolean {
        LockCoordinator.allowTemporarySettingsAccess()
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = packageUri(context)
            }
        }
        return startWithFallback(context, intent)
    }

    fun openFirstMissingPermission(context: Context, health: PermissionHealthState): Boolean {
        return when {
            health.accessibilityService != PermissionStatus.GRANTED ->
                openAccessibilitySettings(context)
            health.overlayPermission != PermissionStatus.GRANTED ->
                openOverlayPermissionSettings(context)
            health.notificationPermission == PermissionStatus.MISSING ->
                openNotificationSettings(context)
            health.batteryOptimizationExempt != PermissionStatus.GRANTED ->
                openBatteryOptimizationSettings(context)
            else -> false
        }
    }

    fun openHyperOsOtherPermissions(context: Context): Boolean {
        LockCoordinator.allowTemporarySettingsAccess()
        val explicitMiuiIntent = Intent(MIUI_PERM_EDITOR_ACTION).apply {
            component = ComponentName(MIUI_SECURITY_CENTER_PKG, MIUI_PERM_EDITOR_ACTIVITY)
            putExtra(MIUI_EXTRA_PKG_NAME, context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (tryStart(context, explicitMiuiIntent)) {
            return true
        }

        val actionMiuiIntent = Intent(MIUI_PERM_EDITOR_ACTION).apply {
            putExtra(MIUI_EXTRA_PKG_NAME, context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (tryStart(context, actionMiuiIntent)) {
            return true
        }

        return openAppDetailsSettings(context)
    }

    fun openPrivateDnsSettings(
        context: Context,
        allowTemporaryBypass: Boolean = true
    ): Boolean {
        if (allowTemporaryBypass) {
            LockCoordinator.allowTemporarySettingsAccess()
        }
        val wirelessIntent = Intent(Settings.ACTION_WIRELESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (tryStart(context, wirelessIntent)) {
            return true
        }
        val settingsIntent = Intent(Settings.ACTION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (tryStart(context, settingsIntent)) {
            return true
        }
        return openAppDetailsSettings(context)
    }

    fun openAppDetailsSettings(context: Context): Boolean {
        LockCoordinator.allowTemporarySettingsAccess()
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = packageUri(context)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return tryStart(context, intent)
    }

    private fun startWithFallback(context: Context, intent: Intent): Boolean {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (tryStart(context, intent)) {
            return true
        }
        return openAppDetailsSettings(context)
    }

    private fun tryStart(context: Context, intent: Intent): Boolean {
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    private fun packageUri(context: Context): Uri =
        Uri.fromParts("package", context.packageName, null)
}
