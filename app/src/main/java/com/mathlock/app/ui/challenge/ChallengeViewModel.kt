package com.mathlock.app.ui.challenge

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.mathlock.app.domain.audio.DifficultyAudioManager
import com.mathlock.app.domain.challenge.GetOrCreateActiveQuestionUseCase
import com.mathlock.app.domain.challenge.SubmitAnswerUseCase
import com.mathlock.app.domain.model.ActiveQuestionPrompt
import com.mathlock.app.domain.model.AnswerSubmissionResult
import com.mathlock.app.domain.model.AppLockPolicy
import com.mathlock.app.domain.model.AppLockStatus
import com.mathlock.app.domain.model.ChallengeSnapshot
import com.mathlock.app.domain.model.UserProgress
import com.mathlock.app.domain.model.UserSettings
import com.mathlock.app.domain.repository.AppLockStateRepository
import com.mathlock.app.domain.repository.CloudSyncRepository
import com.mathlock.app.domain.repository.PreferencesRepository
import com.mathlock.app.platform.accessibility.LockCoordinator
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface ChallengeUiState {
    data object Loading : ChallengeUiState

    data class Pending(
        val question: ActiveQuestionPrompt,
        val progress: UserProgress,
        val answerInput: String = "",
        val inputError: String? = null,
        val isSubmitting: Boolean = false,
        val attemptNumber: Int? = null,
        val remainingSeconds: Int = ChallengeViewModel.CHALLENGE_DURATION_SECONDS,
        val inlineFeedback: String? = null
    ) : ChallengeUiState

    data class LockedOut(
        val targetPackage: String,
        val lockedUntilEpochMs: Long
    ) : ChallengeUiState

    data class Result(
        val questionId: String,
        val expression: String,
        val questionDifficulty: Int,
        val wasCorrect: Boolean,
        val previousDifficulty: Int,
        val nextDifficulty: Int,
        val updatedProgress: UserProgress,
        val alreadyConsumedMessage: String? = null,
        val isLoadingNext: Boolean = false
    ) : ChallengeUiState

    data class Error(val message: String) : ChallengeUiState
}

class ChallengeViewModel(
    private val getOrCreateActiveQuestion: GetOrCreateActiveQuestionUseCase,
    private val submitAnswerUseCase: SubmitAnswerUseCase,
    private val preferencesRepository: PreferencesRepository,
    private val difficultyAudioManager: DifficultyAudioManager,
    private val appLockStateRepository: AppLockStateRepository? = null,
    private val targetPackage: String? = null,
    private val cloudSyncRepository: CloudSyncRepository? = null,
    private val clock: () -> Long = { System.currentTimeMillis() }
) : ViewModel() {

    private val _uiState = MutableStateFlow<ChallengeUiState>(ChallengeUiState.Loading)
    val uiState: StateFlow<ChallengeUiState> = _uiState.asStateFlow()

    private val _unlockedTargetPackage = MutableStateFlow<String?>(null)
    val unlockedTargetPackage: StateFlow<String?> = _unlockedTargetPackage.asStateFlow()

    private val _unlockedUntilEpochMs = MutableStateFlow(0L)
    val unlockedUntilEpochMs: StateFlow<Long> = _unlockedUntilEpochMs.asStateFlow()

    private val _challengeTimedOut = MutableStateFlow(false)
    val challengeTimedOut: StateFlow<Boolean> = _challengeTimedOut.asStateFlow()

    private var timerJob: Job? = null
    private var activeDeadlineEpochMs: Long = 0L
    private var submissionInFlight = false
    private var nextLoadInFlight = false

    init {
        loadChallenge()
    }

    fun loadChallenge() {
        timerJob?.cancel()
        _challengeTimedOut.value = false
        viewModelScope.launch {
            _uiState.value = ChallengeUiState.Loading
            val pkg = targetPackage
            val lockRepo = appLockStateRepository
            var attemptNumber: Int? = null
            var appUnlockCount = 0
            if (pkg != null && lockRepo != null) {
                when (val status = runCatching { lockRepo.getStatus(pkg) }.getOrNull()) {
                    is AppLockStatus.LockedOut -> {
                        LockCoordinator.clearPendingChallenge()
                        _uiState.value = ChallengeUiState.LockedOut(
                            targetPackage = pkg,
                            lockedUntilEpochMs = status.lockedUntilEpochMs
                        )
                        return@launch
                    }
                    is AppLockStatus.ChallengeRequired -> {
                        attemptNumber = status.currentAttemptNumber
                        appUnlockCount = status.appUnlockCount
                    }
                    else -> Unit
                }
            }
            runCatching { getOrCreateActiveQuestion.loadCurrentForPackage(pkg, appUnlockCount) }
                .onSuccess { snapshot ->
                    val nextState = snapshot.toUiState(attemptNumber = attemptNumber)
                    if (nextState is ChallengeUiState.Pending) {
                        val now = clock()
                        val deadline = resolveOrCreateDeadline(pkg, now)
                        activeDeadlineEpochMs = deadline
                        val initialRemaining = remainingSecondsUntil(deadline, now)
                        _uiState.value = nextState.copy(remainingSeconds = initialRemaining)
                        if (!pkg.isNullOrBlank()) {
                            startChallengeTimer(pkg, initialRemaining)
                        }
                    } else {
                        _uiState.value = nextState
                    }
                }
                .onFailure {
                    _uiState.value = ChallengeUiState.Error(
                        "Could not load the math challenge. Please try again."
                    )
                }
        }
    }

    private suspend fun resolveOrCreateDeadline(pkg: String?, now: Long): Long {
        if (pkg.isNullOrBlank()) {
            return now + CHALLENGE_DURATION_MS
        }
        val saved = preferencesRepository.getChallengeDeadlineEpochMs(pkg)
        if (saved > now) {
            LockCoordinator.updatePendingDeadline(saved)
            return saved
        }
        val freshDeadline = now + CHALLENGE_DURATION_MS
        preferencesRepository.setChallengeDeadlineEpochMs(pkg, freshDeadline)
        LockCoordinator.updatePendingDeadline(freshDeadline)
        return freshDeadline
    }

    private fun remainingSecondsUntil(deadlineEpochMs: Long, nowEpochMs: Long): Int {
        val remainingMs = (deadlineEpochMs - nowEpochMs).coerceAtLeast(0L)
        return ((remainingMs + 999L) / 1000L).toInt().coerceIn(0, CHALLENGE_DURATION_SECONDS)
    }

    private fun startChallengeTimer(pkg: String?, initialRemainingSeconds: Int) {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            var remaining = initialRemainingSeconds
            while (remaining > 0) {
                delay(1_000L)
                remaining--
                val current = _uiState.value
                if (current is ChallengeUiState.Pending) {
                    _uiState.value = current.copy(remainingSeconds = remaining)
                } else {
                    return@launch
                }
            }
            // Timer expired without a correct answer: clear the deadline and pending session
            // so Calculator is released, while keeping the PENDING question in Room.
            LockCoordinator.clearPendingChallenge()
            if (!pkg.isNullOrBlank()) {
                preferencesRepository.clearChallengeDeadline(pkg)
            }
            _challengeTimedOut.value = true
        }
    }

    fun onAnswerInputChanged(value: String) {
        _uiState.update { current ->
            if (current is ChallengeUiState.Pending && !current.isSubmitting) {
                current.copy(
                    answerInput = value,
                    inputError = null,
                    inlineFeedback = null
                )
            } else {
                current
            }
        }
    }

    fun onSubmitAnswer() {
        val current = _uiState.value as? ChallengeUiState.Pending ?: return
        if (submissionInFlight || current.isSubmitting) return

        submissionInFlight = true
        _uiState.value = current.copy(isSubmitting = true, inputError = null)

        viewModelScope.launch {
            try {
                when (val result = submitAnswerUseCase(current.question.id, current.answerInput)) {
                    is AnswerSubmissionResult.InvalidInput -> {
                        _uiState.update { state ->
                            if (state is ChallengeUiState.Pending && state.question.id == current.question.id) {
                                state.copy(isSubmitting = false, inputError = result.message)
                            } else {
                                state
                            }
                        }
                    }

                    is AnswerSubmissionResult.Submitted -> {
                        // Trigger audio at most once AFTER Room commits, using the completed
                        // question's difficulty and respecting DataStore audioMuted.
                        val settings = runCatching { preferencesRepository.getSettings() }.getOrNull()
                        runCatching {
                            if (settings != null) {
                                difficultyAudioManager.playCueForCompletedQuestion(
                                    questionId = result.questionId,
                                    difficulty = result.questionDifficulty,
                                    audioMuted = settings.audioMuted
                                )
                            }
                        }

                        cloudSyncRepository?.scheduleProgressPush()

                        val pkg = targetPackage
                        val lockRepo = appLockStateRepository
                        if (pkg != null && lockRepo != null) {
                            if (result.wasCorrect) {
                                timerJob?.cancel()
                                preferencesRepository.clearChallengeDeadline(pkg)
                                val duration = runCatching {
                                    preferencesRepository.getAppUnlockDurationMinutes(pkg)
                                }.getOrDefault(
                                    settings?.unlockDurationMinutes
                                        ?: UserSettings.DEFAULT_UNLOCK_DURATION_MINUTES
                                )
                                val allowed = lockRepo.recordSuccess(pkg, duration)
                                _unlockedUntilEpochMs.value = allowed.unlockedUntilEpochMs
                                _unlockedTargetPackage.value = pkg
                                return@launch
                            } else {
                                when (val lockStatus = lockRepo.recordFailure(pkg)) {
                                    is AppLockStatus.LockedOut -> {
                                        timerJob?.cancel()
                                        preferencesRepository.clearChallengeDeadline(pkg)
                                        LockCoordinator.clearPendingChallenge()
                                        _uiState.value = ChallengeUiState.LockedOut(
                                            targetPackage = pkg,
                                            lockedUntilEpochMs = lockStatus.lockedUntilEpochMs
                                        )
                                        return@launch
                                    }
                                    is AppLockStatus.ChallengeRequired -> {
                                        val next = getOrCreateActiveQuestion.createNextQuestion(
                                            targetPackageName = pkg,
                                            appUnlockCount = lockStatus.appUnlockCount
                                        )
                                        val deadline = activeDeadlineEpochMs.takeIf { it > clock() }
                                            ?: resolveOrCreateDeadline(pkg, clock())
                                        val remaining = remainingSecondsUntil(deadline, clock())
                                        val attemptsLeft = (
                                            AppLockPolicy.MAX_FAILED_ATTEMPTS -
                                                lockStatus.failedAttemptsInSession
                                            ).coerceAtLeast(1)
                                        val attemptWord = if (attemptsLeft == 1) "attempt" else "attempts"
                                        _uiState.value = next.toUiState(
                                            attemptNumber = lockStatus.currentAttemptNumber,
                                            remainingSeconds = remaining,
                                            inlineFeedback = "Wrong answer. $attemptsLeft $attemptWord left."
                                        )
                                        startChallengeTimer(pkg, remaining)
                                        return@launch
                                    }
                                    else -> Unit
                                }
                            }
                        }

                        _uiState.value = ChallengeUiState.Result(
                            questionId = result.questionId,
                            expression = result.expression,
                            questionDifficulty = result.questionDifficulty,
                            wasCorrect = result.wasCorrect,
                            previousDifficulty = result.previousDifficulty,
                            nextDifficulty = result.nextDifficulty,
                            updatedProgress = result.updatedProgress
                        )
                    }

                    is AnswerSubmissionResult.AlreadyAnswered -> {
                        refreshSnapshot(
                            alreadyConsumedMessage = "This question was already submitted and cannot be attempted again."
                        )
                    }

                    is AnswerSubmissionResult.QuestionNotFound -> {
                        refreshSnapshot()
                    }
                }
            } catch (_: Exception) {
                _uiState.update { state ->
                    if (state is ChallengeUiState.Pending && state.question.id == current.question.id) {
                        state.copy(
                            isSubmitting = false,
                            inputError = "Could not save your submission. Please try again."
                        )
                    } else {
                        state
                    }
                }
            } finally {
                submissionInFlight = false
            }
        }
    }

    fun onContinue() {
        val current = _uiState.value as? ChallengeUiState.Result ?: return
        if (nextLoadInFlight || current.isLoadingNext) return

        nextLoadInFlight = true
        _uiState.value = current.copy(isLoadingNext = true)

        viewModelScope.launch {
            try {
                val next = getOrCreateActiveQuestion.createNextQuestion()
                _uiState.value = next.toUiState()
            } catch (_: Exception) {
                _uiState.value = ChallengeUiState.Error(
                    "Could not create the next question. Please try again."
                )
            } finally {
                nextLoadInFlight = false
            }
        }
    }

    private suspend fun refreshSnapshot(alreadyConsumedMessage: String? = null) {
        val snapshot = getOrCreateActiveQuestion.loadCurrent()
        _uiState.value = snapshot.toUiState(alreadyConsumedMessage = alreadyConsumedMessage)
    }

    private fun ChallengeSnapshot.toUiState(
        alreadyConsumedMessage: String? = null,
        attemptNumber: Int? = null,
        remainingSeconds: Int = CHALLENGE_DURATION_SECONDS,
        inlineFeedback: String? = null
    ): ChallengeUiState = when (this) {
        is ChallengeSnapshot.Pending -> ChallengeUiState.Pending(
            question = question,
            progress = progress,
            attemptNumber = attemptNumber,
            remainingSeconds = remainingSeconds,
            inlineFeedback = inlineFeedback
        )

        is ChallengeSnapshot.LastAnswered -> ChallengeUiState.Result(
            questionId = questionId,
            expression = expression,
            questionDifficulty = questionDifficulty,
            wasCorrect = wasCorrect,
            previousDifficulty = questionDifficulty,
            nextDifficulty = progress.currentDifficulty,
            updatedProgress = progress,
            alreadyConsumedMessage = alreadyConsumedMessage
        )
    }

    override fun onCleared() {
        timerJob?.cancel()
        super.onCleared()
    }

    companion object {
        const val CHALLENGE_DURATION_SECONDS = 150
        const val CHALLENGE_DURATION_MS = CHALLENGE_DURATION_SECONDS * 1000L
    }

    class Factory(
        private val getOrCreateActiveQuestion: GetOrCreateActiveQuestionUseCase,
        private val submitAnswerUseCase: SubmitAnswerUseCase,
        private val preferencesRepository: PreferencesRepository,
        private val difficultyAudioManager: DifficultyAudioManager,
        private val appLockStateRepository: AppLockStateRepository? = null,
        private val targetPackage: String? = null,
        private val cloudSyncRepository: CloudSyncRepository? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(ChallengeViewModel::class.java)) {
                return ChallengeViewModel(
                    getOrCreateActiveQuestion = getOrCreateActiveQuestion,
                    submitAnswerUseCase = submitAnswerUseCase,
                    preferencesRepository = preferencesRepository,
                    difficultyAudioManager = difficultyAudioManager,
                    appLockStateRepository = appLockStateRepository,
                    targetPackage = targetPackage,
                    cloudSyncRepository = cloudSyncRepository
                ) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
