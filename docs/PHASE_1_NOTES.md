# MathLock — Phase 1 Notes

## Application ID & Toolchain Choices
- **Application ID / Namespace:** `com.mathlock.app`
- **Version:** `0.1.0-phase1` (`versionCode = 1`)
- **compileSdk:** `37` (matches installed `platforms\android-37.0`)
- **buildToolsVersion:** `36.0.0` (matches installed `build-tools\36.0.0`)
- **targetSdk:** `36`
- **minSdk:** `26` (Android 8.0+)
- **Android Gradle Plugin (AGP):** `9.1.1` (uses built-in Kotlin; `org.jetbrains.kotlin.android` is intentionally omitted)
- **Gradle:** `9.3.1` (configured in `gradle/wrapper/gradle-wrapper.properties`; `gradlew`/`gradlew.bat`/`gradle-wrapper.jar` will be generated once Gradle or Android Studio is available)
- **Kotlin / Compose Compiler Plugin:** `2.2.10` (matches AGP 9.1.1 bundled KGP)
- **Compose BOM:** `2026.12.00`
- **Navigation Compose:** `2.10.2`

## Phase 1 Scope Completed
- Kotlin + Jetpack Compose starter project shell.
- Bottom navigation with four placeholder screens:
  - **Dashboard** (honestly shows *Protection inactive*)
  - **Protected apps**
  - **Challenge**
  - **Settings**
- Vector drawable icons and adaptive launcher icon (no `material-icons-extended` dependency).
- Minimal JUnit smoke test placeholder (`PlaceholderTest.kt`).

## Intentionally Excluded in Phase 1
- `AccessibilityService`, overlay permission, and foreground app interception.
- Maths question generator, difficulty controller, and Room database.
- Audio cue assets (no fake `.mp3` files added).
- Supabase Auth, PostgreSQL schema, and WorkManager sync.

## Build Verification (2026-12-26)
- **Android Studio & JDK:** Installed at `C:\Program Files\Android\Android Studio` with bundled OpenJDK `25.0.2` (`jbr\bin\java.exe`).
- **Wrapper generated:** `gradlew`, `gradlew.bat`, and `gradle/wrapper/gradle-wrapper.jar` (Gradle `9.3.1`).
- **Build command:**
  ```powershell
  $env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
  $env:ANDROID_HOME = "C:\Users\lenovo\AppData\Local\Android\Sdk"
  .\gradlew.bat assembleDebug testDebugUnitTest --stacktrace
  ```
- **Result:** `BUILD SUCCESSFUL` (42 actionable tasks executed; unit test passed).
- **APK output:** `app\build\outputs\apk\debug\app-debug.apk`
- **Note:** `README.md` was renamed externally in the workspace to `README .md` (with a space). Kept as-is without altering it.

## Optional Local Convenience
- `JAVA_HOME` (`C:\Program Files\Android\Android Studio\jbr`) and `ANDROID_HOME` (`C:\Users\lenovo\AppData\Local\Android\Sdk`) are not yet set globally on `PATH`; set them in Windows Environment Variables if you want to run `.\gradlew.bat` or `adb` from new terminal windows without prefixing them.

