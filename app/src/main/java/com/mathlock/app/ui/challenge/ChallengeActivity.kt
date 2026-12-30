package com.mathlock.app.ui.challenge

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mathlock.app.MathLockApplication
import com.mathlock.app.platform.accessibility.LockCoordinator
import com.mathlock.app.platform.accessibility.MathLockAccessibilityService
import com.mathlock.app.ui.theme.MathLockTheme

/**
 * Dedicated challenge Activity launched when a user opens a protected app.
 *
 * Declared with `excludeFromRecents="true"` and `launchMode="singleInstance"`.
 * Intercepts Back presses to send the user to the Home screen instead of
 * revealing the protected app underneath.
 */
class ChallengeActivity : ComponentActivity() {

    private var targetPackage: String? = null

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Prevent Circle to Search, Google Lens, screenshots, and screen readers from
        // capturing the active math challenge question off the screen.
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        disableActivityTransition()
        targetPackage = intent?.getStringExtra(EXTRA_TARGET_PACKAGE)
        targetPackage?.let { LockCoordinator.markChallengeStarted(it) }

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    navigateHome()
                }
            }
        )

        enableEdgeToEdge()
        val app = applicationContext as MathLockApplication
        val pkg = targetPackage

        setContent {
            MathLockTheme {
                val viewModel: ChallengeViewModel = viewModel(
                    key = "challenge_${pkg.orEmpty()}",
                    factory = ChallengeViewModel.Factory(
                        getOrCreateActiveQuestion = app.getOrCreateActiveQuestionUseCase,
                        submitAnswerUseCase = app.submitAnswerUseCase,
                        preferencesRepository = app.preferencesRepository,
                        difficultyAudioManager = app.difficultyAudioManager,
                        appLockStateRepository = app.appLockStateRepository,
                        targetPackage = pkg,
                        cloudSyncRepository = app.cloudSyncRepository
                    )
                )
                val unlockedPackage by viewModel.unlockedTargetPackage.collectAsState()
                val unlockedUntilEpochMs by viewModel.unlockedUntilEpochMs.collectAsState()
                val challengeTimedOut by viewModel.challengeTimedOut.collectAsState()

                LaunchedEffect(unlockedPackage) {
                    val toLaunch = unlockedPackage ?: return@LaunchedEffect
                    LockCoordinator.clearPendingChallenge()
                    LockCoordinator.markChallengeCleared()
                    MathLockAccessibilityService.markUnlockedForCurrentVisit(
                        packageName = toLaunch,
                        unlockedUntilEpochMs = unlockedUntilEpochMs
                    )
                    launchProtectedApp(toLaunch)
                    finish()
                }

                LaunchedEffect(challengeTimedOut) {
                    if (!challengeTimedOut) return@LaunchedEffect
                    LockCoordinator.clearPendingChallenge()
                    Toast.makeText(
                        applicationContext,
                        "Time's up! Try again when you're ready.",
                        Toast.LENGTH_SHORT
                    ).show()
                    navigateHome()
                }

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = MaterialTheme.colorScheme.background,
                    topBar = {
                        CenterAlignedTopAppBar(
                            title = {
                                Text(
                                    text = "MathLock challenge",
                                    style = MaterialTheme.typography.titleLarge
                                )
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.background,
                                titleContentColor = MaterialTheme.colorScheme.onBackground
                            )
                        )
                    }
                ) { innerPadding ->
                    ChallengeScreen(
                        viewModel = viewModel,
                        onGoHome = ::navigateHome,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        disableActivityTransition()
        val newTarget = intent.getStringExtra(EXTRA_TARGET_PACKAGE)
        if (!newTarget.isNullOrBlank() && newTarget != targetPackage) {
            targetPackage = newTarget
            LockCoordinator.markChallengeStarted(newTarget)
            recreate()
        }
    }

    private fun disableActivityTransition() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
                overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
            } else {
                @Suppress("DEPRECATION")
                overridePendingTransition(0, 0)
            }
        }
    }

    private fun navigateHome() {
        // Do NOT clear pendingChallengePackage here so minimizing ChallengeActivity
        // to open the Calculator still bounces the user back to their unsolved challenge.
        LockCoordinator.markChallengeCleared()
        MathLockAccessibilityService.markChallengeHidden()
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        runCatching { startActivity(homeIntent) }
        finish()
    }

    private fun launchProtectedApp(packageName: String) {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }
        if (launchIntent != null) {
            runCatching { startActivity(launchIntent) }
        }
    }

    override fun onDestroy() {
        MathLockAccessibilityService.markChallengeHidden()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_TARGET_PACKAGE = "com.mathlock.app.extra.TARGET_PACKAGE"
    }
}
