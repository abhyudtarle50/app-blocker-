package com.mathlock.app

import android.app.Application
import com.mathlock.app.data.apps.AndroidInstalledAppsProvider
import com.mathlock.app.data.local.LocalProfileProvider
import com.mathlock.app.data.local.MathLockDatabase
import com.mathlock.app.data.preferences.PreferencesRepositoryImpl
import com.mathlock.app.data.preferences.mathLockDataStore
import com.mathlock.app.data.remote.CloudSyncWorker
import com.mathlock.app.data.remote.SupabaseAuthRepository
import com.mathlock.app.data.remote.SupabaseCloudSyncRepository
import com.mathlock.app.data.repository.AppLockStateRepositoryImpl
import com.mathlock.app.data.repository.ChallengeRepositoryImpl
import com.mathlock.app.data.repository.ProtectedAppsRepositoryImpl
import com.mathlock.app.data.security.AndroidPermissionHealthChecker
import com.mathlock.app.domain.audio.DifficultyAudioManager
import com.mathlock.app.domain.challenge.GetOrCreateActiveQuestionUseCase
import com.mathlock.app.domain.challenge.SubmitAnswerUseCase
import com.mathlock.app.domain.math.DifficultyController
import com.mathlock.app.domain.math.MathQuestionGenerator
import com.mathlock.app.domain.repository.AppLockStateRepository
import com.mathlock.app.domain.repository.AuthRepository
import com.mathlock.app.domain.repository.ChallengeRepository
import com.mathlock.app.domain.repository.CloudSyncRepository
import com.mathlock.app.domain.repository.CloudSyncResult
import com.mathlock.app.domain.repository.InstalledAppsProvider
import com.mathlock.app.domain.repository.PreferencesRepository
import com.mathlock.app.domain.repository.ProtectedAppsRepository
import com.mathlock.app.domain.security.PermissionHealthChecker
import com.mathlock.app.platform.audio.SafeDifficultyAudioManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Application entry point and minimal manual dependency container for Phase 4.
 *
 * No temporary-unlock expiry (ActiveUnlockEntity), BootReceiver, or Supabase client
 * is initialized here yet.
 */
class MathLockApplication : Application() {
    val database: MathLockDatabase by lazy {
        MathLockDatabase.getInstance(this)
    }

    private val profileProvider: LocalProfileProvider by lazy {
        LocalProfileProvider(this)
    }

    val preferencesRepository: PreferencesRepository by lazy {
        PreferencesRepositoryImpl(dataStore = mathLockDataStore)
    }

    val permissionHealthChecker: PermissionHealthChecker by lazy {
        AndroidPermissionHealthChecker(context = this)
    }

    val difficultyAudioManager: DifficultyAudioManager by lazy {
        SafeDifficultyAudioManager.create(context = this)
    }

    val difficultyController: DifficultyController by lazy {
        DifficultyController()
    }

    val questionGenerator: MathQuestionGenerator by lazy {
        MathQuestionGenerator()
    }

    val challengeRepository: ChallengeRepository by lazy {
        ChallengeRepositoryImpl(
            database = database,
            profileIdProvider = { profileProvider.getOrCreateProfileId() },
            difficultyController = difficultyController
        )
    }

    val getOrCreateActiveQuestionUseCase: GetOrCreateActiveQuestionUseCase by lazy {
        GetOrCreateActiveQuestionUseCase(
            repository = challengeRepository,
            generator = questionGenerator
        )
    }

    val installedAppsProvider: InstalledAppsProvider by lazy {
        AndroidInstalledAppsProvider(context = this)
    }

    val protectedAppsRepository: ProtectedAppsRepository by lazy {
        ProtectedAppsRepositoryImpl(
            protectedAppDao = database.protectedAppDao(),
            installedAppsProvider = installedAppsProvider,
            ownPackageName = packageName
        )
    }

    val appLockStateRepository: AppLockStateRepository by lazy {
        AppLockStateRepositoryImpl(dao = database.appLockStateDao())
    }

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val authRepository: AuthRepository by lazy {
        SupabaseAuthRepository()
    }

    val cloudSyncRepository: CloudSyncRepository by lazy {
        SupabaseCloudSyncRepository(
            authRepository = authRepository,
            userProgressDao = database.userProgressDao(),
            protectedAppDao = database.protectedAppDao(),
            preferencesRepository = preferencesRepository,
            profileIdProvider = { profileProvider.getOrCreateProfileId() },
            difficultyController = difficultyController,
            syncScope = appScope,
            onOfflineRetryNeeded = { mode ->
                CloudSyncWorker.enqueue(this@MathLockApplication, mode)
            },
            onCancelPendingSync = {
                CloudSyncWorker.cancelAll(this@MathLockApplication)
            }
        )
    }

    val submitAnswerUseCase: SubmitAnswerUseCase by lazy {
        SubmitAnswerUseCase(repository = challengeRepository)
    }

    override fun onCreate() {
        super.onCreate()
        appScope.launch {
            // Observe auth state instead of .first() so cold-launch session restore
            // (Initializing -> Authenticated) and sign-in both trigger an automatic pull.
            authRepository.isAuthenticated
                .distinctUntilChanged()
                .collect { isAuthenticated ->
                    if (isAuthenticated) {
                        val result = cloudSyncRepository.restoreFromCloud()
                        if (result is CloudSyncResult.Error) {
                            CloudSyncWorker.enqueue(this@MathLockApplication, CloudSyncWorker.MODE_ALL)
                        }
                    } else {
                        cloudSyncRepository.cancelPendingSync()
                    }
                }
        }
    }
}
