package com.mathlock.app.domain.audio

import com.mathlock.app.domain.math.DifficultyController

/**
 * Canonical mapping from difficulty level (1..6) to raw resource placeholder names.
 * No fake MP3 files are bundled; missing assets resolve safely to a no-op.
 */
object DifficultyAudioMapping {
    const val LEVEL_1_RESOURCE = "level_1_audio_placeholder"
    const val LEVEL_2_RESOURCE = "level_2_audio_placeholder"
    const val LEVEL_3_RESOURCE = "level_3_audio_placeholder"
    const val LEVEL_4_RESOURCE = "level_4_audio_placeholder"
    const val LEVEL_5_RESOURCE = "level_5_audio_placeholder"
    const val LEVEL_6_RESOURCE = "level_6_audio_placeholder"

    val allResourceNames: Map<Int, String> = mapOf(
        1 to LEVEL_1_RESOURCE,
        2 to LEVEL_2_RESOURCE,
        3 to LEVEL_3_RESOURCE,
        4 to LEVEL_4_RESOURCE,
        5 to LEVEL_5_RESOURCE,
        6 to LEVEL_6_RESOURCE
    )

    fun resourceNameForLevel(difficulty: Int): String {
        val clamped = difficulty.coerceIn(
            DifficultyController.MIN_LEVEL,
            DifficultyController.MAX_LEVEL
        )
        return allResourceNames.getValue(clamped)
    }
}

sealed interface AudioCueResult {
    data class Played(val difficulty: Int, val resourceName: String) : AudioCueResult
    data object Muted : AudioCueResult
    data class MissingAsset(val difficulty: Int, val resourceName: String) : AudioCueResult
    data object DuplicateSuppressed : AudioCueResult
    data class Failed(
        val difficulty: Int,
        val resourceName: String,
        val reason: String
    ) : AudioCueResult
}

interface DifficultyAudioManager {
    /**
     * Triggers the audio cue associated with a completed question's [difficulty]
     * at most once per [questionId]. Must never throw or block challenge persistence.
     */
    fun playCueForCompletedQuestion(
        questionId: String,
        difficulty: Int,
        audioMuted: Boolean
    ): AudioCueResult

    fun release()
}
