package com.mathlock.app.data.apps

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.mathlock.app.domain.model.InstalledApp
import com.mathlock.app.domain.repository.InstalledAppsProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Discovers launchable installed apps dynamically via PackageManager.
 * No package names are hardcoded.
 */
class AndroidInstalledAppsProvider(
    context: Context
) : InstalledAppsProvider {

    private val packageManager = context.applicationContext.packageManager

    override suspend fun getLaunchableApps(excludedPackageName: String): List<InstalledApp> =
        withContext(Dispatchers.IO) {
            val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.queryIntentActivities(
                    launcherIntent,
                    PackageManager.ResolveInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.queryIntentActivities(launcherIntent, 0)
            }

            resolved
                .asSequence()
                .mapNotNull { info ->
                    val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                    if (pkg == excludedPackageName) return@mapNotNull null
                    val label = runCatching {
                        info.loadLabel(packageManager).toString()
                    }.getOrDefault(pkg).ifBlank { pkg }
                    InstalledApp(
                        packageName = pkg,
                        displayName = label,
                        isProtected = false
                    )
                }
                .distinctBy { it.packageName }
                .sortedWith(
                    compareBy<InstalledApp> { it.displayName.lowercase() }
                        .thenBy { it.packageName }
                )
                .toList()
        }
}
