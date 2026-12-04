package com.greeeatt.adbmanager.ui

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.greeeatt.adbmanager.data.AdbNsdDiscovery
import com.greeeatt.adbmanager.data.AdbRepository
import com.greeeatt.adbmanager.data.AdbServiceRecord
import com.greeeatt.adbmanager.data.InstalledAppsRepository
import com.greeeatt.adbmanager.data.UploadServer
import com.greeeatt.adbmanager.model.AppAction
import com.greeeatt.adbmanager.model.AppEntry
import com.greeeatt.adbmanager.model.AppFilter
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Collections

data class ManagerUiState(
    val apps: List<AppEntry> = emptyList(),
    val filter: AppFilter = AppFilter.ALL,
    val isLoadingApps: Boolean = false,
    val isConnected: Boolean = false,
    val connectionStatus: String = "ADB не подключён",
    val services: List<AdbServiceRecord> = emptyList(),
    val isDiscovering: Boolean = false,
    val shellOutput: String = "ADB Shell готов. Подключитесь к ADB для выполнения команд.",
    val commandHistory: List<String> = emptyList(),
    val removedPackages: List<String> = emptyList(),
    val serverRunning: Boolean = false,
    val serverUrl: String? = null,
    val message: String? = null,
    val error: String? = null,
    val displayCountdown: Int? = null
)

class MainViewModel(private val appContext: Context) : ViewModel() {
    private val appsRepository = InstalledAppsRepository(appContext)
    private val adb = AdbRepository(appContext)
    private val discovery = AdbNsdDiscovery(appContext)
    private val preferences = appContext.getSharedPreferences("adb_manager", Context.MODE_PRIVATE)
    private var uploadServer: UploadServer? = null
    private var rollbackJob: Job? = null
    private var oldSize: String? = null
    private var oldDensity: String? = null

    private val mutableState = MutableStateFlow(
        ManagerUiState(
            removedPackages = preferences.getStringSet("removed_packages", emptySet()).orEmpty().toList().sorted()
        )
    )
    val uiState: StateFlow<ManagerUiState> = mutableState.asStateFlow()

    init { refreshApps() }

    fun setFilter(filter: AppFilter) {
        mutableState.update { it.copy(filter = filter) }
    }

    fun refreshApps() {
        viewModelScope.launch {
            mutableState.update { it.copy(isLoadingApps = true, error = null) }
            runCatching { appsRepository.load() }
                .onSuccess { loaded -> mutableState.update { it.copy(apps = loaded, isLoadingApps = false) } }
                .onFailure { failure -> mutableState.update { it.copy(isLoadingApps = false, error = failure.message) } }
        }
    }

    fun startDiscovery() {
        if (mutableState.value.isDiscovering) return
        mutableState.update { it.copy(isDiscovering = true, services = emptyList(), error = null) }
        discovery.start(
            onFound = { found ->
                mutableState.update { state ->
                    val updated = state.services.filterNot {
                        it.host == found.host && it.port == found.port && it.type == found.type
                    } + found
                    state.copy(services = updated.sortedBy { !it.isPairing })
                }
            },
            onError = { message -> mutableState.update { it.copy(error = message) } }
        )
    }

    fun stopDiscovery() {
        discovery.stop()
        mutableState.update { it.copy(isDiscovering = false) }
    }

    fun pair(host: String, port: Int, code: String) {
        viewModelScope.launch {
            mutableState.update { it.copy(message = "Выполняется ADB pairing…", error = null) }
            runCatching { adb.pairTls(host.trim(), port, code.trim()) }
                .onSuccess {
                    mutableState.update { it.copy(message = "Сопряжение завершено. Теперь выберите TLS connect service.") }
                }
                .onFailure { mutableState.update { it.copy(error = "Pairing: " + it.message) } }
        }
    }

    fun connectTls(host: String, port: Int) {
        viewModelScope.launch {
            mutableState.update { it.copy(message = "Подключение ADB TLS…", error = null) }
            runCatching { adb.connectTls(host.trim(), port) }
                .onSuccess {
                    mutableState.update {
                        it.copy(
                            isConnected = true,
                            connectionStatus = "Подключено: " + host.trim() + ":" + port,
                            message = "ADB TLS подключён"
                        )
                    }
                    refreshApps()
                }
                .onFailure {
                    mutableState.update { it.copy(isConnected = false, error = "ADB TLS: " + it.message) }
                }
        }
    }

    fun connectTcp(host: String, port: Int) {
        viewModelScope.launch {
            mutableState.update { it.copy(message = "Подключение ADB TCP…", error = null) }
            runCatching { adb.connectTcp(host.trim(), port) }
                .onSuccess {
                    mutableState.update {
                        it.copy(
                            isConnected = true,
                            connectionStatus = "Подключено: " + host.trim() + ":" + port,
                            message = "ADB TCP подключён"
                        )
                    }
                    refreshApps()
                }
                .onFailure {
                    mutableState.update { it.copy(isConnected = false, error = "ADB TCP: " + it.message) }
                }
        }
    }

    fun disconnect() {
        adb.disconnect()
        mutableState.update {
            it.copy(isConnected = false, connectionStatus = "ADB не подключён", message = "ADB соединение закрыто")
        }
    }

    fun runShell(command: String) {
        val cmd = command.trim()
        if (cmd.isBlank()) return
        viewModelScope.launch {
            mutableState.update {
                it.copy(
                    shellOutput = it.shellOutput + "\n$ " + cmd + "\n",
                    commandHistory = (listOf(cmd) + it.commandHistory).distinct().take(30),
                    error = null
                )
            }
            runCatching { adb.shell(cmd) }
                .onSuccess { output -> mutableState.update { it.copy(shellOutput = it.shellOutput + output + "\n") } }
                .onFailure { failure ->
                    mutableState.update { it.copy(shellOutput = it.shellOutput + "Ошибка: " + failure.message + "\n") }
                }
        }
    }

    fun runAppAction(packageNames: List<String>, action: AppAction) {
        val packages = packageNames.distinct().filter {
            it.matches(Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+"))
        }
        if (packages.isEmpty()) return
        viewModelScope.launch {
            runCatching {
                packages.forEach { packageName ->
                    when (action) {
                        AppAction.FREEZE -> adb.shell("pm disable-user --user 0 " + packageName)
                        AppAction.ENABLE -> adb.shell("pm enable " + packageName)
                        AppAction.CLEAR_DATA -> adb.shell("pm clear " + packageName)
                        AppAction.UNINSTALL -> {
                            adb.shell("pm uninstall -k --user 0 " + packageName)
                            rememberRemoved(packageName)
                        }
                        AppAction.RESTORE -> restorePackageInternal(packageName)
                        AppAction.EXTRACT -> extractApk(packageName)
                    }
                }
            }.onSuccess {
                mutableState.update { it.copy(message = action.title + ": выполнено для " + packages.size + " пак.") }
                refreshApps()
            }.onFailure { failure ->
                mutableState.update { it.copy(error = action.title + ": " + failure.message) }
            }
        }
    }

    fun restorePackage(packageName: String) {
        viewModelScope.launch {
            runCatching { restorePackageInternal(packageName) }
                .onSuccess {
                    mutableState.update { it.copy(message = "Пакет восстановлен: " + packageName) }
                    refreshApps()
                }
                .onFailure { mutableState.update { it.copy(error = "Восстановление: " + it.message) } }
        }
    }

    private suspend fun restorePackageInternal(packageName: String) {
        adb.shell("cmd package install-existing " + packageName)
        val restored = mutableState.value.removedPackages - packageName
        preferences.edit().putStringSet("removed_packages", restored.toSet()).apply()
        mutableState.update { it.copy(removedPackages = restored) }
    }

    private fun rememberRemoved(packageName: String) {
        val removed = (mutableState.value.removedPackages + packageName).distinct().sorted()
        preferences.edit().putStringSet("removed_packages", removed.toSet()).apply()
        mutableState.update { it.copy(removedPackages = removed) }
    }

    private suspend fun extractApk(packageName: String) {
        val paths = adb.shell("pm path " + packageName)
            .lineSequence()
            .map { it.trim().removePrefix("package:") }
            .filter { it.startsWith("/") }
            .toList()
        val remotePath = paths.firstOrNull { it.endsWith("/base.apk") } ?: paths.firstOrNull()
            ?: error("Не найден APK для " + packageName)
        val filename = packageName.replace('.', '_') + ".apk"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, filename)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/vnd.android.package-archive")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = appContext.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("Не удалось создать файл в Downloads")
            try {
                appContext.contentResolver.openOutputStream(uri)?.use { adb.pull(remotePath, it) }
                    ?: error("Не удалось открыть файл назначения")
                val ready = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                appContext.contentResolver.update(uri, ready, null, null)
            } catch (failure: Throwable) {
                appContext.contentResolver.delete(uri, null, null)
                throw failure
            }
        } else {
            val folder = File(appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "ADB-Manager")
                .apply { mkdirs() }
            File(folder, filename).outputStream().use { adb.pull(remotePath, it) }
        }
    }

    fun startUploadServer() {
        if (uploadServer != null || !mutableState.value.isConnected) return
        runCatching {
            val server = UploadServer(8080) { file ->
                try { adb.install(file) } finally { file.delete() }
            }
            server.start(10_000, false)
            uploadServer = server
            mutableState.update {
                it.copy(
                    serverRunning = true,
                    serverUrl = "http://" + localIpv4Address() + ":8080" + server.securePath,
                    message = "HTTP-сервер запущен"
                )
            }
        }.onFailure { mutableState.update { it.copy(error = "HTTP-сервер: " + it.message) } }
    }

    fun stopUploadServer() {
        uploadServer?.stop()
        uploadServer = null
        mutableState.update { it.copy(serverRunning = false, serverUrl = null) }
    }

    private fun localIpv4Address(): String {
        val interfaces = Collections.list(NetworkInterface.getNetworkInterfaces())
        val addresses = interfaces.flatMap { Collections.list(it.inetAddresses) }
        return addresses.firstOrNull { !it.isLoopbackAddress && it is Inet4Address && it.isSiteLocalAddress }
            ?.hostAddress ?: "127.0.0.1"
    }

    fun applyDisplaySettings(size: String?, density: String?) {
        viewModelScope.launch {
            runCatching {
                val currentSize = adb.shell("wm size")
                val currentDensity = adb.shell("wm density")
                oldSize = Regex("Override size: ([0-9]+x[0-9]+)").find(currentSize)?.groupValues?.get(1)
                oldDensity = Regex("Override density: ([0-9]+)").find(currentDensity)?.groupValues?.get(1)
                if (!size.isNullOrBlank()) {
                    require(size.matches(Regex("[0-9]{3,5}x[0-9]{3,5}"))) { "Размер должен быть, например 1080x2400" }
                    adb.shell("wm size " + size)
                }
                if (!density.isNullOrBlank()) {
                    require(density.matches(Regex("[0-9]{2,4}"))) { "DPI должен быть числом" }
                    adb.shell("wm density " + density)
                }
            }.onSuccess {
                startRollbackTimer()
                mutableState.update { it.copy(message = "Настройки применены. Подтвердите за 15 секунд.") }
            }.onFailure {
                mutableState.update { state -> state.copy(error = "Не удалось изменить экран: " + it.message) }
            }
        }
    }

    private fun startRollbackTimer() {
        rollbackJob?.cancel()
        rollbackJob = viewModelScope.launch {
            for (seconds in 15 downTo 1) {
                mutableState.update { it.copy(displayCountdown = seconds) }
                delay(1_000)
            }
            rollbackDisplaySettings()
        }
    }

    fun confirmDisplaySettings() {
        rollbackJob?.cancel()
        rollbackJob = null
        mutableState.update { it.copy(displayCountdown = null, message = "Изменения подтверждены") }
    }

    fun rollbackDisplaySettingsNow() {
        rollbackJob?.cancel()
        rollbackJob = null
        viewModelScope.launch { rollbackDisplaySettings() }
    }

    private suspend fun rollbackDisplaySettings() {
        runCatching {
            adb.shell(oldSize?.let { "wm size " + it } ?: "wm size reset")
            adb.shell(oldDensity?.let { "wm density " + it } ?: "wm density reset")
        }.onSuccess {
            mutableState.update { it.copy(displayCountdown = null, message = "Настройки экрана восстановлены") }
        }.onFailure {
            mutableState.update { it.copy(displayCountdown = null, error = "Автооткат: " + it.message) }
        }
    }

    fun resetDisplaySettings() {
        viewModelScope.launch {
            runCatching {
                adb.shell("wm size reset")
                adb.shell("wm density reset")
            }.onSuccess {
                mutableState.update { it.copy(message = "Размер и плотность сброшены") }
            }.onFailure {
                mutableState.update { it.copy(error = "Сброс: " + it.message) }
            }
        }
    }

    fun reboot(mode: String = "") {
        runShell(if (mode.isBlank()) "reboot" else "reboot " + mode)
    }

    fun clearMessage() {
        mutableState.update { it.copy(message = null, error = null) }
    }

    override fun onCleared() {
        stopDiscovery()
        stopUploadServer()
        adb.disconnect()
        rollbackJob?.cancel()
        super.onCleared()
    }

    class Factory(private val context: Context) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(MainViewModel::class.java)) {
                return MainViewModel(context.applicationContext) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class")
        }
    }
}
