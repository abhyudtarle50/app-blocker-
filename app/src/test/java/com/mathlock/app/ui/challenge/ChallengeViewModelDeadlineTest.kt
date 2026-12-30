package com.mathlock.app.ui.challenge

import androidx.lifecycle.ViewModelStore
import com.mathlock.app.domain.audio.AudioCueResult
import com.mathlock.app.domain.audio.DifficultyAudioManager
import com.mathlock.app.domain.challenge.GetOrCreateActiveQuestionUseCase
import com.mathlock.app.domain.challenge.SubmitAnswerUseCase
import com.mathlock.app.domain.math.DifficultyController
import com.mathlock.app.domain.math.MathQuestionGenerator
import com.mathlock.app.domain.model.AnswerSubmissionResult
import com.mathlock.app.domain.model.AppLockStatus
import com.mathlock.app.domain.model.ChallengeSnapshot
import com.mathlock.app.domain.model.MathQuestion
import com.mathlock.app.domain.model.QuestionStatus
import com.mathlock.app.domain.model.UserProgress
import com.mathlock.app.domain.model.UserSettings
import com.mathlock.app.domain.repository.AppLockStateRepository
import com.mathlock.app.domain.repository.ChallengeRepository
import com.mathlock.app.domain.repository.PreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChallengeViewModelDeadlineTest {

    @Test
    fun reopeningBeforeDeadline_resumesRemainingSecondsAndSameQuestion() {
        val dispatcher = UnconfinedTestDispatcher()
        Dispatchers.setMain(dispatcher)
        val store = ViewModelStore()
        try {
            runTest(dispatcher) {
                var nowMs = 1_000_000L
                val prefs = DeadlineFakePreferencesRepository()
                val challengeRepo = SinglePendingFakeChallengeRepository()
                val lockRepo = FakeAppLockStateRepository()

                // First launch creates a 150s deadline.
                val vm1 = createViewModel(prefs, challengeRepo, lockRepo) { nowMs }
                store.put("vm1", vm1)
                val state1 = vm1.uiState.value as ChallengeUiState.Pending
                assertEquals(150, state1.remainingSeconds)
                assertEquals(
                    nowMs + ChallengeViewModel.CHALLENGE_DURATION_MS,
                    prefs.getChallengeDeadlineEpochMs("com.instagram.android")
                )

                // User clears Recent Apps and reopens 45 seconds later -> resumes at 105s.
                nowMs += 45_000L
                val vm2 = createViewModel(prefs, challengeRepo, lockRepo) { nowMs }
                store.put("vm2", vm2)
                val state2 = vm2.uiState.value as ChallengeUiState.Pending
                assertEquals(105, state2.remainingSeconds)
                assertEquals(state1.question.id, state2.question.id)
                store.clear()
            }
        } finally {
            store.clear()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun reopeningAfterExpiredDeadline_startsFresh150sWithSameUnsolvedQuestion() {
        val dispatcher = UnconfinedTestDispatcher()
        Dispatchers.setMain(dispatcher)
        val store = ViewModelStore()
        try {
            runTest(dispatcher) {
                var nowMs = 1_000_000L
                val prefs = DeadlineFakePreferencesRepository()
                val challengeRepo = SinglePendingFakeChallengeRepository()
                val lockRepo = FakeAppLockStateRepository()

                val vm1 = createViewModel(prefs, challengeRepo, lockRepo) { nowMs }
                store.put("vm1", vm1)
                val q1 = (vm1.uiState.value as ChallengeUiState.Pending).question.id

                // User clears Recent Apps and waits past 2.5 minutes (200s).
                nowMs += 200_000L
                val vm2 = createViewModel(prefs, challengeRepo, lockRepo) { nowMs }
                store.put("vm2", vm2)
                val state2 = vm2.uiState.value as ChallengeUiState.Pending
                assertEquals(150, state2.remainingSeconds)
                assertEquals(q1, state2.question.id)
                assertEquals(
                    nowMs + ChallengeViewModel.CHALLENGE_DURATION_MS,
                    prefs.getChallengeDeadlineEpochMs("com.instagram.android")
                )
                store.clear()
            }
        } finally {
            store.clear()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun solvingCorrectly_clearsChallengeDeadline() {
        val dispatcher = UnconfinedTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val nowMs = 1_000_000L
                val prefs = DeadlineFakePreferencesRepository()
                val challengeRepo = SinglePendingFakeChallengeRepository()
                val lockRepo = FakeAppLockStateRepository()

                val vm = createViewModel(prefs, challengeRepo, lockRepo) { nowMs }
                assertTrue(prefs.getChallengeDeadlineEpochMs("com.instagram.android") > 0L)

                vm.onAnswerInputChanged("12")
                vm.onSubmitAnswer()

                assertEquals(0L, prefs.getChallengeDeadlineEpochMs("com.instagram.android"))
                assertEquals("com.instagram.android", vm.unlockedTargetPackage.value)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    private fun createViewModel(
        prefs: PreferencesRepository,
        challengeRepo: ChallengeRepository,
        lockRepo: AppLockStateRepository,
        clock: () -> Long
    ): ChallengeViewModel {
        return ChallengeViewModel(
            getOrCreateActiveQuestion = GetOrCreateActiveQuestionUseCase(
                repository = challengeRepo,
                generator = MathQuestionGenerator()
            ),
            submitAnswerUseCase = SubmitAnswerUseCase(repository = challengeRepo),
            preferencesRepository = prefs,
            difficultyAudioManager = object : DifficultyAudioManager {
                override fun playCueForCompletedQuestion(
                    questionId: String,
                    difficulty: Int,
                    audioMuted: Boolean
                ): AudioCueResult = AudioCueResult.Muted

                override fun release() {}
            },
            appLockStateRepository = lockRepo,
            targetPackage = "com.instagram.android",
            clock = clock
        )
    }

    private class DeadlineFakePreferencesRepository : PreferencesRepository {
        private val flow = MutableStateFlow(UserSettings())
        private val deadlines = mutableMapOf<String, Long>()
        override val settings: Flow<UserSettings> = flow
        override suspend fun getSettings(): UserSettings = flow.value
        override suspend fun setAudioMuted(muted: Boolean) {}
        override suspend fun setUnlockDurationMinutes(minutes: Int) {}
        override suspend fun setHyperOsTipAcknowledged(acknowledged: Boolean) {}
        override suspend fun setOnboardingCompleted(completed: Boolean) {}
        override suspend fun setHasDismissedWelcome(dismissed: Boolean) {}
        override suspend fun getChallengeDeadlineEpochMs(packageName: String): Long =
            deadlines[packageName] ?: 0L
        override suspend fun setChallengeDeadlineEpochMs(packageName: String, deadlineEpochMs: Long) {
            deadlines[packageName] = deadlineEpochMs
        }
        override suspend fun clearChallengeDeadline(packageName: String) {
            deadlines.remove(packageName)
        }
    }

    private class FakeAppLockStateRepository : AppLockStateRepository {
        override suspend fun getStatus(packageName: String): AppLockStatus =
            AppLockStatus.ChallengeRequired(failedAttemptsInSession = 0)
        override fun observeStatus(packageName: String): Flow<AppLockStatus> =
            MutableStateFlow(AppLockStatus.ChallengeRequired(0))
        override suspend fun recordSuccess(packageName: String, unlockDurationMinutes: Int): AppLockStatus.Allowed =
            AppLockStatus.Allowed(1_000_000L + unlockDurationMinutes * 60_000L)
        override suspend fun recordFailure(packageName: String): AppLockStatus =
            AppLockStatus.ChallengeRequired(1)
    }

    private class SinglePendingFakeChallengeRepository : ChallengeRepository {
        private val controller = DifficultyController()
        private var progress = controller.initialProgress("p", 1L)
        private var pending: MathQuestion? = MathQuestion(
            id = "q-fixed",
            expression = "5 + 7",
            expectedAnswer = 12L,
            difficulty = 1,
            operation = "ADD",
            createdAt = 1L,
            fingerprint = "add_5_7",
            status = QuestionStatus.PENDING,
            answeredAt = null
        )

        override suspend fun getOrCreateProgress(): UserProgress = progress
        override fun observeProgress(): Flow<UserProgress?> = MutableStateFlow(progress)
        override suspend fun getPendingQuestion(): MathQuestion? = pending
        override suspend fun getPendingQuestionForPackage(targetPackageName: String?): MathQuestion? = pending
        override suspend fun getLatestSnapshot(): ChallengeSnapshot? = null
        override suspend fun getRecentFingerprints(limit: Int): Set<String> = emptySet()
        override suspend fun savePendingQuestion(question: MathQuestion): MathQuestion = question
        override suspend fun submitAnswer(questionId: String, submittedAnswer: Long): AnswerSubmissionResult {
            val q = pending ?: return AnswerSubmissionResult.AlreadyAnswered(questionId)
            pending = null
            return AnswerSubmissionResult.Submitted(
                questionId = q.id,
                expression = q.expression,
                questionDifficulty = q.difficulty,
                wasCorrect = submittedAnswer == q.expectedAnswer,
                previousDifficulty = 1,
                nextDifficulty = 1,
                updatedProgress = progress,
                attemptId = "a-1",
                answeredAt = 2L
            )
        }
    }
}
