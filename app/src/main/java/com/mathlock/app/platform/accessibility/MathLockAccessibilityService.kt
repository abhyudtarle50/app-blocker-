package com.mathlock.app.platform.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import com.mathlock.app.MathLockApplication
import com.mathlock.app.domain.model.AppLockStatus
import com.mathlock.app.domain.model.NoNutNeverPolicy
import com.mathlock.app.domain.model.PermanentBlockPolicy
import com.mathlock.app.ui.blocked.PermanentBlockedActivity
import com.mathlock.app.ui.challenge.ChallengeActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Deterministic accessibility state machine for intercepting user-selected
 * protected apps and launching [ChallengeActivity].
 *
 * Privacy guarantee: window text (`rootInActiveWindow`) is inspected ONLY when:
 * 1. The active window strictly belongs to [TamperDetector.TAMPER_PACKAGES]
 *    (`com.android.settings`, `com.miui.securitycenter`,
 *    `com.google.android.settings.intelligence`) to detect attempts to tamper with
 *    Burchatta Blocker's own App Info screen (or Private DNS while No Nut Never is locked).
 * 2. The optional timer-locked No Nut Never mode is active AND the active window
 *    belongs to a browser package, in which case ONLY URL/address-bar nodes matching
 *    [NoNutNeverDetector.URL_BAR_VIEW_ID_TOKENS] are read to filter adult websites.
 * Messages, keystrokes, and non-browser app content are never read.
 */
class MathLockAccessibilityService : AccessibilityService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var protectedPackages: Set<String> = emptySet()

    @Volatile
    private var permanentBlockedApps: Map<String, Long> = emptyMap()

    @Volatile
    private var noNutNeverLockedUntilEpochMs: Long = 0L

    @Volatile
    private var shouldGuardAppInfo: Boolean = false

    @Volatile
    private var launcherPackages: Set<String> = setOf(MIUI_HOME_PACKAGE)

    @Volatile
    private var imePackages: Set<String> = emptySet()

    private val lastTamperActionMs = AtomicLong(0L)
    private val lastTamperToastMs = AtomicLong(0L)
    private val lastTamperContentCheckMs = AtomicLong(0L)
    private val lastCalculatorBlockedMs = AtomicLong(0L)
    private val lastCalculatorToastMs = AtomicLong(0L)
    private val lastAdultSiteCheckMs = AtomicLong(0L)
    private val lastAdultSiteBlockActionMs = AtomicLong(0L)
    private val lastAdultSiteToastMs = AtomicLong(0L)

    @Volatile
    private var tamperFallbackRunnable: Runnable? = null

    @Volatile
    private var currentForegroundProtectedPkg: String? = null

    private var unlockExpiryJob: Job? = null

    private val calculatorCache = ConcurrentHashMap<String, Boolean>()

    private val packageChangeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            launcherPackages = resolveLauncherPackages()
            imePackages = resolveImePackages()
            ChallengeAntiCheatMatcher.refreshInstalledBrowsers(
                packageManager = packageManager,
                excludedPackageName = packageName
            )
            calculatorCache.clear()
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        Log.d(TAG, "onServiceConnected")
        ProtectionKeepAliveService.start(this)
        launcherPackages = resolveLauncherPackages()
        imePackages = resolveImePackages()
        ChallengeAntiCheatMatcher.refreshInstalledBrowsers(
            packageManager = packageManager,
            excludedPackageName = packageName
        )
        runCatching {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REPLACED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addDataScheme("package")
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(packageChangeReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                registerReceiver(packageChangeReceiver, filter)
            }
        }

        val app = applicationContext as MathLockApplication
        app.permissionHealthChecker.refresh()

        serviceScope.launch {
            runCatching {
                assets.open(ADULT_DOMAINS_ASSET).use { stream ->
                    NoNutNeverDetector.loadDomains(stream)
                }
                Log.d(TAG, "Loaded ${NoNutNeverDetector.getLoadedDomainCount()} adult domains")
            }.onFailure { error ->
                Log.e(TAG, "Failed to load $ADULT_DOMAINS_ASSET", error)
            }
        }

        serviceScope.launch {
            app.protectedAppsRepository.observeProtectedPackages().collectLatest { packages ->
                protectedPackages = packages
                shouldGuardAppInfo = TamperDetector.shouldGuardAppInfo(
                    protectedPackages = packages,
                    permanentBlockedApps = permanentBlockedApps,
                    noNutNeverLockedUntilEpochMs = noNutNeverLockedUntilEpochMs
                )
            }
        }
        serviceScope.launch {
            app.preferencesRepository.observePermanentBlockedApps().collectLatest { blocked ->
                permanentBlockedApps = blocked
                shouldGuardAppInfo = TamperDetector.shouldGuardAppInfo(
                    protectedPackages = protectedPackages,
                    permanentBlockedApps = blocked,
                    noNutNeverLockedUntilEpochMs = noNutNeverLockedUntilEpochMs
                )
            }
        }
        serviceScope.launch {
            app.preferencesRepository.observeNoNutNeverLockedUntilEpochMs().collectLatest { untilMs ->
                noNutNeverLockedUntilEpochMs = untilMs
                shouldGuardAppInfo = TamperDetector.shouldGuardAppInfo(
                    protectedPackages = protectedPackages,
                    permanentBlockedApps = permanentBlockedApps,
                    noNutNeverLockedUntilEpochMs = untilMs
                )
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val eventType = event.eventType
        val pkg = event.packageName?.toString()
        if (pkg.isNullOrBlank()) return

        if (eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            val isTamperContentCandidate =
                (shouldGuardAppInfo || isNoNutNeverActive()) &&
                    !LockCoordinator.isTemporarySettingsAccessAllowed() &&
                    TamperDetector.isTamperPackage(pkg)
            val isBrowserContentCandidate =
                isNoNutNeverActive() &&
                    NoNutNeverDetector.isBrowserPackage(
                        packageName = pkg,
                        ownPackageName = packageName,
                        launcherPackages = launcherPackages,
                        imePackages = imePackages
                    )
            if (!isTamperContentCandidate && !isBrowserContentCandidate) {
                return
            }
        } else if (eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            return
        }

        if (pkg == packageName) {
            if (eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                cancelPendingTamperFallback()
                LockCoordinator.clearTemporarySettingsAccess()
            }
            return
        }

        // Ignore SystemUI, permission dialogs, and soft keyboards/IMEs so they never trigger blockers
        // or wipe the currently unlocked protected app session.
        if (isSystemUiOrOverlayPackage(pkg) || pkg in imePackages) {
            return
        }

        // PRIORITY 1: Burchatta Blocker App Info Anti-Tamper
        // (ACTIVE whenever >= 1 Math Protected OR Permanent Block app is active).
        if (TamperDetector.isTamperPackage(pkg)) {
            if (eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                // Always inspect the very first content update after a Settings screen transition.
                lastTamperContentCheckMs.set(0L)
            }
            if (!shouldGuardAppInfo && !isNoNutNeverActive()) {
                Log.d(TAG, "TAMPER_SKIP reason=no_protected_or_permanent_blocked_apps")
            } else if (LockCoordinator.isTemporarySettingsAccessAllowed()) {
                Log.d(TAG, "TAMPER_SKIP reason=allowed_settings_access")
            } else {
                val tamperReason = evaluateActiveTamperWindow(eventType, pkg)
                if (tamperReason != TamperReason.NONE) {
                    handleTamperAttempt(pkg, tamperReason)
                    return
                }
            }
            if (eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
                return
            }
            cancelPendingTamperFallback()
            if (LockCoordinator.hasActiveChallenge()) {
                return
            }
        } else if (eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            cancelPendingTamperFallback()
        }

        // Never fire Priority 2 / 2.5 / 3 blockers when the foreground window is the launcher.
        val isLauncher = pkg in launcherPackages
        val activeWindowPkg = peekActiveWindowPackage()
        if (activeWindowPkg != null && activeWindowPkg != pkg) {
            // Stale/background window-state event while another window (e.g. Home/SystemUI/IME) is active.
            return
        }

        // PRIORITY 2: Calculator / Google Search / Lens / Assistant Bounce-Back (Active Challenge Only).
        val pendingTarget = LockCoordinator.pendingChallengePackage
        if (!isLauncher && pendingTarget != null && isSolverOrCalculatorApp(pkg)) {
            val app = applicationContext as MathLockApplication
            serviceScope.launch {
                val nowWallMs = System.currentTimeMillis()
                val deadline = LockCoordinator.pendingChallengeDeadlineEpochMs.takeIf { it > 0L }
                    ?: runCatching {
                        app.preferencesRepository.getChallengeDeadlineEpochMs(pendingTarget)
                    }.getOrDefault(0L)
                val isSessionActive = deadline > nowWallMs ||
                    (deadline == 0L && LockCoordinator.challengeCurrentlyVisible)
                if (isSessionActive) {
                    val currentActivePkg = peekActiveWindowPackage()
                    if (currentActivePkg != null && currentActivePkg != pkg) {
                        Log.d(TAG, "SKIP_STALE_CALCULATOR pkg=$pkg active=$currentActivePkg")
                        return@launch
                    }
                    handleCalculatorBlocked(pkg, pendingTarget)
                } else {
                    Log.d(TAG, "ALLOW_CALCULATOR_EXPIRED pkg=$pkg target=$pendingTarget")
                    LockCoordinator.clearPendingChallenge()
                    runCatching {
                        app.preferencesRepository.clearChallengeDeadline(pendingTarget)
                    }
                }
            }
            return
        }

        // PRIORITY 2.5: Permanent Block (No Math Challenge — takes priority over Math Challenge).
        val permanentUntilMs = if (isLauncher) 0L else (permanentBlockedApps[pkg] ?: 0L)
        if (permanentUntilMs > 0L) {
            val nowWallMs = System.currentTimeMillis()
            if (PermanentBlockPolicy.isActivelyBlocked(permanentUntilMs, nowWallMs)) {
                handlePermanentBlocked(pkg, permanentUntilMs)
                return
            } else {
                val app = applicationContext as MathLockApplication
                serviceScope.launch {
                    runCatching { app.preferencesRepository.clearPermanentBlock(pkg) }
                }
            }
        }

        // PRIORITY 2.75: No Nut Never adult-website filter (browser URL-bar only; incognito-only allowed).
        if (!isLauncher &&
            isNoNutNeverActive() &&
            NoNutNeverDetector.isBrowserPackage(
                packageName = pkg,
                ownPackageName = packageName,
                launcherPackages = launcherPackages,
                imePackages = imePackages
            )
        ) {
            if (eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                lastAdultSiteCheckMs.set(0L)
            }
            val blockedHost = detectBlockedAdultHostInActiveBrowser(eventType, pkg)
            if (blockedHost != null) {
                handleAdultSiteBlocked(pkg, blockedHost)
                return
            }
            if (eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
                return
            }
        } else if (eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            return
        }

        val isProtected = !isLauncher && pkg in protectedPackages

        // PRIORITY 4: Everything Else (Launcher or any non-protected app resets visit state).
        if (!isProtected) {
            handleNonProtectedReset(pkg)
            return
        }

        // PRIORITY 3: Protected App Enforcement (Per-App Isolated State).

        // User just solved the challenge for this visit and is within their real-time unlock window.
        if (pkg == unlockedPackageForCurrentVisit) {
            currentForegroundProtectedPkg = pkg
            val untilMs = unlockedUntilEpochMsForVisit
            if (untilMs > System.currentTimeMillis()) {
                scheduleUnlockExpiry(pkg, untilMs)
                return
            }
            unlockedPackageForCurrentVisit = null
            unlockedUntilEpochMsForVisit = 0L
        }

        val now = SystemClock.elapsedRealtime()
        if (challengeCurrentlyVisible &&
            pkg == lastHandledPackage &&
            (now - lastHandledTimeMs) < BURST_DEBOUNCE_MS
        ) {
            return
        }

        lastHandledPackage = pkg
        lastHandledTimeMs = now
        currentForegroundProtectedPkg = pkg

        val app = applicationContext as MathLockApplication
        serviceScope.launch {
            val status = runCatching { app.appLockStateRepository.getStatus(pkg) }
                .getOrDefault(AppLockStatus.ChallengeRequired(failedAttemptsInSession = 0))

            if (status is AppLockStatus.Allowed) {
                unlockedPackageForCurrentVisit = pkg
                unlockedUntilEpochMsForVisit = status.unlockedUntilEpochMs
                scheduleUnlockExpiry(pkg, status.unlockedUntilEpochMs)
                Log.d(TAG, "ALLOW_UNLOCKED pkg=$pkg until=${status.unlockedUntilEpochMs}")
                return@launch
            }

            // Guard against the user leaving the protected app while the DB lookup ran.
            if (currentForegroundProtectedPkg != pkg) {
                Log.d(TAG, "SKIP_STALE_INTERCEPT pkg=$pkg foreground=$currentForegroundProtectedPkg")
                return@launch
            }
            val currentActivePkg = peekActiveWindowPackage()
            if (currentActivePkg != null && currentActivePkg != pkg) {
                Log.d(TAG, "SKIP_STALE_INTERCEPT_ACTIVE pkg=$pkg active=$currentActivePkg")
                return@launch
            }

            unlockExpiryJob?.cancel()
            challengeCurrentlyVisible = true
            LockCoordinator.challengeCurrentlyVisible = true
            LockCoordinator.markChallengeStarted(pkg)

            if (status is AppLockStatus.ChallengeRequired) {
                LockCoordinator.startPendingChallenge(pkg)
            } else if (status is AppLockStatus.LockedOut &&
                LockCoordinator.pendingChallengePackage == pkg
            ) {
                LockCoordinator.clearPendingChallenge()
            }

            Log.d(TAG, "INTERCEPT pkg=$pkg status=$status")
            ignoreHomeUntilMs = System.currentTimeMillis() + HOME_ECHO_IGNORE_MS
            performGlobalAction(GLOBAL_ACTION_HOME)

            val launchIntent = Intent(this@MathLockAccessibilityService, ChallengeActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(ChallengeActivity.EXTRA_TARGET_PACKAGE, pkg)
            }
            mainHandler.postDelayed({
                if (currentForegroundProtectedPkg != pkg) {
                    challengeCurrentlyVisible = false
                    LockCoordinator.challengeCurrentlyVisible = false
                    return@postDelayed
                }
                try {
                    startActivity(launchIntent)
                } catch (e: Exception) {
                    challengeCurrentlyVisible = false
                    LockCoordinator.challengeCurrentlyVisible = false
                    Log.e(TAG, "Failed to launch ChallengeActivity for $pkg", e)
                }
            }, CHALLENGE_LAUNCH_DELAY_MS)
        }
    }

    private fun handleNonProtectedReset(pkg: String) {
        if (pkg in launcherPackages) {
            val nowWallMs = System.currentTimeMillis()
            if (nowWallMs < ignoreHomeUntilMs || challengeCurrentlyVisible) {
                Log.d(TAG, "IGNORE_HOME_ECHO pkg=$pkg")
                return
            }
        }
        lastHandledPackage = null
        unlockedPackageForCurrentVisit = null
        unlockedUntilEpochMsForVisit = 0L
        currentForegroundProtectedPkg = null
        unlockExpiryJob?.cancel()
        unlockExpiryJob = null
        LockCoordinator.markChallengeCleared()
        Log.d(TAG, "RESET_HOME_OR_OTHER pkg=$pkg")
    }

    private fun isSystemUiOrOverlayPackage(targetPackage: String): Boolean =
        targetPackage == LockCoordinator.SYSTEM_UI_PACKAGE ||
            targetPackage == MIUI_SYSTEM_UI_PACKAGE ||
            targetPackage == PERMISSION_CONTROLLER_PACKAGE

    private fun isSolverOrCalculatorApp(targetPackage: String): Boolean {
        if (targetPackage == packageName ||
            isSystemUiOrOverlayPackage(targetPackage) ||
            targetPackage in TamperDetector.TAMPER_PACKAGES ||
            targetPackage in launcherPackages ||
            targetPackage in imePackages
        ) {
            return false
        }
        if (ChallengeAntiCheatMatcher.isBlockedDuringChallenge(
                packageName = targetPackage,
                ownPackageName = packageName,
                launcherPackages = launcherPackages,
                imePackages = imePackages
            )
        ) {
            return true
        }
        calculatorCache[targetPackage]?.let { return it }

        val label = runCatching {
            val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getApplicationInfo(
                    targetPackage,
                    PackageManager.ApplicationInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.getApplicationInfo(targetPackage, 0)
            }
            packageManager.getApplicationLabel(appInfo).toString()
        }.getOrNull()

        val result = ChallengeAntiCheatMatcher.isBlockedDuringChallenge(
            packageName = targetPackage,
            appLabel = label,
            ownPackageName = packageName,
            launcherPackages = launcherPackages,
            imePackages = imePackages
        )
        calculatorCache[targetPackage] = result
        return result
    }

    private fun handlePermanentBlocked(pkg: String, untilEpochMs: Long) {
        val now = SystemClock.elapsedRealtime()
        if (pkg == lastHandledPackage && (now - lastHandledTimeMs) < BURST_DEBOUNCE_MS) {
            return
        }
        lastHandledPackage = pkg
        lastHandledTimeMs = now
        ignoreHomeUntilMs = System.currentTimeMillis() + HOME_ECHO_IGNORE_MS

        val displayName = runCatching {
            val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                packageManager.getApplicationInfo(pkg, 0)
            }
            packageManager.getApplicationLabel(appInfo).toString()
        }.getOrDefault(pkg)

        Log.d(TAG, "PERMANENT_BLOCK pkg=$pkg until=$untilEpochMs")
        performGlobalAction(GLOBAL_ACTION_HOME)

        val blockedIntent = Intent(this, PermanentBlockedActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(PermanentBlockedActivity.EXTRA_TARGET_PACKAGE, pkg)
            putExtra(PermanentBlockedActivity.EXTRA_DISPLAY_NAME, displayName)
            putExtra(PermanentBlockedActivity.EXTRA_BLOCKED_UNTIL_EPOCH_MS, untilEpochMs)
        }
        mainHandler.postDelayed({
            runCatching { startActivity(blockedIntent) }
                .onFailure { Log.e(TAG, "Failed to launch PermanentBlockedActivity for $pkg", it) }
        }, CHALLENGE_LAUNCH_DELAY_MS)
    }

    private fun handleCalculatorBlocked(sourcePkg: String, targetPkg: String) {
        val now = SystemClock.elapsedRealtime()
        if (!tryAcquireDebounce(lastCalculatorBlockedMs, now, CALCULATOR_DEBOUNCE_MS)) {
            Log.d(TAG, "SKIP_CALCULATOR_DEBOUNCE pkg=$sourcePkg")
            return
        }
        ignoreHomeUntilMs = System.currentTimeMillis() + HOME_ECHO_IGNORE_MS

        Log.d(TAG, "BOUNCE_CALC_TO_CHALLENGE pkg=$sourcePkg target=$targetPkg")

        lastHandledPackage = targetPkg
        lastHandledTimeMs = now
        challengeCurrentlyVisible = true
        LockCoordinator.challengeCurrentlyVisible = true

        val bounceIntent = Intent(this, ChallengeActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            putExtra(ChallengeActivity.EXTRA_TARGET_PACKAGE, targetPkg)
        }
        try {
            startActivity(bounceIntent)
        } catch (e: Exception) {
            challengeCurrentlyVisible = false
            LockCoordinator.challengeCurrentlyVisible = false
            Log.e(TAG, "Failed to bounce back to ChallengeActivity for $targetPkg", e)
        }
        if (tryAcquireDebounce(lastCalculatorToastMs, now, TOAST_DEBOUNCE_MS)) {
            mainHandler.post {
                Toast.makeText(
                    applicationContext,
                    "Finish your challenge before opening browsers or AI apps.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        Log.d(TAG, "onUnbind")
        cancelPendingTamperFallback()
        ProtectionKeepAliveService.stop(this)
        return super.onUnbind(intent)
    }

    override fun onInterrupt() {
        // No long-running feedback loops to interrupt.
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(packageChangeReceiver) }
        cancelPendingTamperFallback()
        mainHandler.removeCallbacksAndMessages(null)
        unlockExpiryJob?.cancel()
        calculatorCache.clear()
        serviceScope.cancel()
        ProtectionKeepAliveService.stop(this)
        (applicationContext as? MathLockApplication)?.permissionHealthChecker?.refresh()
        super.onDestroy()
    }

    private fun peekActiveWindowPackage(): String? {
        val root = runCatching { rootInActiveWindow }.getOrNull() ?: return null
        return try {
            root.packageName?.toString()
        } finally {
            recycleNode(root)
        }
    }

    private data class TamperScreenSnapshot(
        val texts: List<String>,
        val headerTexts: List<String>,
        val isMultiAppList: Boolean
    )

    private enum class TamperReason {
        NONE,
        APP_INFO,
        PRIVATE_DNS
    }

    private fun isNoNutNeverActive(): Boolean =
        NoNutNeverPolicy.isActivelyLocked(noNutNeverLockedUntilEpochMs, System.currentTimeMillis())

    /**
     * Strictly checks the actual active foreground window (`rootInActiveWindow`),
     * never falling back to `event.source` or stale/null windows.
     */
    private fun evaluateActiveTamperWindow(eventType: Int, eventPkg: String): TamperReason {
        if (eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            val now = SystemClock.elapsedRealtime()
            if (!tryAcquireDebounce(lastTamperContentCheckMs, now, TAMPER_CONTENT_CHECK_THROTTLE_MS)) {
                return TamperReason.NONE
            }
        }

        val root = runCatching { rootInActiveWindow }.getOrNull() ?: return TamperReason.NONE
        return try {
            val rootPkg = root.packageName?.toString()
            val guardEnabled = shouldGuardAppInfo || isNoNutNeverActive()
            if (!LockCoordinator.canInspectForAppInfoTamper(
                    eventType = eventType,
                    eventPackageName = eventPkg,
                    activeWindowPackageName = rootPkg,
                    shouldGuardAppInfo = guardEnabled,
                    ownPackageName = packageName,
                    launcherPackages = launcherPackages,
                    imePackages = imePackages
                )
            ) {
                return TamperReason.NONE
            }

            val snapshot = collectScreenSnapshot(root)
            if (shouldGuardAppInfo &&
                TamperDetector.isTamperScreen(
                    texts = snapshot.texts,
                    headerTexts = snapshot.headerTexts,
                    isMultiAppList = snapshot.isMultiAppList
                )
            ) {
                return TamperReason.APP_INFO
            }
            if (isNoNutNeverActive() && TamperDetector.isPrivateDnsSettingsScreen(snapshot.texts)) {
                return TamperReason.PRIVATE_DNS
            }
            TamperReason.NONE
        } finally {
            recycleNode(root)
        }
    }

    private fun shouldBlockActiveTamperWindow(eventType: Int, eventPkg: String): Boolean =
        evaluateActiveTamperWindow(eventType, eventPkg) != TamperReason.NONE

    /**
     * Inspects ONLY browser address/URL-bar nodes matching [NoNutNeverDetector.URL_BAR_VIEW_ID_TOKENS]
     * from the verified foreground browser window.
     */
    private fun detectBlockedAdultHostInActiveBrowser(eventType: Int, eventPkg: String): String? {
        if (eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            val now = SystemClock.elapsedRealtime()
            if (!tryAcquireDebounce(lastAdultSiteCheckMs, now, ADULT_SITE_CHECK_THROTTLE_MS)) {
                return null
            }
        }

        val root = runCatching { rootInActiveWindow }.getOrNull() ?: return null
        return try {
            val rootPkg = root.packageName?.toString()
            if (rootPkg != eventPkg) {
                return null
            }
            val urlBarTexts = collectBrowserUrlBarTexts(root)
            if (urlBarTexts.isEmpty()) {
                return null
            }
            NoNutNeverDetector.findBlockedHost(urlBarTexts)
        } finally {
            recycleNode(root)
        }
    }

    private fun collectBrowserUrlBarTexts(root: AccessibilityNodeInfo): List<String> {
        val urlTexts = ArrayList<String>(4)
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        queue.add(root to 0)
        var inspected = 0

        try {
            while (queue.isNotEmpty() && inspected < NoNutNeverDetector.MAX_URL_BAR_INSPECTED_NODES) {
                val (node, depth) = queue.removeFirst()
                val ownsNode = node !== root
                inspected++

                try {
                    if (NoNutNeverDetector.isUrlBarNode(node.viewIdResourceName)) {
                        node.text?.toString()?.takeIf { it.isNotBlank() }?.let(urlTexts::add)
                        node.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let(urlTexts::add)
                    }

                    if (depth < NoNutNeverDetector.MAX_URL_BAR_TREE_DEPTH) {
                        val childCount = node.childCount
                        for (i in 0 until childCount) {
                            if (inspected + queue.size >= NoNutNeverDetector.MAX_URL_BAR_INSPECTED_NODES) break
                            val child = node.getChild(i) ?: continue
                            queue.add(child to (depth + 1))
                        }
                    }
                } finally {
                    if (ownsNode) {
                        recycleNode(node)
                    }
                }
            }
        } finally {
            while (queue.isNotEmpty()) {
                val (remaining, _) = queue.removeFirst()
                if (remaining !== root) {
                    recycleNode(remaining)
                }
            }
        }
        return urlTexts
    }

    private fun handleAdultSiteBlocked(browserPkg: String, blockedHost: String) {
        val now = SystemClock.elapsedRealtime()
        if (!tryAcquireDebounce(lastAdultSiteBlockActionMs, now, ADULT_SITE_ACTION_DEBOUNCE_MS)) {
            return
        }
        Log.d(TAG, "NO_NUT_NEVER_BLOCK pkg=$browserPkg host=$blockedHost")
        ignoreHomeUntilMs = System.currentTimeMillis() + HOME_ECHO_IGNORE_MS
        performGlobalAction(GLOBAL_ACTION_BACK)

        if (tryAcquireDebounce(lastAdultSiteToastMs, now, TOAST_DEBOUNCE_MS)) {
            mainHandler.post {
                Toast.makeText(
                    applicationContext,
                    "Blocked adult site (No Nut Never is active).",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        mainHandler.postDelayed({
            val activePkg = peekActiveWindowPackage()
            if (activePkg != null && activePkg !in launcherPackages && activePkg != packageName) {
                performGlobalAction(GLOBAL_ACTION_HOME)
            }
        }, ADULT_SITE_HOME_DELAY_MS)
    }

    /**
     * BFS over [root]'s descendants. The caller owns [root] and must recycle it;
     * this helper recycles every child node it retrieves via `getChild(i)`.
     */
    private fun collectScreenSnapshot(root: AccessibilityNodeInfo): TamperScreenSnapshot {
        val texts = ArrayList<String>(TamperDetector.MAX_INSPECTED_NODES)
        val headerTexts = ArrayList<String>(16)
        val rootBounds = Rect()
        runCatching { root.getBoundsInScreen(rootBounds) }
        val headerCutoffY = if (rootBounds.height() > 0) {
            rootBounds.top + (rootBounds.height() * 45) / 100
        } else {
            Int.MIN_VALUE
        }
        val nodeBounds = Rect()

        var isMultiAppList = false
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        queue.add(root to 0)
        var inspected = 0

        try {
            while (queue.isNotEmpty() && inspected < TamperDetector.MAX_INSPECTED_NODES) {
                val (node, depth) = queue.removeFirst()
                val ownsNode = node !== root
                inspected++

                try {
                    val className = node.className?.toString().orEmpty()
                    if (!isMultiAppList && isListContainerClass(className)) {
                        val rowCount = runCatching { node.collectionInfo?.rowCount ?: 0 }.getOrDefault(0)
                        if (rowCount >= TamperDetector.MULTI_APP_LIST_MIN_ROW_COUNT) {
                            isMultiAppList = true
                            break
                        }
                    }

                    val textStr = node.text?.toString()?.takeIf { it.isNotBlank() }
                    val descStr = node.contentDescription?.toString()?.takeIf { it.isNotBlank() }

                    if (textStr != null || descStr != null) {
                        val viewId = node.viewIdResourceName?.lowercase().orEmpty()
                        val isHeaderId = isExplicitHeaderViewId(viewId)
                        val isInHeaderBounds = if (headerCutoffY != Int.MIN_VALUE) {
                            runCatching {
                                node.getBoundsInScreen(nodeBounds)
                                nodeBounds.bottom in (rootBounds.top + 1)..headerCutoffY
                            }.getOrDefault(false)
                        } else {
                            false
                        }
                        val isHeaderNode = isHeaderId || isInHeaderBounds

                        if (textStr != null) {
                            texts.add(textStr)
                            if (isHeaderNode) headerTexts.add(textStr)
                        }
                        if (descStr != null) {
                            texts.add(descStr)
                            if (isHeaderNode) headerTexts.add(descStr)
                        }
                    }

                    if (depth < TamperDetector.MAX_TREE_DEPTH) {
                        val childCount = node.childCount
                        for (i in 0 until childCount) {
                            if (inspected + queue.size >= TamperDetector.MAX_INSPECTED_NODES) break
                            val child = node.getChild(i) ?: continue
                            queue.add(child to (depth + 1))
                        }
                    }
                } finally {
                    if (ownsNode) {
                        recycleNode(node)
                    }
                }
            }
        } finally {
            while (queue.isNotEmpty()) {
                val (remaining, _) = queue.removeFirst()
                if (remaining !== root) {
                    recycleNode(remaining)
                }
            }
        }

        return TamperScreenSnapshot(
            texts = texts,
            headerTexts = headerTexts,
            isMultiAppList = isMultiAppList
        )
    }

    private fun isListContainerClass(className: String): Boolean =
        className.contains("RecyclerView", ignoreCase = true) ||
            className.contains("ListView", ignoreCase = true) ||
            className.contains("GridView", ignoreCase = true)

    private fun isExplicitHeaderViewId(lowerViewId: String): Boolean =
        lowerViewId.contains("entity_header_title") ||
            lowerViewId.contains("app_name") ||
            lowerViewId.contains("pkg_name") ||
            lowerViewId.contains("app_title") ||
            lowerViewId.contains("action_bar_title")

    private fun recycleNode(node: AccessibilityNodeInfo?) {
        if (node != null && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            @Suppress("DEPRECATION")
            runCatching { node.recycle() }
        }
    }

    private fun cancelPendingTamperFallback() {
        val pending = tamperFallbackRunnable ?: return
        mainHandler.removeCallbacks(pending)
        tamperFallbackRunnable = null
    }

    private fun tryAcquireDebounce(lastMs: AtomicLong, nowMs: Long, windowMs: Long): Boolean {
        while (true) {
            val prev = lastMs.get()
            if (prev != 0L && (nowMs - prev) < windowMs) {
                return false
            }
            if (lastMs.compareAndSet(prev, nowMs)) {
                return true
            }
        }
    }

    private fun handleTamperAttempt(
        sourcePkg: String,
        reason: TamperReason = TamperReason.APP_INFO
    ) {
        val now = SystemClock.elapsedRealtime()
        if (!tryAcquireDebounce(lastTamperActionMs, now, TAMPER_ACTION_DEBOUNCE_MS)) {
            Log.d(TAG, "TAMPER_DEBOUNCE pkg=$sourcePkg")
            return
        }

        val nowWallMs = System.currentTimeMillis()
        val pendingTarget = LockCoordinator.pendingChallengePackage
        val deadline = LockCoordinator.pendingChallengeDeadlineEpochMs

        if (reason == TamperReason.APP_INFO &&
            pendingTarget != null &&
            (deadline > nowWallMs || (deadline == 0L && LockCoordinator.challengeCurrentlyVisible))
        ) {
            // Case B: Active challenge session — bounce straight back to ChallengeActivity immediately.
            cancelPendingTamperFallback()
            Log.d(TAG, "TAMPER_BOUNCE_TO_CHALLENGE pkg=$sourcePkg target=$pendingTarget")
            lastHandledPackage = pendingTarget
            lastHandledTimeMs = now
            challengeCurrentlyVisible = true
            LockCoordinator.challengeCurrentlyVisible = true

            val bounceIntent = Intent(this@MathLockAccessibilityService, ChallengeActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
                putExtra(ChallengeActivity.EXTRA_TARGET_PACKAGE, pendingTarget)
            }
            val shouldShowToast = tryAcquireDebounce(lastTamperToastMs, now, TOAST_DEBOUNCE_MS)
            mainHandler.post {
                if (shouldShowToast) {
                    Toast.makeText(
                        applicationContext,
                        "Solve the challenge first — you can't cheat if you have to clear GATE exam!",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                try {
                    startActivity(bounceIntent)
                } catch (e: Exception) {
                    challengeCurrentlyVisible = false
                    LockCoordinator.challengeCurrentlyVisible = false
                    Log.e(TAG, "Failed to bounce back to ChallengeActivity for $pendingTarget", e)
                }
            }
            return
        }

        // Case A: Exit App Info / Private DNS immediately with zero coroutine/DB wait.
        if (reason == TamperReason.APP_INFO && pendingTarget != null) {
            LockCoordinator.clearPendingChallenge()
            val app = applicationContext as MathLockApplication
            serviceScope.launch {
                runCatching { app.preferencesRepository.clearChallengeDeadline(pendingTarget) }
            }
        }
        val toastMessage = if (reason == TamperReason.PRIVATE_DNS) {
            "Private DNS is locked while No Nut Never is active."
        } else {
            "App Info is locked while protection is active."
        }
        Log.d(TAG, "TAMPER_EXIT reason=$reason pkg=$sourcePkg")
        performGlobalAction(GLOBAL_ACTION_BACK)
        if (tryAcquireDebounce(lastTamperToastMs, now, TOAST_DEBOUNCE_MS)) {
            mainHandler.post {
                Toast.makeText(
                    applicationContext,
                    toastMessage,
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
        cancelPendingTamperFallback()
        val fallback = Runnable {
            tamperFallbackRunnable = null
            if ((!shouldGuardAppInfo && !isNoNutNeverActive()) ||
                LockCoordinator.isTemporarySettingsAccessAllowed()
            ) {
                return@Runnable
            }
            if (shouldBlockActiveTamperWindow(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, sourcePkg)) {
                Log.d(TAG, "TAMPER_FALLBACK_HOME pkg=$sourcePkg")
                performGlobalAction(GLOBAL_ACTION_HOME)
            }
        }
        tamperFallbackRunnable = fallback
        mainHandler.postDelayed(fallback, TAMPER_HOME_FALLBACK_DELAY_MS)
    }

    private fun scheduleUnlockExpiry(pkg: String, unlockedUntilEpochMs: Long) {
        val remainingMs = (unlockedUntilEpochMs - System.currentTimeMillis()).coerceAtLeast(0L)
        unlockExpiryJob?.cancel()
        unlockExpiryJob = serviceScope.launch {
            if (remainingMs > 0L) {
                delay(remainingMs)
            }
            if (currentForegroundProtectedPkg == pkg) {
                val activePkg = peekActiveWindowPackage()
                if (activePkg != null && activePkg != pkg && activePkg !in imePackages) {
                    Log.d(TAG, "UNLOCK_EXPIRED_SKIP_BACKGROUND pkg=$pkg active=$activePkg")
                    return@launch
                }
                Log.d(TAG, "UNLOCK_EXPIRED_AUTO_EXIT pkg=$pkg")
                unlockedPackageForCurrentVisit = null
                unlockedUntilEpochMsForVisit = 0L
                lastHandledPackage = null
                currentForegroundProtectedPkg = null
                LockCoordinator.clearPendingChallenge()
                val app = applicationContext as MathLockApplication
                runCatching { app.appLockStateRepository.clearUnlock(pkg) }
                runCatching { app.preferencesRepository.clearChallengeDeadline(pkg) }
                performGlobalAction(GLOBAL_ACTION_HOME)
            }
        }
    }

    private fun resolveImePackages(): Set<String> = runCatching {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            ?: return@runCatching emptySet()
        imm.enabledInputMethodList.mapNotNull { it.packageName }.toSet()
    }.getOrDefault(emptySet())

    private fun resolveLauncherPackages(): Set<String> {
        val packages = mutableSetOf(MIUI_HOME_PACKAGE)
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
        }
        val resolved = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.queryIntentActivities(
                    homeIntent,
                    PackageManager.ResolveInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.queryIntentActivities(homeIntent, 0)
            }
        }.getOrDefault(emptyList())
        resolved.mapNotNullTo(packages) { it.activityInfo?.packageName }
        return packages
    }

    companion object {
        private const val TAG = "MathLockA11y"
        private const val ADULT_DOMAINS_ASSET = "adult_domains.txt"
        private const val MIUI_HOME_PACKAGE = "com.miui.home"
        private const val MIUI_SYSTEM_UI_PACKAGE = "com.miui.systemui"
        private const val PERMISSION_CONTROLLER_PACKAGE = "com.android.permissioncontroller"
        private const val BURST_DEBOUNCE_MS = 1_500L
        private const val TOAST_DEBOUNCE_MS = 2_000L
        private const val TAMPER_ACTION_DEBOUNCE_MS = 1_000L
        private const val TAMPER_CONTENT_CHECK_THROTTLE_MS = 120L
        private const val TAMPER_HOME_FALLBACK_DELAY_MS = 300L
        private const val ADULT_SITE_CHECK_THROTTLE_MS = 150L
        private const val ADULT_SITE_ACTION_DEBOUNCE_MS = 700L
        private const val ADULT_SITE_HOME_DELAY_MS = 120L
        private const val CALCULATOR_DEBOUNCE_MS = 1_000L
        private const val HOME_ECHO_IGNORE_MS = 800L
        private const val CHALLENGE_LAUNCH_DELAY_MS = 80L

        private val CALCULATOR_PACKAGE_TOKENS = listOf(
            "calculator",
            ".calc",
            "_calc",
            "calci"
        )

        internal val SOLVER_ASSISTANT_PACKAGES: Set<String> = setOf(
            "com.google.android.googlequicksearchbox",
            "com.google.ar.lens",
            "com.google.android.apps.bard",
            "com.google.android.apps.googleassistant"
        )

        internal fun matchesCalculatorApp(packageName: String, appLabel: String?): Boolean {
            val lowerPkg = packageName.lowercase()
            if (CALCULATOR_PACKAGE_TOKENS.any { token -> lowerPkg.contains(token) }) {
                return true
            }
            return appLabel?.lowercase()?.contains("calculator") == true
        }

        internal fun matchesCalculatorOrSolver(packageName: String, appLabel: String?): Boolean =
            ChallengeAntiCheatMatcher.isBlockedDuringChallenge(
                packageName = packageName,
                appLabel = appLabel
            )

        @Volatile
        private var lastHandledPackage: String? = null

        @Volatile
        private var lastHandledTimeMs: Long = 0L

        @Volatile
        private var unlockedPackageForCurrentVisit: String? = null

        @Volatile
        private var unlockedUntilEpochMsForVisit: Long = 0L

        @Volatile
        private var challengeCurrentlyVisible: Boolean = false

        @Volatile
        private var ignoreHomeUntilMs: Long = 0L

        fun markUnlockedForCurrentVisit(
            packageName: String,
            unlockedUntilEpochMs: Long = 0L
        ) {
            unlockedPackageForCurrentVisit = packageName
            unlockedUntilEpochMsForVisit = unlockedUntilEpochMs
            challengeCurrentlyVisible = false
            LockCoordinator.challengeCurrentlyVisible = false
            lastHandledPackage = packageName
            ignoreHomeUntilMs = 0L
            LockCoordinator.markChallengeCleared()
            LockCoordinator.clearPendingChallenge()
        }

        fun markChallengeHidden() {
            challengeCurrentlyVisible = false
            LockCoordinator.challengeCurrentlyVisible = false
        }
    }
}
