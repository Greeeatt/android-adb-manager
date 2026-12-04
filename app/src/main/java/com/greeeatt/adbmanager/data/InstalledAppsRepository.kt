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
            .mapNotNull { packageInfo ->
                val info = packageInfo.applicationInfo ?: return@mapNotNull null
                val packageName = packageInfo.packageName
                val label = runCatching {
                    packageManager.getApplicationLabel(info).toString()
                }.getOrDefault(packageName)
                val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    packageInfo.longVersionCode
                } else {
                    packageInfo.versionCode.toLong()
                }
                val systemFlags = ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP
                val size = runCatching { File(info.sourceDir).length() }.getOrDefault(0L)

                AppEntry(
                    packageName = packageName,
                    label = label,
                    versionName = packageInfo.versionName ?: "—",
                    versionCode = versionCode,
                    apkSizeBytes = size,
                    firstInstallTime = packageInfo.firstInstallTime,
                    isSystem = info.flags and systemFlags != 0,
                    enabled = info.enabled,
                    icon = runCatching { packageManager.getApplicationIcon(info) }
                        .getOrElse { packageManager.defaultActivityIcon }
                )
            }
            .sortedBy { it.label.lowercase() }
    }
}
