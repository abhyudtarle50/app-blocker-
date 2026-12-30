package com.mathlock.app.domain.challenge

import com.mathlock.app.domain.math.MathQuestionGenerator
import com.mathlock.app.domain.model.ChallengeSnapshot
import com.mathlock.app.domain.model.toPrompt
import com.mathlock.app.domain.repository.ChallengeRepository

/**
 * Loads the persisted challenge state or creates and persists a new pending question.
 *
 * Rules:
 * - If a PENDING question already exists, always return that same question.
 * - On initial load when the most recent question is ANSWERED, restore its read-only
 *   result state instead of reopening its answer form.
 * - When explicitly advancing via [createNextQuestion] (Continue button), generate and
 *   persist a new PENDING question while avoiding the recent fingerprint window.
 */
class GetOrCreateActiveQuestionUseCase(
    private val repository: ChallengeRepository,
    private val generator: MathQuestionGenerator,
    private val recentWindowSize: Int = MathQuestionGenerator.RECENT_FINGERPRINT_WINDOW
) {
    suspend fun loadCurrent(): ChallengeSnapshot {
        val existing = repository.getLatestSnapshot()
        if (existing != null) {
            return existing
        }
        return createAndPersistPendingQuestion(targetPackageName = null)
    }

    suspend fun loadCurrentForPackage(
        targetPackageName: String?,
        appUnlockCount: Int = 0
    ): ChallengeSnapshot {
        if (targetPackageName == null) {
            return loadCurrent()
        }
        val pending = repository.getPendingQuestionForPackage(targetPackageName)
        val progress = repository.getOrCreateProgress()
        if (pending != null) {
            return ChallengeSnapshot.Pending(
                question = pending.toPrompt(),
                progress = progress
            )
        }
        return createAndPersistPendingQuestion(
            targetPackageName = targetPackageName,
            appUnlockCount = appUnlockCount
        )
    }

    suspend fun createNextQuestion(
        targetPackageName: String? = null,
        appUnlockCount: Int = 0
    ): ChallengeSnapshot.Pending {
        val pending = repository.getPendingQuestionForPackage(targetPackageName)
        val progress = repository.getOrCreateProgress()
        if (pending != null) {
            return ChallengeSnapshot.Pending(
                question = pending.toPrompt(),
                progress = progress
            )
        }
        return createAndPersistPendingQuestion(
            targetPackageName = targetPackageName,
            appUnlockCount = appUnlockCount
        )
    }

    private suspend fun createAndPersistPendingQuestion(
        targetPackageName: String?,
        appUnlockCount: Int = 0
    ): ChallengeSnapshot.Pending {
        val progress = repository.getOrCreateProgress()
        val recentFingerprints = repository.getRecentFingerprintsForPackage(
            targetPackageName = targetPackageName,
            limit = recentWindowSize
        )
        val generated = if (targetPackageName != null) {
            generator.generateForApp(
                baseDifficulty = progress.currentDifficulty,
                packageName = targetPackageName,
                appUnlockCount = appUnlockCount,
                recentFingerprints = recentFingerprints
            )
        } else {
            generator.generate(
                difficulty = progress.currentDifficulty,
                recentFingerprints = recentFingerprints
            )
        }
        val persisted = repository.savePendingQuestionForPackage(generated, targetPackageName)
        return ChallengeSnapshot.Pending(
            question = persisted.toPrompt(),
            progress = progress
        )
    }
}
