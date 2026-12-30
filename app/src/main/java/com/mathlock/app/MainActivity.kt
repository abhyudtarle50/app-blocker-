package com.mathlock.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.mathlock.app.data.remote.SupabaseProvider
import com.mathlock.app.domain.model.UserSettings
import io.github.jan.supabase.auth.handleDeeplinks
import com.mathlock.app.navigation.MathLockDestination
import com.mathlock.app.platform.permissions.SystemPermissionIntents
import com.mathlock.app.ui.appselection.ProtectedAppsScreen
import com.mathlock.app.ui.appselection.ProtectedAppsViewModel
import com.mathlock.app.ui.dashboard.DashboardScreen
import com.mathlock.app.ui.dashboard.DashboardViewModel
import com.mathlock.app.ui.onboarding.OnboardingSessionState
import com.mathlock.app.ui.onboarding.PermissionOnboardingScreen
import com.mathlock.app.ui.onboarding.PermissionSetupDialog
import com.mathlock.app.ui.onboarding.WelcomeScreen
import com.mathlock.app.ui.settings.AuthMode
import com.mathlock.app.ui.settings.SettingsScreen
import com.mathlock.app.ui.settings.SettingsViewModel
import com.mathlock.app.ui.theme.MathLockTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val openChallengeSignal = MutableStateFlow(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleLaunchIntent(intent)
        enableEdgeToEdge()
        setContent {
            MathLockTheme {
                MathLockApp(openChallengeSignal = openChallengeSignal)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLaunchIntent(intent)
    }

    private fun handleLaunchIntent(intent: Intent?) {
        if (intent == null) return
        val data = intent.data
        if (data != null &&
            data.scheme == "mathlock" &&
            data.host == "auth" &&
            data.path?.startsWith("/callback") == true
        ) {
            // Only establishes a session when Supabase verifies the token/PKCE code.
            runCatching {
                SupabaseProvider.clientOrNull?.handleDeeplinks(intent)
            }
        }
        if (intent.getBooleanExtra(EXTRA_OPEN_CHALLENGE, false)) {
            intent.removeExtra(EXTRA_OPEN_CHALLENGE)
            openChallengeSignal.value += 1
        }
    }

    companion object {
        const val EXTRA_OPEN_CHALLENGE = "com.mathlock.app.extra.OPEN_CHALLENGE"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MathLockApp(
    openChallengeSignal: MutableStateFlow<Int>
) {
    val context = LocalContext.current
    val app = context.applicationContext as MathLockApplication
    val lifecycleOwner = LocalLifecycleOwner.current
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val activeTab = MathLockDestination.entries.firstOrNull { destination ->
        currentDestination?.hierarchy?.any { it.route == destination.route } == true
    } ?: MathLockDestination.Dashboard

    val challengeTrigger by openChallengeSignal.collectAsState()
    LaunchedEffect(challengeTrigger) {
        if (challengeTrigger > 0) {
            navController.navigate(MathLockDestination.Dashboard.route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    DisposableEffect(lifecycleOwner, app) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                app.permissionHealthChecker.refresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val progress by app.challengeRepository.observeProgress().collectAsState(initial = null)
    val protectedAppCount by app.protectedAppsRepository.observeProtectedAppCount()
        .collectAsState(initial = 0)
    val permissionHealth by app.permissionHealthChecker.state.collectAsState()
    val userSettings by app.preferencesRepository.settings.collectAsState(initial = null)
    val isAuthenticated by app.authRepository.isAuthenticated.collectAsState(initial = false)
    val coroutineScope = rememberCoroutineScope()
    var onboardingSession by remember { mutableStateOf(OnboardingSessionState()) }
    var permissionDialogDismissed by remember { mutableStateOf(false) }
    var pendingAuthMode by remember { mutableStateOf<AuthMode?>(null) }

    if (userSettings == null) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {}
        return
    }

    val loadedSettings = userSettings!!
    if (!isAuthenticated && !loadedSettings.hasDismissedWelcome) {
        WelcomeScreen(
            onCreateAccount = {
                pendingAuthMode = AuthMode.CREATE_ACCOUNT
                coroutineScope.launch {
                    app.preferencesRepository.setHasDismissedWelcome(true)
                }
            },
            onSignIn = {
                pendingAuthMode = AuthMode.SIGN_IN
                coroutineScope.launch {
                    app.preferencesRepository.setHasDismissedWelcome(true)
                }
            },
            onNotNow = {
                coroutineScope.launch {
                    app.preferencesRepository.setHasDismissedWelcome(true)
                }
            }
        )
        return
    }

    LaunchedEffect(pendingAuthMode) {
        val mode = pendingAuthMode ?: return@LaunchedEffect
        navController.navigate(MathLockDestination.Settings.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
        if (mode == AuthMode.CREATE_ACCOUNT || mode == AuthMode.SIGN_IN) {
            // Handled via SettingsScreen initial mode if needed; reset trigger after navigation.
            pendingAuthMode = null
        }
    }

    val showOnboarding = onboardingSession.shouldShow(
        permissionHealth = permissionHealth,
        onboardingCompleted = loadedSettings.onboardingCompleted
    )

    val openAccessibility: () -> Unit = {
        SystemPermissionIntents.openAccessibilitySettings(context)
    }
    val openAppInfo: () -> Unit = {
        SystemPermissionIntents.openAppDetailsSettings(context)
    }
    val openPermissionDialog: () -> Unit = {
        permissionDialogDismissed = false
    }

    if (permissionHealth.hasMissingOnboardingPermissions && !permissionDialogDismissed && !showOnboarding) {
        PermissionSetupDialog(
            permissionHealth = permissionHealth,
            onRefreshPermissions = { app.permissionHealthChecker.refresh() },
            onDismiss = { permissionDialogDismissed = true }
        )
    }

    if (showOnboarding) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                CenterAlignedTopAppBar(
                    title = {
                        Text(
                            text = "Permissions setup",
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
            PermissionOnboardingScreen(
                permissionHealth = permissionHealth,
                hyperOsTipAcknowledged = userSettings?.hyperOsTipAcknowledged ?: false,
                onAcknowledgeHyperOsTip = {
                    coroutineScope.launch {
                        app.preferencesRepository.setHyperOsTipAcknowledged(true)
                    }
                },
                onRefreshPermissions = { app.permissionHealthChecker.refresh() },
                onDone = {
                    onboardingSession = onboardingSession.onDone()
                    coroutineScope.launch {
                        app.preferencesRepository.setHyperOsTipAcknowledged(true)
                        app.preferencesRepository.setOnboardingCompleted(true)
                    }
                },
                onSkipForNow = {
                    onboardingSession = onboardingSession.onSkip()
                    coroutineScope.launch {
                        app.preferencesRepository.setOnboardingCompleted(true)
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            )
        }
        return
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = if (activeTab == MathLockDestination.Dashboard) {
                            stringResource(R.string.app_name)
                        } else {
                            activeTab.screenTitle
                        },
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        },
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                MathLockDestination.entries.forEach { destination ->
                    val selected = activeTab == destination
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            navController.navigate(destination.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = {
                            Icon(
                                painter = painterResource(destination.iconResId),
                                contentDescription = destination.screenTitle
                            )
                        },
                        label = {
                            Text(text = stringResource(destination.labelResId))
                        }
                    )
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = MathLockDestination.Dashboard.route,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            composable(MathLockDestination.Dashboard.route) {
                val dashboardViewModel: DashboardViewModel = viewModel(
                    factory = DashboardViewModel.Factory(
                        challengeRepository = app.challengeRepository,
                        protectedAppsRepository = app.protectedAppsRepository,
                        authRepository = app.authRepository,
                        permissionHealthChecker = app.permissionHealthChecker,
                        preferencesRepository = app.preferencesRepository
                    )
                )
                DashboardScreen(
                    viewModel = dashboardViewModel,
                    onOpenAccessibilitySettings = if (permissionHealth.isProtectionActive) {
                        openAccessibility
                    } else {
                        openPermissionDialog
                    },
                    onOpenSignIn = {
                        navController.navigate(MathLockDestination.Settings.route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onNavigate = { destination ->
                        navController.navigate(destination.route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                )
            }
            composable(MathLockDestination.ProtectedApps.route) {
                val viewModel: ProtectedAppsViewModel = viewModel(
                    factory = ProtectedAppsViewModel.Factory(
                        repository = app.protectedAppsRepository,
                        cloudSyncRepository = app.cloudSyncRepository,
                        preferencesRepository = app.preferencesRepository,
                        appLockStateRepository = app.appLockStateRepository
                    )
                )
                ProtectedAppsScreen(
                    viewModel = viewModel,
                    permissionHealth = permissionHealth,
                    isAuthenticated = isAuthenticated,
                    onOpenAccessibilitySettings = openAccessibility,
                    onRefreshPermissions = { app.permissionHealthChecker.refresh() },
                    onOpenSettingsTab = {
                        navController.navigate(MathLockDestination.Settings.route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onRequireSignIn = {
                        navController.navigate(MathLockDestination.Settings.route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                )
            }
            composable(MathLockDestination.Settings.route) {
                val viewModel: SettingsViewModel = viewModel(
                    factory = SettingsViewModel.Factory(
                        preferencesRepository = app.preferencesRepository,
                        permissionHealthChecker = app.permissionHealthChecker,
                        authRepository = app.authRepository,
                        cloudSyncRepository = app.cloudSyncRepository
                    )
                )
                SettingsScreen(
                    viewModel = viewModel,
                    onOpenAccessibilitySettings = openAccessibility,
                    onOpenAppDetails = openAppInfo
                )
            }
        }
    }
}
