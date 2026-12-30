package com.mathlock.app.ui.appselection

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.mathlock.app.domain.model.InstalledApp
import com.mathlock.app.domain.model.PermanentBlockPolicy
import com.mathlock.app.domain.model.UserSettings
import com.mathlock.app.domain.protection.AppProtectionCoordinator
import com.mathlock.app.domain.repository.AppLockStateRepository
import com.mathlock.app.domain.repository.CloudSyncRepository
import com.mathlock.app.domain.repository.PreferencesRepository
import com.mathlock.app.domain.repository.ProtectedAppsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ProtectionSection {
    MATH_PROTECTED,
    PERMANENT_BLOCK
}

data class ProtectedAppsUiState(
    val isLoading: Boolean = true,
    val searchQuery: String = "",
    val activeSection: ProtectionSection = ProtectionSection.MATH_PROTECTED,
    val apps: List<InstalledApp> = emptyList(),
    val errorMessage: String? = null
) {
    val protectedCount: Int
        get() = apps.count { it.isProtected && !it.isPermanentlyBlocked() }

    val permanentBlockedCount: Int
        get() = apps.count { it.isPermanentlyBlocked() }

    val filteredApps: List<InstalledApp>
        get() {
            val query = searchQuery.trim()
            if (query.isEmpty()) return apps
            return apps.filter { app ->
                app.displayName.contains(query, ignoreCase = true) ||
                    app.packageName.contains(query, ignoreCase = true)
            }
        }
}

class ProtectedAppsViewModel(
    private val repository: ProtectedAppsRepository,
    private val cloudSyncRepository: CloudSyncRepository? = null,
    private val preferencesRepository: PreferencesRepository? = null,
    private val appLockStateRepository: AppLockStateRepository? = null
) : ViewModel() {

    private val coordinator = preferencesRepository?.let { prefs ->
        AppProtectionCoordinator(
            protectedAppsRepository = repository,
            preferencesRepository = prefs,
            appLockStateRepository = appLockStateRepository,
            cloudSyncRepository = cloudSyncRepository
        )
    }

    private val _uiState = MutableStateFlow(ProtectedAppsUiState())
    val uiState: StateFlow<ProtectedAppsUiState> = _uiState.asStateFlow()

    @Volatile
    private var latestPermanentBlocks: Map<String, Long> = emptyMap()

    @Volatile
    private var latestUnlockDurations: Map<String, Int> = emptyMap()

    init {
        preferencesRepository?.let { prefs ->
            viewModelScope.launch {
                prefs.observePermanentBlockedApps().collectLatest { blocked ->
                    val now = System.currentTimeMillis()
                    val activeOnly = mutableMapOf<String, Long>()
                    for ((pkg, until) in blocked) {
                        if (PermanentBlockPolicy.isActivelyBlocked(until, now)) {
                            activeOnly[pkg] = until
                        } else if (until > 0L) {
                            prefs.clearPermanentBlock(pkg)
                        }
                    }
                    latestPermanentBlocks = activeOnly
                    _uiState.update { current ->
                        current.copy(
                            apps = current.apps.map { item ->
                                item.copy(permanentBlockedUntilEpochMs = activeOnly[item.packageName] ?: 0L)
                            }
                        )
                    }
                }
            }
            viewModelScope.launch {
                prefs.observeAppUnlockDurations().collectLatest { durations ->
                    latestUnlockDurations = durations
                    _uiState.update { current ->
                        current.copy(
                            apps = current.apps.map { item ->
                                item.copy(
                                    unlockDurationMinutes = durations[item.packageName]
                                        ?: item.unlockDurationMinutes
                                )
                            }
                        )
                    }
                }
            }
        }
        loadApps()
    }

    fun onSectionChanged(section: ProtectionSection) {
        _uiState.update { it.copy(activeSection = section) }
    }

    fun loadApps() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            runCatching { repository.getInstalledAppsWithProtectionState() }
                .onSuccess { list ->
                    val now = System.currentTimeMillis()
                    val blocked = latestPermanentBlocks
                    val durations = latestUnlockDurations
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            apps = list.map { item ->
                                val until = blocked[item.packageName] ?: 0L
                                item.copy(
                                    permanentBlockedUntilEpochMs = if (PermanentBlockPolicy.isActivelyBlocked(until, now)) until else 0L,
                                    unlockDurationMinutes = durations[item.packageName]
                                        ?: item.unlockDurationMinutes
                                )
                            },
                            errorMessage = null
                        )
                    }
                }
                .onFailure {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = "Could not load installed apps. Please try again."
                        )
                    }
                }
        }
    }

    fun onSearchQueryChanged(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun onToggleProtected(
        app: InstalledApp,
        isProtected: Boolean,
        unlockDurationMinutes: Int? = null
    ) {
        val now = System.currentTimeMillis()
        if (isProtected && app.isPermanentlyBlocked(now)) {
            return
        }
        val clampedDuration = unlockDurationMinutes?.let {
            UserSettings.clampUnlockDuration(it)
        }
        _uiState.update { current ->
            current.copy(
                apps = current.apps.map { item ->
                    if (item.packageName == app.packageName) {
                        item.copy(
                            isProtected = isProtected,
                            unlockDurationMinutes = clampedDuration ?: item.unlockDurationMinutes
                        )
                    } else {
                        item
                    }
                }
            )
        }
        viewModelScope.launch {
            runCatching {
                if (coordinator != null) {
                    coordinator.setMathProtected(
                        packageName = app.packageName,
                        displayName = app.displayName,
                        enabled = isProtected,
                        unlockDurationMinutes = clampedDuration
                    )
                } else {
                    repository.setAppProtected(
                        packageName = app.packageName,
                        displayName = app.displayName,
                        isProtected = isProtected
                    )
                    if (clampedDuration != null) {
                        preferencesRepository?.setAppUnlockDurationMinutes(
                            app.packageName,
                            clampedDuration
                        )
                    }
                    cloudSyncRepository?.scheduleProtectedAppsPush()
                }
            }.onFailure {
                _uiState.update { current ->
                    current.copy(
                        apps = current.apps.map { item ->
                            if (item.packageName == app.packageName) {
                                item.copy(isProtected = !isProtected)
                            } else {
                                item
                            }
                        },
                        errorMessage = "Could not save change for ${app.displayName}."
                    )
                }
            }
        }
    }

    fun onSetPermanentBlock(app: InstalledApp, durationMs: Long) {
        val now = System.currentTimeMillis()
        val safeDuration = PermanentBlockPolicy.clampDurationMs(durationMs)
        val until = PermanentBlockPolicy.clampUntilEpochMs(now + safeDuration, now)
        if (until <= now) return

        // Optimistically update row (mutually exclusive: turning Permanent Block ON clears Math Protected).
        _uiState.update { current ->
            current.copy(
                apps = current.apps.map { item ->
                    if (item.packageName == app.packageName) {
                        item.copy(
                            isProtected = false,
                            permanentBlockedUntilEpochMs = until
                        )
                    } else {
                        item
                    }
                }
            )
        }
        viewModelScope.launch {
            if (coordinator != null) {
                coordinator.setPermanentBlock(
                    packageName = app.packageName,
                    displayName = app.displayName,
                    durationMs = safeDuration
                )
            } else {
                preferencesRepository?.setPermanentBlockedUntilEpochMs(app.packageName, until)
                repository.setAppProtected(app.packageName, app.displayName, isProtected = false)
                cloudSyncRepository?.scheduleProtectedAppsPush()
            }
        }
    }

    class Factory(
        private val repository: ProtectedAppsRepository,
        private val cloudSyncRepository: CloudSyncRepository? = null,
        private val preferencesRepository: PreferencesRepository? = null,
        private val appLockStateRepository: AppLockStateRepository? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(ProtectedAppsViewModel::class.java)) {
                return ProtectedAppsViewModel(
                    repository = repository,
                    cloudSyncRepository = cloudSyncRepository,
                    preferencesRepository = preferencesRepository,
                    appLockStateRepository = appLockStateRepository
                ) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
