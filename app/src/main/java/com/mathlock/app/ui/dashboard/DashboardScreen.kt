package com.mathlock.app.ui.dashboard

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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mathlock.app.domain.math.DifficultyController
import com.mathlock.app.navigation.MathLockDestination
import com.mathlock.app.ui.components.InfoSectionCard
import com.mathlock.app.ui.components.ProtectionStatusBanner

@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenSignIn: () -> Unit,
    onNavigate: (MathLockDestination) -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()
    val permissionHealth = uiState.permissionHealth

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            if (permissionHealth.isOnboardingComplete) {
                ProtectionStatusBanner(
                    healthState = permissionHealth,
                    onActionClick = null
                )
            } else {
                val missingCount =
                    (permissionHealth.totalOnboardingCount - permissionHealth.grantedOnboardingCount)
                        .coerceAtLeast(1)
                val title = if (missingCount == 1) {
                    "1 permission needed"
                } else {
                    "$missingCount permissions needed"
                }
                InfoSectionCard(
                    title = title,
                    body = "Enable all required permissions so protection cannot be bypassed.",
                    badge = "Allow now",
                    onClick = { onNavigate(MathLockDestination.Settings) }
                )
            }
        }

        if (!uiState.isAuthenticated) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    shape = MaterialTheme.shapes.large
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Your Dashboard",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Sign in to track your level, protect apps, and back up your progress.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = onOpenSignIn,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(text = "Sign In / Create Account")
                        }
                    }
                }
            }
        } else {
            val isMaxLevel = uiState.currentLevel >= DifficultyController.MAX_LEVEL
            val target = DifficultyController.CORRECT_STREAK_FOR_PROMOTION
            val fraction = if (isMaxLevel) {
                1f
            } else {
                (uiState.levelSolvedCount.toFloat() / target.toFloat()).coerceIn(0f, 1f)
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MetricSummaryCard(
                        label = "Protected apps",
                        value = "${uiState.protectedAppCount}",
                        modifier = Modifier.weight(1f)
                    )
                    MetricSummaryCard(
                        label = "Difficulty level",
                        value = "Level ${uiState.currentLevel} / ${DifficultyController.MAX_LEVEL}",
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    shape = MaterialTheme.shapes.large
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (isMaxLevel) {
                                "Mastery: ${uiState.totalSolvedCount} solved"
                            } else {
                                "Progress: ${uiState.levelSolvedCount} / $target solved"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        LinearProgressIndicator(
                            progress = { fraction },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            item {
                val mathPart = "Math Unlock: ${uiState.protectedAppCount}"
                val permanentPart = "Permanent Blocked: ${uiState.permanentBlockedAppCount}"
                InfoSectionCard(
                    title = "Protected apps",
                    body = "$mathPart · $permanentPart. Tap to manage your apps.",
                    onClick = { onNavigate(MathLockDestination.ProtectedApps) }
                )
            }
        }
    }
}

@Composable
private fun MetricSummaryCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        shape = MaterialTheme.shapes.large
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
