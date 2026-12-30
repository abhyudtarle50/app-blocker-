package com.mathlock.app.ui.onboarding

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mathlock.app.domain.model.PermissionHealthState
import com.mathlock.app.domain.model.PermissionStatus
import com.mathlock.app.platform.permissions.SystemPermissionIntents
import com.mathlock.app.ui.components.RestrictedSettingsHelperBanner

@Composable
fun PermissionSetupDialog(
    permissionHealth: PermissionHealthState,
    onRefreshPermissions: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        onRefreshPermissions()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Required Permissions",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Enable these permissions so MathLock can pause protected apps reliably.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                val showRestrictedStep =
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        !permissionHealth.isProtectionActive
                if (showRestrictedStep) {
                    RestrictedSettingsHelperBanner(
                        onOpenAppInfo = { SystemPermissionIntents.openAppDetailsSettings(context) }
                    )
                }

                PermissionDialogRow(
                    label = if (showRestrictedStep) "Step 2: Accessibility" else "Accessibility Service",
                    status = permissionHealth.accessibilityService,
                    actionLabel = "Open",
                    onAction = { SystemPermissionIntents.openAccessibilitySettings(context) }
                )
                HorizontalDivider()
                PermissionDialogRow(
                    label = "Display over other apps",
                    status = permissionHealth.overlayPermission,
                    actionLabel = "Open",
                    onAction = { SystemPermissionIntents.openOverlayPermissionSettings(context) }
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    permissionHealth.notificationPermission == PermissionStatus.MISSING
                ) {
                    HorizontalDivider()
                    PermissionDialogRow(
                        label = "Notifications",
                        status = permissionHealth.notificationPermission,
                        actionLabel = "Allow",
                        onAction = {
                            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    )
                }
                HorizontalDivider()
                PermissionDialogRow(
                    label = "Battery optimization (Unrestricted)",
                    status = permissionHealth.batteryOptimizationExempt,
                    actionLabel = "Open",
                    onAction = { SystemPermissionIntents.openBatteryOptimizationSettings(context) }
                )
                HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Background autostart",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = "If your device provides this setting",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = { SystemPermissionIntents.openHyperOsOtherPermissions(context) }
                    ) {
                        Text(text = "Open")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = if (permissionHealth.isOnboardingComplete) "Done" else "Later")
            }
        }
    )
}

@Composable
private fun PermissionDialogRow(
    label: String,
    status: PermissionStatus,
    actionLabel: String,
    onAction: () -> Unit
) {
    val isGranted = status == PermissionStatus.GRANTED
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium
            )
            Surface(
                shape = MaterialTheme.shapes.small,
                color = if (isGranted) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.tertiaryContainer
                }
            ) {
                Text(
                    text = status.displayLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isGranted) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onTertiaryContainer
                    },
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
        OutlinedButton(
            onClick = onAction,
            enabled = !isGranted
        ) {
            Text(text = if (isGranted) "Enabled" else actionLabel)
        }
    }
}
