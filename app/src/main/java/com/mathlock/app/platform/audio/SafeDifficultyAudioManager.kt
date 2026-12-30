package com.mathlock.app.platform.audio

import android.content.Context
import android.media.MediaPlayer
import android.util.Log
import com.mathlock.app.domain.audio.AudioCueResult
import com.mathlock.app.domain.audio.DifficultyAudioManager
import com.mathlock.app.domain.audio.DifficultyAudioMapping

/**
 * Safe MediaPlayer-backed [DifficultyAudioManager].
 *
 * - Maps levels 1..6 to placeholder raw resource names.
 * - Never crashes when audio files are missing (logs debug message and no-ops).
 * - Deduplicates by [questionId] so a completed question can trigger audio at most once.
 * - Respects [audioMuted] before attempting resource lookup or playback.
 */
class SafeDifficultyAudioManager(
    private val resourceResolver: (resourceName: String) -> Int,
    private val playResource: (resId: Int) -> Unit,
    private val releasePlayer: () -> Unit = {},
    private val debugLog: (String) -> Unit = { message -> Log.d(TAG, message) }
) : DifficultyAudioManager {

    private val lock = Any()
    private val handledQuestionIds = mutableSetOf<String>()

    override fun playCueForCompletedQuestion(
        questionId: String,
        difficulty: Int,
        audioMuted: Boolean
    ): AudioCueResult {
        val isFirstTrigger = synchronized(lock) {
            handledQuestionIds.add(questionId)
        }
        if (!isFirstTrigger) {
            return AudioCueResult.DuplicateSuppressed
        }

        if (audioMuted) {
            debugLog("Audio cue skipped for question=$questionId (muted)")
            return AudioCueResult.Muted
        }

        val resourceName = DifficultyAudioMapping.resourceNameForLevel(difficulty)
        val resId = try {
            resourceResolver(resourceName)
        } catch (ex: Exception) {
            debugLog("Audio resource lookup failed for '$resourceName': ${ex.message}")
            return AudioCueResult.Failed(
                difficulty = difficulty,
                resourceName = resourceName,
                reason = ex.message ?: "Resource lookup failed"
            )
        }

        if (resId == 0) {
            debugLog("Audio placeholder missing for level $difficulty ('$resourceName'); no-op.")
            return AudioCueResult.MissingAsset(
                difficulty = difficulty,
                resourceName = resourceName
            )
        }

        return try {
            playResource(resId)
            AudioCueResult.Played(
                difficulty = difficulty,
                resourceName = resourceName
            )
        } catch (ex: Exception) {
            debugLog("Audio playback failed for '$resourceName': ${ex.message}")
            AudioCueResult.Failed(
                difficulty = difficulty,
                resourceName = resourceName,
                reason = ex.message ?: "Playback failed"
            )
        }
    }

    override fun release() {
        runCatching { releasePlayer() }
    }

    companion object {
        private const val TAG = "MathLockAudio"

        fun create(context: Context): SafeDifficultyAudioManager {
            val appContext = context.applicationContext
            val playerLock = Any()
            var activePlayer: MediaPlayer? = null

            fun releaseActiveLocked() {
                activePlayer?.let { player ->
                    runCatching { player.release() }
                }
                activePlayer = null
            }

            return SafeDifficultyAudioManager(
                resourceResolver = { resourceName ->
                    appContext.resources.getIdentifier(
                        resourceName,
                        "raw",
                        appContext.packageName
                    )
                },
                playResource = { resId ->
                    synchronized(playerLock) {
                        releaseActiveLocked()
                        val player = MediaPlayer.create(appContext, resId) ?: return@synchronized
                        activePlayer = player
                        player.setOnCompletionListener { completed ->
                            synchronized(playerLock) {
                                if (activePlayer === completed) {
                                    activePlayer = null
                                }
                            }
                            runCatching { completed.release() }
                        }
                        player.setOnErrorListener { failed, _, _ ->
                            synchronized(playerLock) {
                                if (activePlayer === failed) {
                                    activePlayer = null
                                }
                            }
                            runCatching { failed.release() }
                            true
                        }
                        player.start()
                    }
                },
                releasePlayer = {
                    synchronized(playerLock) {
                        releaseActiveLocked()
                    }
                }
            )
        }
    }
}
