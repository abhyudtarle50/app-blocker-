package com.mathlock.app.ui.appselection

import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mathlock.app.domain.model.InstalledApp
import com.mathlock.app.domain.model.PermanentBlockPolicy
import com.mathlock.app.domain.model.PermanentBlockPreset
import com.mathlock.app.domain.model.PermanentBlockUnit
import com.mathlock.app.domain.model.PermissionHealthState
import com.mathlock.app.domain.model.PermissionStatus
import com.mathlock.app.domain.model.UserSettings
import com.mathlock.app.platform.permissions.SystemPermissionIntents
import com.mathlock.app.ui.components.InfoSectionCard
import com.mathlock.app.ui.components.ProtectionStatusBanner
import java.util.Date

private val UNLOCK_DURATION_PRESETS = listOf(1, 5, 10, 15, 30, 60)

/**
 * Single-dialog state machine ensuring at most ONE dialog is visible at a time
 * and multi-step transitions (duration picker -> irreversible confirmation) never overlap.
 */
private sealed interface ActiveAppDialog {
    data object PermissionsRequired : ActiveAppDialog
    data object SignInRequired : ActiveAppDialog
    data class UnlockDurationPicker(val app: InstalledApp) : ActiveAppDialog
    data class PermanentBlockDurationPicker(
        val app: InstalledApp,
        val isSwitchingFromMath: Boolean
    ) : ActiveAppDialog
    data class PermanentBlockConfirm(
        val app: InstalledApp,
        val preset: PermanentBlockPreset,
        val isSwitchingFromMath: Boolean
    ) : ActiveAppDialog
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ProtectedAppsScreen(
    viewModel: ProtectedAppsViewModel,
    permissionHealth: PermissionHealthState,
    isAuthenticated: Boolean = true,
    onOpenAccessibilitySettings: () -> Unit,
    onRefreshPermissions: () -> PermissionHealthState = { permissionHealth },
    onOpenSettingsTab: () -> Unit = {},
    onRequireSignIn: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()
    val filteredApps = uiState.filteredApps
    var activeDialog by remember { mutableStateOf<ActiveAppDialog?>(null) }
    val context = LocalContext.current

    when (val dialog = activeDialog) {
        ActiveAppDialog.PermissionsRequired -> {
            PermissionsRequiredDialog(
                permissionHealth = permissionHealth,
                onOpenSettings = {
                    activeDialog = null
                    val launched = SystemPermissionIntents.openFirstMissingPermission(
                        context = context,
                        health = permissionHealth
                    )
                    if (!launched) {
                        onOpenSettingsTab()
                    }
                },
                onDismiss = { activeDialog = null }
            )
        }

        ActiveAppDialog.SignInRequired -> {
            AlertDialog(
                onDismissRequest = { activeDialog = null },
                title = { Text("Sign in required") },
                text = { Text("Sign in to protect apps and save your progress.") },
                confirmButton = {
                    Button(
                        onClick = {
                            activeDialog = null
                            onRequireSignIn()
                        }
                    ) {
                        Text("Sign In")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { activeDialog = null }) {
                        Text("Cancel")
                    }
                }
            )
        }

        is ActiveAppDialog.UnlockDurationPicker -> {
            UnlockDurationPickerDialog(
                app = dialog.app,
                onConfirm = { minutes ->
                    activeDialog = null
                    viewModel.onToggleProtected(
                        app = dialog.app,
                        isProtected = true,
                        unlockDurationMinutes = minutes
                    )
                },
                onDismiss = { activeDialog = null }
            )
        }

        is ActiveAppDialog.PermanentBlockDurationPicker -> {
            PermanentBlockDurationPickerDialog(
                app = dialog.app,
                onContinue = { preset ->
                    // Dismiss Popup 1 first, then immediately open Popup 2 (Irreversible Confirmation).
                    activeDialog = ActiveAppDialog.PermanentBlockConfirm(
                        app = dialog.app,
                        preset = preset,
                        isSwitchingFromMath = dialog.isSwitchingFromMath
                    )
                },
                onDismiss = { activeDialog = null }
            )
        }

        is ActiveAppDialog.PermanentBlockConfirm -> {
            val title = if (dialog.isSwitchingFromMath) {
                "Switch to Permanent Block?"
            } else {
                "Lock permanently for ${dialog.preset.label}?"
            }
            val message = if (dialog.isSwitchingFromMath) {
                "Math Challenge for ${dialog.app.displayName} will be turned off, as both modes cannot work at the same time. " +
                    "Once locked for ${dialog.preset.label}, you cannot turn it off until the timer ends—signed in or signed out."
            } else {
                "Are you sure? Once ${dialog.app.displayName} is locked for ${dialog.preset.label}, " +
                    "you cannot turn it off until the timer ends—whether you are signed in or signed out."
            }

            AlertDialog(
                onDismissRequest = { activeDialog = null },
                title = { Text(title) },
                text = { Text(message) },
                confirmButton = {
                    Button(
                        onClick = {
                            activeDialog = null
                            viewModel.onSetPermanentBlock(dialog.app, dialog.preset.durationMs)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        )
                    ) {
                        Text("Lock Permanently")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { activeDialog = null }) {
                        Text("Cancel")
                    }
                }
            )
        }

        null -> Unit
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            if (!permissionHealth.hasMissingOnboardingPermissions) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(Color(0xFF22C55E), CircleShape)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Protection active",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                ProtectionStatusBanner(
                    healthState = permissionHealth,
                    onActionClick = onOpenAccessibilitySettings,
                    actionLabel = "Open Accessibility"
                )
            }
        }

        item {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = uiState.activeSection == ProtectionSection.MATH_PROTECTED,
                    onClick = { viewModel.onSectionChanged(ProtectionSection.MATH_PROTECTED) },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
                ) {
                    Text(text = "Math Unlock (${uiState.protectedCount})")
                }
                SegmentedButton(
                    selected = uiState.activeSection == ProtectionSection.PERMANENT_BLOCK,
                    onClick = { viewModel.onSectionChanged(ProtectionSection.PERMANENT_BLOCK) },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
                ) {
                    Text(text = "Permanent Block (${uiState.permanentBlockedCount})")
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedTextField(
                    value = uiState.searchQuery,
                    onValueChange = viewModel::onSearchQueryChanged,
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    label = { Text("Search installed apps") },
                    placeholder = { Text("Search by app name") },
                    trailingIcon = {
                        if (uiState.searchQuery.isNotEmpty()) {
                            TextButton(onClick = { viewModel.onSearchQueryChanged("") }) {
                                Text("Clear")
                            }
                        }
                    }
                )
                IconButton(onClick = viewModel::loadApps) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Refresh apps",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (uiState.errorMessage != null) {
            item {
                InfoSectionCard(
                    title = "Notice",
                    body = uiState.errorMessage ?: ""
                )
            }
        }

        if (uiState.isLoading) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }
        } else if (filteredApps.isEmpty()) {
            item {
                InfoSectionCard(
                    title = "No matching apps found",
                    body = if (uiState.searchQuery.isBlank()) {
                        "No apps found on this device."
                    } else {
                        "Try clearing or shortening your search query."
                    }
                )
            }
        } else {
            items(
                items = filteredApps,
                key = { "${uiState.activeSection.name}_${it.packageName}" }
            ) { app ->
                val now = System.currentTimeMillis()
                val isPermanentlyBlocked = app.isPermanentlyBlocked(now)
                if (uiState.activeSection == ProtectionSection.MATH_PROTECTED) {
                    InstalledAppRow(
                        app = app,
                        isPermanentlyBlocked = isPermanentlyBlocked,
                        onToggle = { checked ->
                            if (isPermanentlyBlocked) return@InstalledAppRow
                            if (checked) {
                                val latestHealth = onRefreshPermissions()
                                if (latestHealth.hasMissingOnboardingPermissions) {
                                    activeDialog = ActiveAppDialog.PermissionsRequired
                                } else if (!isAuthenticated) {
                                    activeDialog = ActiveAppDialog.SignInRequired
                                } else {
                                    activeDialog = ActiveAppDialog.UnlockDurationPicker(app)
                                }
                            } else {
                                viewModel.onToggleProtected(app, false)
                            }
                        }
                    )
                } else {
                    PermanentBlockAppRow(
                        app = app,
                        isPermanentlyBlocked = isPermanentlyBlocked,
                        onToggleOn = {
                            val latestHealth = onRefreshPermissions()
                            if (latestHealth.hasMissingOnboardingPermissions) {
                                activeDialog = ActiveAppDialog.PermissionsRequired
                            } else {
                                activeDialog = ActiveAppDialog.PermanentBlockDurationPicker(
                                    app = app,
                                    isSwitchingFromMath = app.isProtected
                                )
                            }
                        },
                        onLockedSwitchTap = {
                            val remaining = PermanentBlockPolicy.formatRemaining(
                                untilEpochMs = app.permanentBlockedUntilEpochMs,
                                nowEpochMs = System.currentTimeMillis()
                            ).removeSuffix(" left")
                            Toast.makeText(
                                context,
                                "${app.displayName} is locked for $remaining and cannot be turned off.",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun InstalledAppRow(
    app: InstalledApp,
    isPermanentlyBlocked: Boolean,
    onToggle: (Boolean) -> Unit
) {
    val now = System.currentTimeMillis()
    val mathSwitchChecked = app.isProtected && !isPermanentlyBlocked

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
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = app.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp)
                )
                Switch(
                    checked = mathSwitchChecked,
                    enabled = !isPermanentlyBlocked,
                    onCheckedChange = if (isPermanentlyBlocked) null else onToggle
                )
            }

            if (isPermanentlyBlocked) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Text(
                        text = "Blocked · ${PermanentBlockPolicy.formatRemaining(app.permanentBlockedUntilEpochMs, now)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            } else if (mathSwitchChecked) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = "Math · ${app.unlockDurationMinutes}m",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PermanentBlockAppRow(
    app: InstalledApp,
    isPermanentlyBlocked: Boolean,
    onToggleOn: () -> Unit,
    onLockedSwitchTap: () -> Unit
) {
    val now = System.currentTimeMillis()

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
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = app.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp)
                )
                Box(
                    modifier = if (isPermanentlyBlocked) {
                        Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onLockedSwitchTap
                        )
                    } else {
                        Modifier
                    }
                ) {
                    Switch(
                        checked = isPermanentlyBlocked,
                        enabled = !isPermanentlyBlocked,
                        onCheckedChange = if (isPermanentlyBlocked) {
                            null
                        } else {
                            { checked -> if (checked) onToggleOn() }
                        }
                    )
                }
            }

            if (isPermanentlyBlocked) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Text(
                        text = "Blocked · ${PermanentBlockPolicy.formatRemaining(app.permanentBlockedUntilEpochMs, now)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UnlockDurationPickerDialog(
    app: InstalledApp,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedMinutes by remember(app.packageName) {
        mutableIntStateOf(
            UserSettings.clampUnlockDuration(app.unlockDurationMinutes)
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Set unlock duration") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "How long should ${app.displayName} stay unlocked after you solve the challenge?",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = {
                            selectedMinutes = UserSettings.clampUnlockDuration(selectedMinutes - 1)
                        },
                        enabled = selectedMinutes > UserSettings.MIN_UNLOCK_DURATION_MINUTES
                    ) {
                        Text(text = "− 1 min")
                    }
                    Text(
                        text = "$selectedMinutes min",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    OutlinedButton(
                        onClick = {
                            selectedMinutes = UserSettings.clampUnlockDuration(selectedMinutes + 1)
                        },
                        enabled = selectedMinutes < UserSettings.MAX_UNLOCK_DURATION_MINUTES
                    ) {
                        Text(text = "+ 1 min")
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    UNLOCK_DURATION_PRESETS.forEach { preset ->
                        FilterChip(
                            selected = selectedMinutes == preset,
                            onClick = { selectedMinutes = preset },
                            label = { Text("${preset}m") }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(selectedMinutes) }) {
                Text("Enable Math Challenge")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun PermanentBlockDurationPickerDialog(
    app: InstalledApp,
    onContinue: (PermanentBlockPreset) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var selectedUnit by remember(app.packageName) {
        mutableStateOf(PermanentBlockUnit.DAYS)
    }
    var hoursValue by remember(app.packageName) {
        mutableIntStateOf(PermanentBlockUnit.HOURS.defaultValue)
    }
    var daysValue by remember(app.packageName) {
        mutableIntStateOf(PermanentBlockUnit.DAYS.defaultValue)
    }
    var monthsValue by remember(app.packageName) {
        mutableIntStateOf(PermanentBlockUnit.MONTHS.defaultValue)
    }

    val currentValue = when (selectedUnit) {
        PermanentBlockUnit.HOURS -> hoursValue
        PermanentBlockUnit.DAYS -> daysValue
        PermanentBlockUnit.MONTHS -> monthsValue
    }
    val setCurrentValue: (Int) -> Unit = { raw ->
        val clamped = PermanentBlockPolicy.clampUnitValue(selectedUnit, raw)
        when (selectedUnit) {
            PermanentBlockUnit.HOURS -> hoursValue = clamped
            PermanentBlockUnit.DAYS -> daysValue = clamped
            PermanentBlockUnit.MONTHS -> monthsValue = clamped
        }
    }

    val selectedPreset = PermanentBlockPolicy.toPreset(selectedUnit, currentValue)
    val previewText = remember(selectedPreset.durationMs, context) {
        val unlockDate = Date(System.currentTimeMillis() + selectedPreset.durationMs)
        val dateStr = DateFormat.getMediumDateFormat(context).format(unlockDate)
        val timeStr = DateFormat.getTimeFormat(context).format(unlockDate)
        "Locks until $dateStr at $timeStr"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Permanent Block") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Choose how long ${app.displayName} will be permanently blocked (max 6 months).",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    PermanentBlockUnit.entries.forEachIndexed { index, unit ->
                        SegmentedButton(
                            selected = selectedUnit == unit,
                            onClick = { selectedUnit = unit },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = PermanentBlockUnit.entries.size
                            )
                        ) {
                            Text(
                                text = unit.tabLabel,
                                maxLines = 1
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = { setCurrentValue(currentValue - 1) },
                        enabled = currentValue > selectedUnit.minValue
                    ) {
                        Text(text = "−")
                    }
                    Text(
                        text = selectedPreset.label,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    OutlinedButton(
                        onClick = { setCurrentValue(currentValue + 1) },
                        enabled = currentValue < selectedUnit.maxValue
                    ) {
                        Text(text = "+")
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    selectedUnit.quickSelectValues.forEach { presetValue ->
                        FilterChip(
                            selected = currentValue == presetValue,
                            onClick = { setCurrentValue(presetValue) },
                            label = { Text("${presetValue}${selectedUnit.chipSuffix}") }
                        )
                    }
                }

                Text(
                    text = previewText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        confirmButton = {
            Button(onClick = { onContinue(selectedPreset) }) {
                Text("Continue")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun PermissionsRequiredDialog(
    permissionHealth: PermissionHealthState,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val rows = listOf(
        "Accessibility" to permissionHealth.accessibilityService,
        "Display over other apps" to permissionHealth.overlayPermission,
        "Notifications" to permissionHealth.notificationPermission,
        "Battery optimization" to permissionHealth.batteryOptimizationExempt
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Permissions required") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Enable all required permissions (Accessibility, Overlay, Notifications, and Battery optimization) before locking apps so protection cannot be bypassed.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    rows.forEach { (label, status) ->
                        val isGranted = status == PermissionStatus.GRANTED ||
                            status == PermissionStatus.NOT_REQUIRED
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = if (isGranted) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.errorContainer
                                }
                            ) {
                                Text(
                                    text = status.displayLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isGranted) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onErrorContainer
                                    },
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onOpenSettings) {
                Text("Open Settings")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
