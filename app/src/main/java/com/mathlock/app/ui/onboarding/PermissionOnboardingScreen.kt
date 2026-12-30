package com.mathlock.app.ui.onboarding

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.mathlock.app.domain.model.PermissionHealthState
import com.mathlock.app.domain.model.PermissionStatus
import com.mathlock.app.platform.permissions.SystemPermissionIntents

/**
 * Pure session state for deciding whether [PermissionOnboardingScreen] should be shown.
 */
data class OnboardingSessionState(
    val skippedForSession: Boolean = false,
    val manuallyOpened: Boolean = false
) {
    fun shouldShow(
        permissionHealth: PermissionHealthState,
        onboardingCompleted: Boolean = false
    ): Boolean {
        if (manuallyOpened) return true
        if (onboardingCompleted || skippedForSession) return false
        return permissionHealth.hasMissingOnboardingPermissions
    }

    fun onSkip(): OnboardingSessionState = copy(
        skippedForSession = true,
        manuallyOpened = false
    )

    fun onDone(): OnboardingSessionState = copy(
        skippedForSession = true,
        manuallyOpened = false
    )

    fun onReopen(): OnboardingSessionState = copy(
        manuallyOpened = true
    )
}

@Composable
fun PermissionOnboardingScreen(
    permissionHealth: PermissionHealthState,
    hyperOsTipAcknowledged: Boolean,
    onAcknowledgeHyperOsTip: () -> Unit,
    onRefreshPermissions: () -> Unit,
    onDone: () -> Unit,
    onSkipForNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        onRefreshPermissions()
    }

    DisposableEffect(lifecycleOwner, onRefreshPermissions) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onRefreshPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val openNotifications: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            permissionHealth.notificationPermission == PermissionStatus.MISSING
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            SystemPermissionIntents.openAppDetailsSettings(context)
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Set up Burchatta Blocker permissions",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "${permissionHealth.grantedOnboardingCount} of ${permissionHealth.totalOnboardingCount} checks ready. " +
                        "Enable these so Burchatta Blocker can reliably detect protected apps and open maths challenges.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Permission checklist",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        TextButton(onClick = onRefreshPermissions) {
                            Text(text = "Refresh")
                        }
                    }

                    HorizontalDivider()

                    val showRestrictedStep =
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            !permissionHealth.isProtectionActive
                    if (showRestrictedStep) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Surface(
                                        shape = MaterialTheme.shapes.small,
                                        color = MaterialTheme.colorScheme.primary
                                    ) {
                                        Text(
                                            text = "Do this first",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            maxLines = 1,
                                            modifier = Modifier.padding(
                                                horizontal = 6.dp,
                                                vertical = 2.dp
                                            )
                                        )
                                    }
                                    Text(
                                        text = "Step 1: Allow restricted settings",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Text(
                                        text = "On Android 13+, tap Open → scroll to 'Allow restricted settings' and turn it ON. This unlocks Accessibility.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                                OutlinedButton(
                                    onClick = {
                                        SystemPermissionIntents.openAppDetailsSettings(context)
                                    }
                                ) {
                                    Text(text = "Open")
                                }
                            }
                        }

                        HorizontalDivider()
                    }

                    OnboardingPermissionItem(
                        title = if (showRestrictedStep) {
                            "Step 2: Accessibility service"
                        } else {
                            "Accessibility service"
                        },
                        description = "Required to detect when a protected app opens.",
                        status = permissionHealth.accessibilityService,
                        actionLabel = "Open",
                        onActionClick = {
                            SystemPermissionIntents.openAccessibilitySettings(context)
                        }
                    )

                    HorizontalDivider()

                    OnboardingPermissionItem(
                        title = "Display over other apps",
                        description = "Allows Burchatta Blocker to show the challenge screen promptly.",
                        status = permissionHealth.overlayPermission,
                        actionLabel = "Open",
                        onActionClick = {
                            SystemPermissionIntents.openOverlayPermissionSettings(context)
                        }
                    )

                    HorizontalDivider()

                    OnboardingPermissionItem(
                        title = "Notifications (API 33+)",
                        description = "Keeps status and reminder notifications working on Android 13+.",
                        status = permissionHealth.notificationPermission,
                        actionLabel = if (permissionHealth.notificationPermission == PermissionStatus.NOT_REQUIRED) {
                            "App info"
                        } else {
                            "Allow"
                        },
                        onActionClick = openNotifications
                    )

                    HorizontalDivider()

                    OnboardingPermissionItem(
                        title = "Battery optimization (Unrestricted)",
                        description = "Prevents Android from stopping background monitoring.",
                        status = permissionHealth.batteryOptimizationExempt,
                        actionLabel = "Open",
                        onActionClick = {
                            SystemPermissionIntents.openBatteryOptimizationSettings(context)
                        }
                    )
                }
            }
        }

        if (!hyperOsTipAcknowledged) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Background protection tip",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Text(
                            text = "Keep Burchatta Blocker set to Unrestricted battery (or No restrictions) and allow background autostart in your phone's settings if your device provides it.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    SystemPermissionIntents.openHyperOsOtherPermissions(context)
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(text = "Background settings")
                            }
                            OutlinedButton(
                                onClick = {
                                    SystemPermissionIntents.openAppDetailsSettings(context)
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(text = "App info")
                            }
                        }
                        TextButton(
                            onClick = onAcknowledgeHyperOsTip,
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text(text = "I've enabled it")
                        }
                    }
                }
            }
        }

        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val isDoneEnabled = permissionHealth.overlayPermission == PermissionStatus.GRANTED
                Button(
                    onClick = onDone,
                    enabled = isDoneEnabled,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(text = "Done")
                }
                TextButton(
                    onClick = onSkipForNow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(text = "Skip for now")
                }
            }
        }
    }
}

@Composable
private fun OnboardingPermissionItem(
    title: String,
    description: String,
    status: PermissionStatus,
    actionLabel: String,
    onActionClick: () -> Unit
) {
    val containerColor = when (status) {
        PermissionStatus.GRANTED -> MaterialTheme.colorScheme.primaryContainer
        PermissionStatus.MISSING -> MaterialTheme.colorScheme.tertiaryContainer
        PermissionStatus.NOT_CONFIGURED,
        PermissionStatus.NOT_REQUIRED -> MaterialTheme.colorScheme.surfaceVariant
    }
    val contentColor = when (status) {
        PermissionStatus.GRANTED -> MaterialTheme.colorScheme.onPrimaryContainer
        PermissionStatus.MISSING -> MaterialTheme.colorScheme.onTertiaryContainer
        PermissionStatus.NOT_CONFIGURED,
        PermissionStatus.NOT_REQUIRED -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = containerColor
                ) {
                    Text(
                        text = status.displayLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = contentColor,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        val isGranted = status == PermissionStatus.GRANTED
        OutlinedButton(
            onClick = onActionClick,
            enabled = !isGranted
        ) {
            Text(text = if (isGranted) "Enabled" else actionLabel)
        }
    }
}
