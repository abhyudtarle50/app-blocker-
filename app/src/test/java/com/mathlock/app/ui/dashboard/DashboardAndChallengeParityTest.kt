package com.mathlock.app.ui.dashboard

import com.mathlock.app.domain.audio.AudioCueResult
import com.mathlock.app.domain.audio.DifficultyAudioManager
import com.mathlock.app.domain.challenge.GetOrCreateActiveQuestionUseCase
import com.mathlock.app.domain.challenge.SubmitAnswerUseCase
import com.mathlock.app.domain.math.DifficultyController
import com.mathlock.app.domain.math.MathQuestionGenerator
import com.mathlock.app.domain.model.AnswerSubmissionResult
import com.mathlock.app.domain.model.ChallengeSnapshot
import com.mathlock.app.domain.model.MathQuestion
import com.mathlock.app.domain.model.PermissionHealthState
import com.mathlock.app.domain.model.QuestionStatus
import com.mathlock.app.domain.model.UserProgress
import com.mathlock.app.domain.model.UserSettings
import com.mathlock.app.domain.model.toPrompt
import com.mathlock.app.domain.repository.AuthActionResult
import com.mathlock.app.domain.repository.AuthRepository
import com.mathlock.app.domain.repository.ChallengeRepository
import com.mathlock.app.domain.repository.PreferencesRepository
import com.mathlock.app.domain.repository.ProtectedAppsRepository
import com.mathlock.app.domain.security.PermissionHealthChecker
import com.mathlock.app.ui.challenge.ChallengeUiState
import com.mathlock.app.ui.challenge.ChallengeViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

@OptIn(ExperimentalCoroutinesApi::class)
class DashboardAndChallengeParityTest {

    @Test
    fun dashboardAndChallenge_emitIdenticalLevelAndSolvedCount_acrossSolvesAndCloudRestore() {
        val dispatcher = UnconfinedTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val repo = ReactiveFakeChallengeRepository()
                val protectedAppsRepo = FakeProtectedAppsRepository(count = 3)
                val authRepo = FakeAuthRepository(initiallyAuthenticated = true)
                val healthChecker = FakeHealthChecker()
                val prefsRepo = FakePreferencesRepository()

                val dashboardVm = DashboardViewModel(
                    challengeRepository = repo,
                    protectedAppsRepository = protectedAppsRepo,
                    authRepository = authRepo,
                    permissionHealthChecker = healthChecker
                )
                val challengeVm = ChallengeViewModel(
                    getOrCreateActiveQuestion = GetOrCreateActiveQuestionUseCase(
                        repository = repo,
                        generator = MathQuestionGenerator(Random(101))
                    ),
                    submitAnswerUseCase = SubmitAnswerUseCase(repo),
                    preferencesRepository = prefsRepo,
                    difficultyAudioManager = NoOpAudioManager
                )

                val dashJob = backgroundScope.launch(dispatcher) { dashboardVm.uiState.collect() }

                // 1..9 correct solves keep level at 1 and increment levelSolvedCount 1..9.
                for (solve in 1..9) {
                    val pending = challengeVm.uiState.value as ChallengeUiState.Pending
                    val expectedAnswer = repo.expectedAnswer(pending.question.id)
                    challengeVm.onAnswerInputChanged(expectedAnswer.toString())
                    challengeVm.onSubmitAnswer()

                    val result = challengeVm.uiState.value as ChallengeUiState.Result
                    assertEquals(1, result.updatedProgress.currentDifficulty)
                    assertEquals(solve, result.updatedProgress.correctStreak)
                    assertEquals(1, dashboardVm.uiState.value.currentLevel)
                    assertEquals(solve, dashboardVm.uiState.value.levelSolvedCount)

                    challengeVm.onContinue()
                }

                // Wrong answer leaves both currentLevel and levelSolvedCount untouched (1, 9).
                run {
                    val pending = challengeVm.uiState.value as ChallengeUiState.Pending
                    val wrong = repo.expectedAnswer(pending.question.id) + 1L
                    challengeVm.onAnswerInputChanged(wrong.toString())
                    challengeVm.onSubmitAnswer()

                    val result = challengeVm.uiState.value as ChallengeUiState.Result
                    assertEquals(1, result.updatedProgress.currentDifficulty)
                    assertEquals(9, result.updatedProgress.correctStreak)
                    assertEquals(1, dashboardVm.uiState.value.currentLevel)
                    assertEquals(9, dashboardVm.uiState.value.levelSolvedCount)

                    challengeVm.onContinue()
                }

                // 10th correct solve promotes currentLevel to 2 and resets levelSolvedCount to 0.
                run {
                    val pending = challengeVm.uiState.value as ChallengeUiState.Pending
                    val expectedAnswer = repo.expectedAnswer(pending.question.id)
                    challengeVm.onAnswerInputChanged(expectedAnswer.toString())
                    challengeVm.onSubmitAnswer()

                    val result = challengeVm.uiState.value as ChallengeUiState.Result
                    assertEquals(2, result.updatedProgress.currentDifficulty)
                    assertEquals(0, result.updatedProgress.correctStreak)
                    assertEquals(2, dashboardVm.uiState.value.currentLevel)
                    assertEquals(0, dashboardVm.uiState.value.levelSolvedCount)
                }

                // Cloud restore updates both DashboardViewModel and ChallengeViewModel identically.
                repo.simulateCloudRestore(level = 4, solvedCount = 7)
                challengeVm.loadChallenge()
                assertEquals(4, dashboardVm.uiState.value.currentLevel)
                assertEquals(7, dashboardVm.uiState.value.levelSolvedCount)
                val restoredChallenge = challengeVm.uiState.value as ChallengeUiState.Result
                assertEquals(4, restoredChallenge.updatedProgress.currentDifficulty)
                assertEquals(7, restoredChallenge.updatedProgress.correctStreak)

                // Signing out clears Dashboard account stats so nothing leaks onto guest screen.
                authRepo.setSignedIn(false)
                assertFalse(dashboardVm.uiState.value.isAuthenticated)
                assertEquals(0, dashboardVm.uiState.value.protectedAppCount)
                assertEquals(1, dashboardVm.uiState.value.currentLevel)
                assertEquals(0, dashboardVm.uiState.value.levelSolvedCount)

                dashJob.cancel()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun perAppGenerator_levels1Through6_matchExpectedDifficultyBands() {
        val generator = MathQuestionGenerator(Random(42))

        val l1 = generator.generateForApp(1, "com.app.one", appUnlockCount = 0, entropy = 1L)
        assertEquals(1, l1.difficulty)
        assertTrue(l1.operation in setOf(MathQuestionGenerator.OP_ADD, MathQuestionGenerator.OP_SUB))

        val l2 = generator.generateForApp(2, "com.app.two", appUnlockCount = 0, entropy = 2L)
        assertEquals(2, l2.difficulty)
        assertTrue(l2.operation in setOf(MathQuestionGenerator.OP_MUL, MathQuestionGenerator.OP_DIV))

        val l3 = generator.generateForApp(3, "com.app.three", appUnlockCount = 0, entropy = 3L)
        assertEquals(3, l3.difficulty)
        assertTrue(l3.operation in setOf(MathQuestionGenerator.OP_DIV, MathQuestionGenerator.OP_MUL))

        val l4 = generator.generateForApp(4, "com.app.four", appUnlockCount = 0, entropy = 4L)
        assertEquals(4, l4.difficulty)
        assertTrue(
            l4.operation in setOf(
                MathQuestionGenerator.OP_MIXED_MUL_ADD,
                MathQuestionGenerator.OP_MIXED_MUL_SUB
            )
        )

        val l5 = generator.generateForApp(5, "com.app.five", appUnlockCount = 0, entropy = 5L)
        assertEquals(5, l5.difficulty)
        assertTrue(
            l5.operation in setOf(
                MathQuestionGenerator.OP_POWER,
                MathQuestionGenerator.OP_PERCENTAGE
            )
        )

        val l6 = generator.generateForApp(6, "com.app.six", appUnlockCount = 0, entropy = 6L)
        assertEquals(6, l6.difficulty)
        assertTrue(
            l6.operation in setOf(
                MathQuestionGenerator.OP_MUL,
                MathQuestionGenerator.OP_MULTI_MUL_SUB
            )
        )
    }

    private object NoOpAudioManager : DifficultyAudioManager {
        override fun playCueForCompletedQuestion(
            questionId: String,
            difficulty: Int,
            audioMuted: Boolean
        ): AudioCueResult = AudioCueResult.Muted

        override fun release() {}
    }

    private class FakeHealthChecker : PermissionHealthChecker {
        override val state: StateFlow<PermissionHealthState> =
            MutableStateFlow(PermissionHealthState())
        override fun refresh(): PermissionHealthState = state.value
    }

    private class FakePreferencesRepository : PreferencesRepository {
        private val flow = MutableStateFlow(UserSettings())
        override val settings: Flow<UserSettings> = flow
        override suspend fun getSettings(): UserSettings = flow.value
        override suspend fun setAudioMuted(muted: Boolean) {}
        override suspend fun setUnlockDurationMinutes(minutes: Int) {}
        override suspend fun setHyperOsTipAcknowledged(acknowledged: Boolean) {}
        override suspend fun setOnboardingCompleted(completed: Boolean) {}
        override suspend fun setHasDismissedWelcome(dismissed: Boolean) {}
    }

    private class FakeProtectedAppsRepository(count: Int) : ProtectedAppsRepository {
        private val countFlow = MutableStateFlow(count)
        override fun observeProtectedPackages(): Flow<Set<String>> = MutableStateFlow(emptySet())
        override fun observeProtectedAppCount(): Flow<Int> = countFlow
        override suspend fun getProtectedPackages(): Set<String> = emptySet()
        override suspend fun isPackageProtected(packageName: String): Boolean = false
        override suspend fun setAppProtected(packageName: String, displayName: String, isProtected: Boolean) {}
        override suspend fun getInstalledAppsWithProtectionState() = emptyList<com.mathlock.app.domain.model.InstalledApp>()
    }

    private class FakeAuthRepository(initiallyAuthenticated: Boolean) : AuthRepository {
        private val authFlow = MutableStateFlow(initiallyAuthenticated)
        override val isAuthenticated: Flow<Boolean> = authFlow
        override val currentUserEmail: Flow<String?> = MutableStateFlow("user@mathlock.app")
        override fun currentUserId(): String? = if (authFlow.value) "u-1" else null
        fun setSignedIn(signedIn: Boolean) { authFlow.value = signedIn }
        override suspend fun signUpWithEmail(email: String, password: String) = AuthActionResult.Success()
        override suspend fun signInWithEmail(email: String, password: String) = AuthActionResult.Success()
        override suspend fun signOut() = AuthActionResult.Success()
    }

    private class ReactiveFakeChallengeRepository : ChallengeRepository {
        private val controller = DifficultyController()
        private val progressFlow = MutableStateFlow(controller.initialProgress("p1", 1L))
        private val questions = linkedMapOf<String, MathQuestion>()
        private var latestAnswered: ChallengeSnapshot.LastAnswered? = null

        fun expectedAnswer(id: String): Long = questions.getValue(id).expectedAnswer

        fun simulateCloudRestore(level: Int, solvedCount: Int) {
            progressFlow.value = progressFlow.value.copy(
                currentDifficulty = level,
                correctStreak = solvedCount
            )
            latestAnswered = latestAnswered?.copy(progress = progressFlow.value)
        }

        override suspend fun getOrCreateProgress(): UserProgress = progressFlow.value
        override fun observeProgress(): Flow<UserProgress?> = progressFlow

        override suspend fun getPendingQuestion(): MathQuestion? =
            questions.values.lastOrNull { it.status == QuestionStatus.PENDING }

        override suspend fun getLatestSnapshot(): ChallengeSnapshot? {
            val pending = getPendingQuestion()
            if (pending != null) {
                return ChallengeSnapshot.Pending(pending.toPrompt(), progressFlow.value)
            }
            return latestAnswered
        }

        override suspend fun getRecentFingerprints(limit: Int): Set<String> = emptySet()

        override suspend fun savePendingQuestion(question: MathQuestion): MathQuestion {
            questions[question.id] = question
            return question
        }

        override suspend fun submitAnswer(
            questionId: String,
            submittedAnswer: Long
        ): AnswerSubmissionResult {
            val q = questions.getValue(questionId)
            val wasCorrect = submittedAnswer == q.expectedAnswer
            questions[questionId] = q.copy(status = QuestionStatus.ANSWERED, answeredAt = 2L)
            val prev = progressFlow.value
            val updated = controller.applyResult(prev, wasCorrect, 2L)
            progressFlow.value = updated
            latestAnswered = ChallengeSnapshot.LastAnswered(
                questionId = q.id,
                expression = q.expression,
                questionDifficulty = q.difficulty,
                wasCorrect = wasCorrect,
                progress = updated,
                answeredAt = 2L
            )
            return AnswerSubmissionResult.Submitted(
                questionId = q.id,
                expression = q.expression,
                questionDifficulty = q.difficulty,
                wasCorrect = wasCorrect,
                previousDifficulty = prev.currentDifficulty,
                nextDifficulty = updated.currentDifficulty,
                updatedProgress = updated,
                attemptId = "a-${questions.size}",
                answeredAt = 2L
            )
        }
    }
}
