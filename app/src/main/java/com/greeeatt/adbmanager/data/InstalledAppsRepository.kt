package com.greeeatt.adbmanager.data

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import com.greeeatt.adbmanager.model.AppEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class InstalledAppsRepository(context: Context) {
    private val packageManager = context.applicationContext.packageManager

    @Suppress("DEPRECATION")
    suspend fun load(): List<AppEntry> = withContext(Dispatchers.IO) {
        packageManager.getInstalledPackages(PackageManager.GET_META_DATA)
            .mapNotNull { info ->
                val appInfo = info.applicationInfo ?: return@mapNotNull null
                val systemFlags = ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP
                AppEntry(
                    packageName = info.packageName,
                    label = runCatching { packageManager.getApplicationLabel(appInfo).toString() }
                        .getOrDefault(info.packageName),
                    versionName = info.versionName ?: "—",
                    versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        info.longVersionCode
                    } else {
                        info.versionCode.toLong()
                    },
                    apkSizeBytes = runCatching { File(appInfo.sourceDir).length() }.getOrDefault(0L),
                    firstInstallTime = info.firstInstallTime,
                    isSystem = appInfo.flags and systemFlags != 0,
                    enabled = appInfo.enabled,
                    icon = runCatching { packageManager.getApplicationIcon(appInfo) }
                        .getOrElse { packageManager.defaultActivityIcon }
                )
            }
            .sortedBy { it.label.lowercase() }
    }
}
