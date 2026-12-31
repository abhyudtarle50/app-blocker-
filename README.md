# Burchatta Blocker

An Android app blocker and digital discipline tool (`com.mathlock.app`) built with Jetpack Compose and `AccessibilityService`. Instead of a trivial PIN that you can bypass out of habit, Burchatta Blocker gates distracting apps behind adaptive math challenges, irreversible time-locked blocks, and anti-tamper protections.

---

## Key Features

- **Math Unlock** — Intercepts launches of protected apps and requires solving a dynamically generated math problem before granting temporary access. Difficulty adapts over time based on your performance.
- **Irreversible Permanent Block (Hours / Days / Months)** — Lock selected apps for a chosen duration in **Hours** (1–23h), **Days** (1–30d), or **Months** (1–12m) with no early-cancel button until the timer expires.
- **No Nut Never (Adult Site Filter + Timer Lock)** — Optional mode locked for at least 1 week (up to 1 year) that filters adult websites via browser address bars (without blocking non-adult incognito browsing), guards Private DNS settings while active, and includes optional Cloudflare Family Private DNS (`family.cloudflare-dns.com`) guidance.
- **`ChallengeAntiCheatMatcher`** — Three-layer anti-cheat guard active during math challenges:
  1. Dynamic browser discovery via `ACTION_VIEW` (`https://example.com`)
  2. Explicit blocking of Search / Lens / Circle to Search, AI chatbots, and math-solver apps
  3. Keyword fallback matching on package names and calculator labels
- **App Info Anti-Tamper (`TamperDetector`)** — Detects attempts to open Burchatta Blocker's own **App Info** screen in Android Settings or HyperOS Security (`com.android.settings`, `com.miui.securitycenter`, `com.google.android.settings.intelligence`) to prevent force-stopping, clearing data, or uninstalling while protection is active.
- **Offline-First Cloud Sync (Optional)** — Uses Room locally with optional Supabase Auth & Postgres sync (`mathlock://auth/callback`) for account backup and reinstall recovery.

---

## Tech Stack

- **Language:** Kotlin (JVM 17)
- **UI:** Jetpack Compose + Material 3 + Navigation Compose
- **Local Persistence:** Room (with exported schemas & migrations), DataStore Preferences
- **Background & System Integration:** Android `AccessibilityService`, Foreground Keep-Alive Service, WorkManager
- **Cloud Sync (Optional):** Supabase (`auth-kt`, `postgrest-kt`), Ktor OkHttp, Kotlinx Serialization

---

## Download

> **Prebuilt APKs (Coming Soon):** Download the latest release APK from [GitHub Releases](../../releases).

---

## Screenshots

| Dashboard | Protected Apps | Math Challenge | Permanent Block |
| :---: | :---: | :---: | :---: |
| *Screenshot placeholder* | *Screenshot placeholder* | *Screenshot placeholder* | *Screenshot placeholder* |

---

## Building from Source

### Prerequisites

- Android Studio (latest stable) with Android SDK 36 / 37
- JDK 17

### Steps

1. **Clone the repository:**
   ```bash
   git clone https://github.com/<your-username>/<your-repo>.git
   cd <your-repo>
   ```

2. **Configure `local.properties`:**
   ```bash
   cp local.properties.example local.properties
   ```
   Open `local.properties` and set `sdk.dir` to your local Android SDK path.
   - `SUPABASE_URL` and `SUPABASE_ANON_KEY` are **optional**. Leave them blank to build and run the app in offline-only mode, or fill in your own Supabase project URL and publishable/anon key for cloud sync.

3. **Build & test:**
   - Open the project in **Android Studio**, or run from the command line:
   ```bash
   ./gradlew :app:testDebugUnitTest :app:assembleDebug
   ```
   On Windows PowerShell:
   ```powershell
   .\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
   ```

---

## Android 13+ Setup: "Allow Restricted Settings"

If you install Burchatta Blocker by sideloading an APK (outside Google Play), Android 13+ blocks the Accessibility Service toggle by default with a **"Restricted setting"** notice. To enable it:

1. Open **Settings → Apps → See all apps → Burchatta Blocker**.
2. Tap the **⋮** (three-dot menu) in the top-right corner.
3. Select **Allow restricted settings** and authenticate with your device PIN/biometrics.
4. Return to **Settings → Accessibility → Burchatta Blocker** and enable the service.

---

## License

This project is licensed under the MIT License — see the [LICENSE](LICENSE) file for details.
