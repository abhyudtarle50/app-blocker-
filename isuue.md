We are fixing the 3 remaining critical bugs in MathLock (com.mathlock.app) on a Redmi Note 14 5G running Xiaomi HyperOS.

Context from our real-device Logcat:
- `pkg=com.miui.home, protected=false`
- `mainTaskId=973 ... ChallengeActivity (isExcludedFromRecents=true)`
- `mainTaskId=972 ... com.instagram.android (isExcludedFromRecents=false)`
- Immediately followed by: `PROCESS ENDED (24404) for package com.mathlock.app`

Inspect the existing `com.mathlock.app` codebase (especially `MathLockAccessibilityService.kt`, `res/xml/accessibility_service_config.xml`, `AndroidManifest.xml`, `ChallengeActivity.kt`, `PreferencesRepository` / DataStore, `PermissionOnboardingScreen.kt`, and `SettingsScreen.kt`).

Fix ALL 3 issues cleanly in one pass:

### 1. Fix other protected apps (Free Fire, etc.) not triggering reliably
- In `res/xml/accessibility_service_config.xml`:
  * Set `android:notificationTimeout="0"` so HyperOS does not coalesce or drop rapid window-state events.
  * Keep `android:accessibilityEventTypes="typeWindowStateChanged"` (avoid `typeWindowContentChanged` which drains battery).
- In `MathLockAccessibilityService.kt`:
  * Add structured Logcat lines for every event:
    - `Log.d("MathLockA11y", "EVENT pkg=$pkg protected=$isProtected lastFg=$lastForegroundPackage")`
    - `Log.d("MathLockA11y", "SKIP pkg=$pkg reason=debounce|grace|same_fg|transient")`
    - `Log.d("MathLockA11y", "LAUNCH_CHALLENGE pkg=$pkg status=$status")`
  * Only ignore genuine transient system UI overlays (`com.android.systemui`, Game Turbo overlay packages if seen) when updating `lastForegroundPackage`.
  * Reset `lastForegroundPackage = null` whenever the user switches to the launcher (`com.miui.home` or any resolved HOME launcher package) or any non-protected app, so the VERY NEXT tap on ANY protected app (Instagram, Free Fire, etc.) triggers immediately on the 1st tap.
  * Only debounce identical duplicate events for the **same** package within `400ms` (do not use a long global debounce).
  * Keep the `3000ms` grace window ONLY for the single package that was **just unlocked via ChallengeActivity**, and clear it immediately as soon as the user navigates Home or switches to another app.
  * Ensure `ChallengeActivity` is launched with `performGlobalAction(GLOBAL_ACTION_HOME)` first, followed by `startActivity(intent)` using `Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP`.

### 2. Handle the "Clear from Recents" bypass cleanly on HyperOS
- Logcat confirms `PROCESS ENDED` when MathLock is cleared from Recents, which kills the Accessibility service temporarily until HyperOS restarts it. Note honestly in code/UI that a normal non-root APK cannot prevent Android/HyperOS from killing its own process if unlocked in Recents.
- Do these exact mitigations:
  * Keep `ChallengeActivity` configured with `android:excludeFromRecents="true"`, `android:launchMode="singleInstance"`, and `android:noHistory="true"`.
  * Intercept Back press inside `ChallengeActivity` to always go Home (`Intent.ACTION_MAIN` + `CATEGORY_HOME`).
  * In `MathLockAccessibilityService`, override `onServiceConnected()` and `onUnbind()` with Logcat logging (`Log.d("MathLockA11y", "onServiceConnected")` / `"onUnbind"`) so we can immediately verify whether HyperOS kept the service alive or killed it.
  * Add a concise, clear protection checklist in `SettingsScreen` (NOT a popup!) telling HyperOS users: (1) Lock MathLock in Recents (long-press card -> padlock icon), (2) Enable Autostart, (3) Set Battery to No restrictions.

### 3. Stop showing the HyperOS tip card repeatedly once acknowledged
- Inspect why the HyperOS tip card ("Display pop-up windows while running in the background / Autostart / Battery") is still popping up even when already acknowledged/granted.
- Verify that `hyperOsTipAcknowledged: Boolean` (default `false`) in Jetpack DataStore is:
  * Loaded as nullable `Boolean?` (or only rendered AFTER DataStore emits its persisted value, never defaulting to `false` during async load).
  * Persisted to `true` immediately when the user taps "I've enabled it" / "Got it" / "Done".
  * Never shown again anywhere as a popup/card on `PermissionOnboardingScreen` or `DashboardScreen` once `hyperOsTipAcknowledged == true`.
- Keep only a quiet, manual "HyperOS permissions" link button inside `SettingsScreen` so returning users can revisit it anytime without popups.

### Strict Scope & Build Verification
- Do NOT add Supabase/Auth/cloud sync, do NOT add `fallbackToDestructiveMigration()`, do NOT change unrelated Gradle versions or `compileSdk 37.1`.
- Preserve all existing Phase 2–5 logic (per-app fresh questions, 3-strike + 6-hour lockout, strict one-attempt-per-question rule, and challenge-on-every-open).

After implementing, run `:app:testDebugUnitTest` and `:app:assembleDebug`, and report:
A. Exact files modified
B. Why the HyperOS card was still reappearing and how it is now permanently suppressed after acknowledgement
C. How `MathLockAccessibilityService` now guarantees 1st-tap detection for all protected apps
D. Test and build status + exact debug APK path