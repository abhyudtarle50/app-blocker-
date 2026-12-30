# MathLock — Difficulty Audio Assets TODO

MathLock maps each completed question's difficulty level (`1..6`) to a distinct raw audio resource name in `DifficultyAudioMapping` ([DifficultyAudioManager.kt](app/src/main/java/com/mathlock/app/domain/audio/DifficultyAudioManager.kt)).

**No fake or corrupt placeholder `.mp3` files are bundled.** While files are missing, `SafeDifficultyAudioManager` logs a debug message and safely no-ops without crashing or blocking answer validation.

## Expected Resource Locations

When real recordings/sound effects are ready, add lowercase audio files (e.g., `.mp3`, `.ogg`, or `.wav`) at:

```text
app/src/main/res/raw/
  level_1_audio_placeholder.mp3
  level_2_audio_placeholder.mp3
  level_3_audio_placeholder.mp3
  level_4_audio_placeholder.mp3
  level_5_audio_placeholder.mp3
  level_6_audio_placeholder.mp3
```

## Notes
- Android raw resource names must be lowercase letters, digits, and underscores (no extension is used in `getIdentifier`).
- Each cue plays **at most once** per submitted `questionId`, using the difficulty of the **completed** question (never the promoted next level), and respects the **Audio cues muted** setting stored in DataStore.
- Keep cues short and avoid excessively loud or startling audio.
