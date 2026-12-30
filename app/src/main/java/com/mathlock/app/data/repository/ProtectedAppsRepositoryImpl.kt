package com.mathlock.app.data.repository

import com.mathlock.app.data.local.dao.ProtectedAppDao
import com.mathlock.app.data.local.entity.ProtectedAppEntity
import com.mathlock.app.domain.model.InstalledApp
import com.mathlock.app.domain.repository.InstalledAppsProvider
import com.mathlock.app.domain.repository.ProtectedAppsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class ProtectedAppsRepositoryImpl(
    private val protectedAppDao: ProtectedAppDao,
    private val installedAppsProvider: InstalledAppsProvider,
    private val ownPackageName: String,
    private val clock: () -> Long = { System.currentTimeMillis() }
) : ProtectedAppsRepository {

    override fun observeProtectedPackages(): Flow<Set<String>> {
        return protectedAppDao.observeProtectedPackageNames().map { it.toSet() }
    }

    override fun observeProtectedAppCount(): Flow<Int> {
        return protectedAppDao.observeProtectedCount()
    }

    override suspend fun getProtectedPackages(): Set<String> {
        return protectedAppDao.getProtectedPackageNames().toSet()
    }

    override suspend fun isPackageProtected(packageName: String): Boolean {
        if (packageName.isBlank() || packageName == ownPackageName) return false
        return protectedAppDao.isProtected(packageName) == true
    }

    override suspend fun setAppProtected(
        packageName: String,
        displayName: String,
        isProtected: Boolean
    ) {
        if (packageName.isBlank() || packageName == ownPackageName) return
        val existingCreatedAt = protectedAppDao.getCreatedAt(packageName) ?: clock()
        protectedAppDao.upsert(
            ProtectedAppEntity(
                packageName = packageName,
                displayName = displayName.ifBlank { packageName },
                isProtected = isProtected,
                createdAt = existingCreatedAt
            )
        )
    }

    override suspend fun getInstalledAppsWithProtectionState(): List<InstalledApp> {
        val protectedSet = getProtectedPackages()
        return installedAppsProvider
            .getLaunchableApps(excludedPackageName = ownPackageName)
            .map { app ->
                app.copy(isProtected = app.packageName in protectedSet)
            }
    }
}
