package com.mathlock.app.ui.settings

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import com.mathlock.app.BuildConfig
import com.mathlock.app.domain.model.NoNutNeverPolicy
import com.mathlock.app.domain.model.NoNutNeverUnit
import com.mathlock.app.domain.model.PermissionHealthState
import com.mathlock.app.domain.model.PermissionStatus
import com.mathlock.app.domain.model.UserSettings
import com.mathlock.app.platform.permissions.SystemPermissionIntents
import com.mathlock.app.ui.components.InfoSectionCard
import com.mathlock.app.ui.components.RestrictedSettingsHelperBanner
import java.util.Date

private val DURATION_PRESETS = listOf(1, 5, 10, 15, 30, 60)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppDetails: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()
    val settings = uiState.userSettings
    val health = uiState.permissionHealth
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            AccountSyncCard(
                isAuthenticated = uiState.isAuthenticated,
                account = uiState.account,
                onAuthModeChanged = viewModel::onAuthModeChanged,
                onEmailChanged = viewModel::onEmailChanged,
                onPasswordChanged = viewModel::onPasswordChanged,
                onTogglePasswordVisibility = viewModel::onTogglePasswordVisibility,
                onSubmitAuth = viewModel::onSubmitAuth,
                onDismissStatusMessage = viewModel::onDismissStatusMessage,
                onSignOut = viewModel::onSignOut
            )
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Challenge sound effects",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Play a sound after you complete a challenge.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Temporarily unavailable",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = settings.audioMuted,
                        onCheckedChange = viewModel::onAudioMutedChanged
                    )
                }
            }
        }

        item {
            NoNutNeverCard(
                lockedUntilEpochMs = settings.noNutNeverLockedUntilEpochMs,
                onEnableLock = viewModel::onEnableNoNutNeverLock
            )
        }

        item {
            PermissionHealthCard(
                health = health,
                onRefresh = viewModel::refreshPermissions,
                onOpenAccessibilitySettings = onOpenAccessibilitySettings
            )
        }

        item {
            InfoSectionCard(
                title = "Background protection tip",
                body = "Keep Burchatta Blocker set to Unrestricted battery (or No restrictions) and allow background running in your phone's settings so protection stays active. Disable any built-in system app lock for apps already protected by Burchatta Blocker."
            )
        }

        item {
            InfoSectionCard(
                title = "About Burchatta Blocker",
                body = "Burchatta Blocker pauses selected apps until you solve a quick math challenge. " +
                    "When an unlock expires or you reopen a protected app, a new challenge is required.\n" +
                    "Version ${BuildConfig.VERSION_NAME}"
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun NoNutNeverCard(
    lockedUntilEpochMs: Long,
    onEnableLock: (Long) -> Unit
) {
    val context = LocalContext.current
    val nowMs = System.currentTimeMillis()
    val isLocked = NoNutNeverPolicy.isActivelyLocked(lockedUntilEpochMs, nowMs)
    var showLockDialog by remember { mutableStateOf(false) }

    val formattedUntil = remember(lockedUntilEpochMs, context) {
        if (lockedUntilEpochMs > 0L) {
            val date = Date(lockedUntilEpochMs)
            val dateStr = DateFormat.getMediumDateFormat(context).format(date)
            val timeStr = DateFormat.getTimeFormat(context).format(date)
            "$dateStr, $timeStr"
        } else {
            ""
        }
    }
    val remainingText = remember(lockedUntilEpochMs, nowMs) {
        NoNutNeverPolicy.formatRemaining(lockedUntilEpochMs, nowMs)
    }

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
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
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
                    Text(
                        text = "No Nut Never",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Filters adult websites in browsers. Incognito-only browsing stays allowed.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = isLocked,
                    enabled = !isLocked,
                    onCheckedChange = { checked ->
                        if (checked && !isLocked) {
                            showLockDialog = true
                        }
                    }
                )
            }

            if (isLocked) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = "Locked until $formattedUntil ($remainingText)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            HorizontalDivider()

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "If you want to tighten filtering, use this DNS in your phone settings: ${NoNutNeverPolicy.PRIVATE_DNS_HOSTNAME}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    TextButton(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            clipboard?.setPrimaryClip(
                                ClipData.newPlainText("Private DNS", NoNutNeverPolicy.PRIVATE_DNS_HOSTNAME)
                            )
                            Toast.makeText(
                                context,
                                "Copied ${NoNutNeverPolicy.PRIVATE_DNS_HOSTNAME}",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    ) {
                        Text(text = "Copy DNS")
                    }
                    TextButton(
                        onClick = {
                            SystemPermissionIntents.openPrivateDnsSettings(
                                context = context,
                                allowTemporaryBypass = !isLocked
                            )
                        }
                    ) {
                        Text(text = "Open DNS settings")
                    }
                }
            }
        }
    }

    if (showLockDialog) {
        NoNutNeverLockDialog(
            onDismiss = { showLockDialog = false },
            onConfirmLock = { durationMs ->
                showLockDialog = false
                onEnableLock(durationMs)
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun NoNutNeverLockDialog(
    onDismiss: () -> Unit,
    onConfirmLock: (Long) -> Unit
) {
    val context = LocalContext.current
    var selectedUnit by remember { mutableStateOf(NoNutNeverUnit.WEEKS) }
    var selectedValue by remember { mutableIntStateOf(NoNutNeverUnit.WEEKS.defaultValue) }

    val durationMs = NoNutNeverPolicy.durationMsFor(selectedUnit, selectedValue)
    val durationLabel = NoNutNeverPolicy.formatDurationLabel(selectedUnit, selectedValue)
    val previewUntil = remember(durationMs, context) {
        val date = Date(System.currentTimeMillis() + durationMs)
        val dateStr = DateFormat.getMediumDateFormat(context).format(date)
        val timeStr = DateFormat.getTimeFormat(context).format(date)
        "$dateStr, $timeStr"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Lock No Nut Never") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Choose how long to keep adult-site filtering locked (minimum 1 week). " +
                        "Once enabled, it cannot be turned off until the timer expires.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    NoNutNeverUnit.entries.forEachIndexed { index, unit ->
                        SegmentedButton(
                            selected = selectedUnit == unit,
                            onClick = {
                                selectedUnit = unit
                                selectedValue = unit.defaultValue
                            },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = NoNutNeverUnit.entries.size
                            )
                        ) {
                            Text(text = unit.tabLabel)
                        }
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    selectedUnit.quickSelectValues.forEach { preset ->
                        FilterChip(
                            selected = selectedValue == preset,
                            onClick = { selectedValue = preset },
                            label = { Text(text = "$preset${selectedUnit.chipSuffix}") }
                        )
                    }
                }

                Text(
                    text = "Duration: $durationLabel\nLocked until: $previewUntil",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Cancel")
            }
        },
        confirmButton = {
            Button(onClick = { onConfirmLock(durationMs) }) {
                Text(text = "Lock & Enable")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccountSyncCard(
    isAuthenticated: Boolean,
    account: AccountUiState,
    onAuthModeChanged: (AuthMode) -> Unit,
    onEmailChanged: (String) -> Unit,
    onPasswordChanged: (String) -> Unit,
    onTogglePasswordVisibility: () -> Unit,
    onSubmitAuth: () -> Unit,
    onDismissStatusMessage: () -> Unit,
    onSignOut: () -> Unit
) {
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
            Text(
                text = "Account & Cloud Sync",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (isAuthenticated) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = account.currentUserEmail ?: "Signed in",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }

                if (!account.statusMessage.isNullOrBlank()) {
                    AuthFeedbackBanner(
                        message = account.statusMessage,
                        isError = account.isError,
                        onDismiss = onDismissStatusMessage
                    )
                }

                OutlinedButton(
                    onClick = onSignOut,
                    enabled = !account.isSubmitting,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(text = "Sign Out")
                }
            } else {
                Text(
                    text = "Sign in to back up your level & protected apps across reinstalls and unlock custom duration (1–60 min).",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = account.authMode == AuthMode.SIGN_IN,
                        onClick = { onAuthModeChanged(AuthMode.SIGN_IN) },
                        enabled = !account.isSubmitting,
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
                    ) {
                        Text(text = "Sign In")
                    }
                    SegmentedButton(
                        selected = account.authMode == AuthMode.CREATE_ACCOUNT,
                        onClick = { onAuthModeChanged(AuthMode.CREATE_ACCOUNT) },
                        enabled = !account.isSubmitting,
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
                    ) {
                        Text(text = "Create Account")
                    }
                }

                OutlinedTextField(
                    value = account.emailInput,
                    onValueChange = onEmailChanged,
                    label = { Text("Email") },
                    singleLine = true,
                    enabled = !account.isSubmitting,
                    isError = account.emailError != null,
                    supportingText = account.emailError?.let { err -> { Text(text = err) } },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Next
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = account.passwordInput,
                    onValueChange = onPasswordChanged,
                    label = { Text("Password") },
                    singleLine = true,
                    enabled = !account.isSubmitting,
                    isError = account.passwordError != null,
                    supportingText = account.passwordError?.let { err -> { Text(text = err) } },
                    visualTransformation = if (account.passwordVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(
                            onClick = onTogglePasswordVisibility,
                            enabled = !account.isSubmitting
                        ) {
                            Icon(
                                imageVector = if (account.passwordVisible) {
                                    Icons.Default.VisibilityOff
                                } else {
                                    Icons.Default.Visibility
                                },
                                contentDescription = if (account.passwordVisible) {
                                    "Hide password"
                                } else {
                                    "Show password"
                                }
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { if (!account.isSubmitting) onSubmitAuth() }
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                if (!account.statusMessage.isNullOrBlank()) {
                    AuthFeedbackBanner(
                        message = account.statusMessage,
                        isError = account.isError,
                        onDismiss = onDismissStatusMessage
                    )
                }

                Button(
                    onClick = onSubmitAuth,
                    enabled = !account.isSubmitting,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (account.isSubmitting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Text(
                            text = if (account.authMode == AuthMode.SIGN_IN) {
                                "Sign In"
                            } else {
                                "Create Account"
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AuthFeedbackBanner(
    message: String,
    isError: Boolean,
    onDismiss: () -> Unit
) {
    val containerColor = if (isError) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.primaryContainer
    }
    val contentColor = if (isError) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onPrimaryContainer
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = containerColor
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = contentColor,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Dismiss message",
                    tint = contentColor
                )
            }
        }
    }
}

@Composable
private fun PermissionHealthCard(
    health: PermissionHealthState,
    onRefresh: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            activity != null &&
            !ActivityCompat.shouldShowRequestPermissionRationale(
                activity,
                Manifest.permission.POST_NOTIFICATIONS
            )
        ) {
            SystemPermissionIntents.openNotificationSettings(context)
        }
        onRefresh()
    }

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
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Permission & battery health",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                TextButton(onClick = onRefresh) {
                    Text(text = "Refresh")
                }
            }

            if (health.isOnboardingComplete) {
                Text(
                    text = "All permissions granted",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            } else {
                Text(
                    text = health.statusHeadline,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            HorizontalDivider()

            val showRestrictedStep =
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !health.isProtectionActive
            if (showRestrictedStep) {
                RestrictedSettingsHelperBanner(
                    onOpenAppInfo = { SystemPermissionIntents.openAppDetailsSettings(context) }
                )
            }

            PermissionRow(
                label = if (showRestrictedStep) "Step 2: Accessibility" else "Accessibility",
                status = health.accessibilityService,
                onAllowClick = { onOpenAccessibilitySettings() }
            )
            PermissionRow(
                label = "Display over other apps",
                status = health.overlayPermission,
                onAllowClick = { SystemPermissionIntents.openOverlayPermissionSettings(context) }
            )
            PermissionRow(
                label = "Notifications",
                status = health.notificationPermission,
                onAllowClick = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        SystemPermissionIntents.openNotificationSettings(context)
                    }
                }
            )
            PermissionRow(
                label = "Battery (Unrestricted)",
                status = health.batteryOptimizationExempt,
                onAllowClick = { SystemPermissionIntents.openBatteryOptimizationSettings(context) }
            )
        }
    }
}

@Composable
private fun PermissionRow(
    label: String,
    status: PermissionStatus,
    onAllowClick: () -> Unit
) {
    val isMissing = status == PermissionStatus.MISSING
    val containerColor = when (status) {
        PermissionStatus.GRANTED -> MaterialTheme.colorScheme.primaryContainer
        PermissionStatus.MISSING -> MaterialTheme.colorScheme.errorContainer
        PermissionStatus.NOT_CONFIGURED,
        PermissionStatus.NOT_REQUIRED -> MaterialTheme.colorScheme.surfaceVariant
    }
    val contentColor = when (status) {
        PermissionStatus.GRANTED -> MaterialTheme.colorScheme.onPrimaryContainer
        PermissionStatus.MISSING -> MaterialTheme.colorScheme.onErrorContainer
        PermissionStatus.NOT_CONFIGURED,
        PermissionStatus.NOT_REQUIRED -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isMissing) {
                    Modifier.clickable(onClick = onAllowClick)
                } else {
                    Modifier
                }
            )
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Surface(
            shape = MaterialTheme.shapes.small,
            color = containerColor
        ) {
            Text(
                text = if (isMissing) "Allow →" else status.displayLabel,
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }
}
