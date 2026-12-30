package com.mathlock.app.domain.repository

import com.mathlock.app.domain.model.InstalledApp
import kotlinx.coroutines.flow.Flow

interface InstalledAppsProvider {
    suspend fun getLaunchableApps(excludedPackageName: String): List<InstalledApp>
}

interface ProtectedAppsRepository {
    fun observeProtectedPackages(): Flow<Set<String>>

    fun observeProtectedAppCount(): Flow<Int>

    suspend fun getProtectedPackages(): Set<String>

    suspend fun isPackageProtected(packageName: String): Boolean

    suspend fun setAppProtected(
        packageName: String,
        displayName: String,
        isProtected: Boolean
    )

    suspend fun getInstalledAppsWithProtectionState(): List<InstalledApp>
}
