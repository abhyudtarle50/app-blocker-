package com.mathlock.app.ui.challenge

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathlock.app.domain.math.DifficultyController
import com.mathlock.app.domain.model.AppLockPolicy
import com.mathlock.app.domain.model.UserProgress
import com.mathlock.app.ui.components.InfoSectionCard
import kotlinx.coroutines.delay

@Composable
fun ChallengeScreen(
    viewModel: ChallengeViewModel,
    onGoHome: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()

    when (val state = uiState) {
        ChallengeUiState.Loading -> {
            Box(
                modifier = modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        }

        is ChallengeUiState.Error -> {
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = state.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center
                )
                Button(onClick = viewModel::loadChallenge) {
                    Text(text = "Reload")
                }
            }
        }

        is ChallengeUiState.LockedOut -> {
            LockedOutContent(
                state = state,
                onLockoutExpired = viewModel::loadChallenge,
                onGoHome = onGoHome,
                modifier = modifier
            )
        }

        is ChallengeUiState.Pending -> {
            PendingChallengeContent(
                state = state,
                onInputChanged = viewModel::onAnswerInputChanged,
                onSubmit = viewModel::onSubmitAnswer,
                modifier = modifier
            )
        }

        is ChallengeUiState.Result -> {
            ResultChallengeContent(
                state = state,
                onContinue = viewModel::onContinue,
                modifier = modifier
            )
        }
    }
}

@Composable
private fun PendingChallengeContent(
    state: ChallengeUiState.Pending,
    onInputChanged: (String) -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ProgressHeaderCard(
                level = state.question.difficulty,
                progress = state.progress,
                attemptNumber = state.attemptNumber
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
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = DifficultyController.topicLabel(state.question.difficulty),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                        if (state.attemptNumber != null) {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.tertiaryContainer
                            ) {
                                Text(
                                    text = "Attempt ${state.attemptNumber} of ${AppLockPolicy.MAX_FAILED_ATTEMPTS}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            val mins = state.remainingSeconds / 60
                            val secs = state.remainingSeconds % 60
                            Text(
                                text = "%02d:%02d".format(mins, secs),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Text(
                        text = state.question.expression,
                        fontSize = 32.sp,
                        lineHeight = 40.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = "You have ${AppLockPolicy.MAX_FAILED_ATTEMPTS} attempts to solve this question.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    if (state.inlineFeedback != null) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.errorContainer
                        ) {
                            Text(
                                text = state.inlineFeedback,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }

                    OutlinedTextField(
                        value = state.answerInput,
                        onValueChange = onInputChanged,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Your answer") },
                        placeholder = { Text("Enter a whole number") },
                        singleLine = true,
                        enabled = !state.isSubmitting,
                        isError = state.inputError != null,
                        supportingText = if (state.inputError != null) {
                            { Text(text = state.inputError) }
                        } else {
                            null
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = { if (!state.isSubmitting) onSubmit() }
                        )
                    )

                    Button(
                        onClick = onSubmit,
                        enabled = !state.isSubmitting,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                    ) {
                        Text(
                            text = if (state.isSubmitting) "Submitting..." else "Submit answer"
                        )
                    }
                }
            }
        }

        item {
            InfoSectionCard(
                title = "Focus reminder",
                body = "Solve the challenge before the 2:30 timer runs out to unlock this app."
            )
        }
    }
}

@Composable
private fun ResultChallengeContent(
    state: ChallengeUiState.Result,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor = if (state.wasCorrect) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.tertiaryContainer
    }
    val contentColor = if (state.wasCorrect) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onTertiaryContainer
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ProgressHeaderCard(
                level = state.updatedProgress.currentDifficulty,
                progress = state.updatedProgress
            )
        }

        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = containerColor
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = if (state.wasCorrect) {
                            "Challenge passed (local demo only)"
                        } else {
                            "Incorrect — question consumed"
                        },
                        style = MaterialTheme.typography.titleLarge,
                        color = contentColor
                    )

                    Text(
                        text = "Completed question (Level ${state.questionDifficulty}): ${state.expression}",
                        style = MaterialTheme.typography.titleMedium,
                        color = contentColor
                    )

                    Text(
                        text = if (state.wasCorrect) {
                            "Recorded as correct. No external app was unlocked because app monitoring is not implemented in Phase 2."
                        } else {
                            "This question cannot be attempted again. Under the current policy, an incorrect answer resets your streak and moves the next question up one level (capped at Level 6)."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = contentColor
                    )

                    if (state.alreadyConsumedMessage != null) {
                        Text(
                            text = state.alreadyConsumedMessage,
                            style = MaterialTheme.typography.labelMedium,
                            color = contentColor
                        )
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    Text(
                        text = "Next question difficulty: Level ${state.nextDifficulty} / ${DifficultyController.MAX_LEVEL}",
                        style = MaterialTheme.typography.titleMedium,
                        color = contentColor
                    )

                    Button(
                        onClick = onContinue,
                        enabled = !state.isLoadingNext,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                    ) {
                        Text(
                            text = if (state.isLoadingNext) "Loading next..." else "Continue"
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LockedOutContent(
    state: ChallengeUiState.LockedOut,
    onLockoutExpired: () -> Unit,
    onGoHome: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    var remainingMs by remember(state.lockedUntilEpochMs) {
        mutableLongStateOf((state.lockedUntilEpochMs - System.currentTimeMillis()).coerceAtLeast(0L))
    }

    LaunchedEffect(state.lockedUntilEpochMs) {
        while (remainingMs > 0L) {
            delay(1_000L)
            remainingMs = (state.lockedUntilEpochMs - System.currentTimeMillis()).coerceAtLeast(0L)
        }
        onLockoutExpired()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.errorContainer
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Too many wrong attempts. This app is locked for 6 hours.",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    textAlign = TextAlign.Center
                )
                val totalMinutes = (remainingMs / 60_000L).coerceAtLeast(0L)
                val hours = totalMinutes / 60L
                val minutes = totalMinutes % 60L
                Text(
                    text = "Locked for ${hours}h ${minutes}m",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = AppLockPolicy.formatCountdown(remainingMs),
                    fontSize = 40.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
        }
        if (onGoHome != null) {
            OutlinedButton(
                onClick = onGoHome,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(text = "Done / Exit")
            }
        }
    }
}

@Composable
private fun ProgressHeaderCard(
    level: Int,
    progress: UserProgress,
    attemptNumber: Int? = null
) {
    val isMaxLevel = level >= DifficultyController.MAX_LEVEL
    val target = DifficultyController.CORRECT_STREAK_FOR_PROMOTION
    val progressFraction = if (isMaxLevel) {
        1f
    } else {
        (progress.correctStreak.toFloat() / target.toFloat()).coerceIn(0f, 1f)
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
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Level $level / ${DifficultyController.MAX_LEVEL}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (isMaxLevel) {
                            "Mastery: ${progress.totalCorrect} solved"
                        } else {
                            "Progress: ${progress.correctStreak} / $target solved"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (attemptNumber != null) {
                    val attemptsLeft = (
                        AppLockPolicy.MAX_FAILED_ATTEMPTS - (attemptNumber - 1)
                        ).coerceIn(1, AppLockPolicy.MAX_FAILED_ATTEMPTS)
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "$attemptsLeft left",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Attempts",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "${progress.totalCorrect}",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Solved",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            LinearProgressIndicator(
                progress = { progressFraction },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
