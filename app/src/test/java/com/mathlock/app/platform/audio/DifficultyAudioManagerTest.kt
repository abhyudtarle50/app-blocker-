package com.mathlock.app.platform.audio

import com.mathlock.app.domain.audio.AudioCueResult
import com.mathlock.app.domain.audio.DifficultyAudioManager
import com.mathlock.app.domain.audio.DifficultyAudioMapping
import com.mathlock.app.domain.challenge.GetOrCreateActiveQuestionUseCase
import com.mathlock.app.domain.challenge.SubmitAnswerUseCase
import com.mathlock.app.domain.math.DifficultyController
import com.mathlock.app.domain.math.MathQuestionGenerator
import com.mathlock.app.domain.model.AnswerSubmissionResult
import com.mathlock.app.domain.model.ChallengeSnapshot
import com.mathlock.app.domain.model.MathQuestion
import com.mathlock.app.domain.model.QuestionStatus
import com.mathlock.app.domain.model.UserProgress
import com.mathlock.app.domain.model.UserSettings
import com.mathlock.app.domain.model.toPrompt
import com.mathlock.app.domain.repository.ChallengeRepository
import com.mathlock.app.domain.repository.PreferencesRepository
import com.mathlock.app.ui.challenge.ChallengeUiState
import com.mathlock.app.ui.challenge.ChallengeViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

@OptIn(ExperimentalCoroutinesApi::class)
class DifficultyAudioManagerTest {

    @Test
    fun mapping_mapsLevels1To6ToDistinctPlaceholderNames_andClampsOutOfRange() {
        val expected = listOf(
            "level_1_audio_placeholder",
            "level_2_audio_placeholder",
            "level_3_audio_placeholder",
            "level_4_audio_placeholder",
            "level_5_audio_placeholder",
            "level_6_audio_placeholder"
        )
        val actual = (1..6).map { DifficultyAudioMapping.resourceNameForLevel(it) }
        assertEquals(expected, actual)
        assertEquals(6, actual.toSet().size)
        assertEquals("level_1_audio_placeholder", DifficultyAudioMapping.resourceNameForLevel(0))
        assertEquals("level_6_audio_placeholder", DifficultyAudioMapping.resourceNameForLevel(99))
    }

    @Test
    fun missingResource_logsAndNoOpsWithoutCrashing() {
        val logs = mutableListOf<String>()
        var played = 0
        val manager = SafeDifficultyAudioManager(
            resourceResolver = { 0 },
            playResource = { played++ },
            debugLog = { logs.add(it) }
        )

        val result = manager.playCueForCompletedQuestion("q-1", difficulty = 3, audioMuted = false)
        assertEquals(AudioCueResult.MissingAsset(3, "level_3_audio_placeholder"), result)
        assertEquals(0, played)
        assertEquals(1, logs.size)
    }

    @Test
    fun mutedSetting_preventsResourceLookupAndPlayback() {
        var resolved = 0
        var played = 0
        val manager = SafeDifficultyAudioManager(
            resourceResolver = { resolved++; 42 },
            playResource = { played++ },
            debugLog = {}
        )

        val result = manager.playCueForCompletedQuestion("q-muted", difficulty = 2, audioMuted = true)
        assertEquals(AudioCueResult.Muted, result)
        assertEquals(0, resolved)
        assertEquals(0, played)
    }

    @Test
    fun duplicateQuestionId_suppressesSecondPlayback() {
        var played = 0
        val manager = SafeDifficultyAudioManager(
            resourceResolver = { 7 },
            playResource = { played++ },
            debugLog = {}
        )

        val first = manager.playCueForCompletedQuestion("q-dup", difficulty = 4, audioMuted = false)
        val second = manager.playCueForCompletedQuestion("q-dup", difficulty = 4, audioMuted = false)

        assertEquals(AudioCueResult.Played(4, "level_4_audio_placeholder"), first)
        assertEquals(AudioCueResult.DuplicateSuppressed, second)
        assertEquals(1, played)
    }

    @Test
    fun playerException_isCaughtSafely() {
        val manager = SafeDifficultyAudioManager(
            resourceResolver = { 99 },
            playResource = { throw IllegalStateException("Audio device busy") },
            debugLog = {}
        )

        val result = manager.playCueForCompletedQuestion("q-err", difficulty = 5, audioMuted = false)
        assertTrue(result is AudioCueResult.Failed)
    }

    @Test
    fun challengeViewModel_triggersAudioOnceWithCompletedDifficulty_andSkipsInvalidAndReload() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            Dispatchers.setMain(dispatcher)
            try {
                val repo = SingleQuestionFakeRepository()
                val prefs = FakePreferencesRepository(UserSettings(audioMuted = false))
                val triggered = mutableListOf<Triple<String, Int, Boolean>>()
                val audio = object : DifficultyAudioManager {
                    override fun playCueForCompletedQuestion(
                        questionId: String,
                        difficulty: Int,
                        audioMuted: Boolean
                    ): AudioCueResult {
                        triggered.add(Triple(questionId, difficulty, audioMuted))
                        return AudioCueResult.MissingAsset(
                            difficulty,
                            DifficultyAudioMapping.resourceNameForLevel(difficulty)
                        )
                    }

                    override fun release() = Unit
                }

                val vm = ChallengeViewModel(
                    getOrCreateActiveQuestion = GetOrCreateActiveQuestionUseCase(
                        repository = repo,
                        generator = MathQuestionGenerator(Random(7), idProvider = { "q-vm-1" })
                    ),
                    submitAnswerUseCase = SubmitAnswerUseCase(repo),
                    preferencesRepository = prefs,
                    difficultyAudioManager = audio
                )
                advanceUntilIdle()

                // Invalid input must NOT trigger audio
                vm.onAnswerInputChanged("abc")
                vm.onSubmitAnswer()
                advanceUntilIdle()
                assertTrue(vm.uiState.value is ChallengeUiState.Pending)
                assertEquals(0, triggered.size)

                // Valid WRONG answer on Level 1 keeps next question at Level 1,
                // and audio uses the completed question's difficulty (Level 1).
                val wrongAnswer = repo.expectedAnswerFor("q-vm-1") + 5L
                vm.onAnswerInputChanged(wrongAnswer.toString())
                vm.onSubmitAnswer()
                advanceUntilIdle()
                val resultState = vm.uiState.value as ChallengeUiState.Result
                assertEquals(1, resultState.nextDifficulty)
                assertEquals(listOf(Triple("q-vm-1", 1, false)), triggered)

                // Reloading LastAnswered must NOT replay audio
                vm.loadChallenge()
                advanceUntilIdle()
                assertTrue(vm.uiState.value is ChallengeUiState.Result)
                assertEquals(1, triggered.size)
            } finally {
                Dispatchers.resetMain()
            }
        }

    @Test
    fun challengeViewModel_passesMutedFlagFromPreferences() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val repo = SingleQuestionFakeRepository()
            val prefs = FakePreferencesRepository(UserSettings(audioMuted = true))
            val triggered = mutableListOf<Triple<String, Int, Boolean>>()
            val audio = object : DifficultyAudioManager {
                override fun playCueForCompletedQuestion(
                    questionId: String,
                    difficulty: Int,
                    audioMuted: Boolean
                ): AudioCueResult {
                    triggered.add(Triple(questionId, difficulty, audioMuted))
                    return AudioCueResult.Muted
                }

                override fun release() = Unit
            }

            val vm = ChallengeViewModel(
                getOrCreateActiveQuestion = GetOrCreateActiveQuestionUseCase(
                    repository = repo,
                    generator = MathQuestionGenerator(Random(3), idProvider = { "q-vm-muted" })
                ),
                submitAnswerUseCase = SubmitAnswerUseCase(repo),
                preferencesRepository = prefs,
                difficultyAudioManager = audio
            )
            advanceUntilIdle()

            val correct = repo.expectedAnswerFor("q-vm-muted")
            vm.onAnswerInputChanged(correct.toString())
            vm.onSubmitAnswer()
            advanceUntilIdle()

            assertEquals(listOf(Triple("q-vm-muted", 1, true)), triggered)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun challengeViewModel_doesNotTriggerAudioOnAlreadyAnswered() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val repo = SingleQuestionFakeRepository()
            val prefs = FakePreferencesRepository(UserSettings(audioMuted = false))
            var triggerCount = 0
            val audio = object : DifficultyAudioManager {
                override fun playCueForCompletedQuestion(
                    questionId: String,
                    difficulty: Int,
                    audioMuted: Boolean
                ): AudioCueResult {
                    triggerCount++
                    return AudioCueResult.MissingAsset(
                        difficulty,
                        DifficultyAudioMapping.resourceNameForLevel(difficulty)
                    )
                }

                override fun release() = Unit
            }

            val vm = ChallengeViewModel(
                getOrCreateActiveQuestion = GetOrCreateActiveQuestionUseCase(
                    repository = repo,
                    generator = MathQuestionGenerator(Random(9), idProvider = { "q-vm-already" })
                ),
                submitAnswerUseCase = SubmitAnswerUseCase(repo),
                preferencesRepository = prefs,
                difficultyAudioManager = audio
            )
            advanceUntilIdle()

            // Consume the question directly in the repository before the UI submits
            repo.submitAnswer("q-vm-already", repo.expectedAnswerFor("q-vm-already"))

            vm.onAnswerInputChanged(repo.expectedAnswerFor("q-vm-already").toString())
            vm.onSubmitAnswer()
            advanceUntilIdle()

            assertEquals(0, triggerCount)
            assertTrue(vm.uiState.value is ChallengeUiState.Result)
        } finally {
            Dispatchers.resetMain()
        }
    }

    private class FakePreferencesRepository(
        initial: UserSettings
    ) : PreferencesRepository {
        private val flow = MutableStateFlow(initial)
        override val settings: Flow<UserSettings> = flow
        override suspend fun getSettings(): UserSettings = flow.value
        override suspend fun setAudioMuted(muted: Boolean) {
            flow.value = flow.value.copy(audioMuted = muted)
        }
        override suspend fun setUnlockDurationMinutes(minutes: Int) {
            flow.value = flow.value.copy(
                unlockDurationMinutes = UserSettings.clampUnlockDuration(minutes)
            )
        }
        override suspend fun setHyperOsTipAcknowledged(acknowledged: Boolean) {
            flow.value = flow.value.copy(hyperOsTipAcknowledged = acknowledged)
        }
        override suspend fun setOnboardingCompleted(completed: Boolean) {
            flow.value = flow.value.copy(onboardingCompleted = completed)
        }
        override suspend fun setHasDismissedWelcome(dismissed: Boolean) {
            flow.value = flow.value.copy(hasDismissedWelcome = dismissed)
        }
    }

    private class SingleQuestionFakeRepository : ChallengeRepository {
        private val controller = DifficultyController()
        private var progress = controller.initialProgress("p", 1L)
        private val questions = linkedMapOf<String, MathQuestion>()
        private val attempts = mutableMapOf<String, Boolean>()

        override suspend fun getOrCreateProgress(): UserProgress = progress
        override fun observeProgress(): Flow<UserProgress?> = MutableStateFlow(progress)
        override suspend fun getPendingQuestion(): MathQuestion? =
            questions.values.lastOrNull { it.status == QuestionStatus.PENDING }

        override suspend fun getLatestSnapshot(): ChallengeSnapshot? {
            val pending = questions.values.lastOrNull { it.status == QuestionStatus.PENDING }
            if (pending != null) {
                return ChallengeSnapshot.Pending(pending.toPrompt(), progress)
            }
            val latest = questions.values.lastOrNull() ?: return null
            val wasCorrect = attempts[latest.id] ?: return null
            return ChallengeSnapshot.LastAnswered(
                questionId = latest.id,
                expression = latest.expression,
                questionDifficulty = latest.difficulty,
                wasCorrect = wasCorrect,
                progress = progress,
                answeredAt = latest.answeredAt ?: 2L
            )
        }

        override suspend fun getRecentFingerprints(limit: Int): Set<String> =
            questions.values.map { it.fingerprint }.toSet()

        override suspend fun savePendingQuestion(question: MathQuestion): MathQuestion {
            questions[question.id] = question
            return question
        }

        override suspend fun submitAnswer(
            questionId: String,
            submittedAnswer: Long
        ): AnswerSubmissionResult {
            val q = questions[questionId] ?: return AnswerSubmissionResult.QuestionNotFound(questionId)
            if (q.status != QuestionStatus.PENDING) {
                return AnswerSubmissionResult.AlreadyAnswered(questionId)
            }
            val wasCorrect = submittedAnswer == q.expectedAnswer
            questions[questionId] = q.copy(status = QuestionStatus.ANSWERED, answeredAt = 2L)
            attempts[questionId] = wasCorrect
            val prev = progress.currentDifficulty
            progress = controller.applyResult(progress, wasCorrect, 2L)
            return AnswerSubmissionResult.Submitted(
                questionId = q.id,
                expression = q.expression,
                questionDifficulty = q.difficulty,
                wasCorrect = wasCorrect,
                previousDifficulty = prev,
                nextDifficulty = progress.currentDifficulty,
                updatedProgress = progress,
                attemptId = "a-${q.id}",
                answeredAt = 2L
            )
        }

        fun expectedAnswerFor(id: String): Long = questions.getValue(id).expectedAnswer
    }
}
