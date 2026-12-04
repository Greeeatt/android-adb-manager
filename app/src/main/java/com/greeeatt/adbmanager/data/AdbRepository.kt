package com.greeeatt.adbmanager.data

import android.content.Context
import io.github.rhythmcache.adb.AdbClient
import io.github.rhythmcache.adb.FileKeyProvider
import io.github.rhythmcache.adb.io.RandomAccessSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream
import java.util.Collections
import java.util.zip.ZipFile

class AdbRepository(context: Context) {
    private val appContext = context.applicationContext
    private val keyFile = File(appContext.filesDir, "adb/adbkey").apply { parentFile?.mkdirs() }
    private val keyProvider = FileKeyProvider(keyFile)

    @Volatile
    private var client: AdbClient? = null

    suspend fun pairTls(host: String, port: Int, code: String) = withContext(Dispatchers.IO) {
        require(port in 1..65535) { "Некорректный pairing port" }
        require(code.matches(Regex("\\d{6}"))) { "Код pairing должен содержать 6 цифр" }
        val result = AdbClient.pairTls(host, port, code, keyProvider)
        check(result.isSuccess) {
            result.exceptionOrNull()?.message ?: "ADB pairing завершился ошибкой"
        }
    }

    suspend fun connectTls(host: String, port: Int) = withContext(Dispatchers.IO) {
        require(port in 1..65535) { "Некорректный TLS port" }
        closeClient()
        client = AdbClient.connectTls(host, port, keyProvider)
    }

    suspend fun connectTcp(host: String, port: Int) = withContext(Dispatchers.IO) {
        require(port in 1..65535) { "Некорректный TCP port" }
        closeClient()
        client = AdbClient.connectTcp(host, port, keyProvider)
    }

    suspend fun shell(command: String): String = withContext(Dispatchers.IO) {
        val active = requireNotNull(client) { "Сначала подключитесь к ADB" }
        val result = active.shell(command)
        val output = buildString {
            append(result.stdoutText)
            if (result.stderrText.isNotBlank()) {
                if (isNotEmpty()) append('\n')
                append(result.stderrText)
            }
        }
        check(result.isSuccess) {
            output.ifBlank { "Shell завершился с кодом " + result.exitCode }
        }
        output.ifBlank { "OK" }
    }

    suspend fun install(file: File): String = withContext(Dispatchers.IO) {
        val active = requireNotNull(client) { "Сначала подключитесь к ADB" }
        require(file.isFile && file.length() > 0) { "Файл APK пуст или отсутствует" }
        if (file.extension.equals("apk", ignoreCase = true)) {
            active.install.install(file).collect { }
        } else {
            installSplitArchive(active, file)
        }
        "Установка завершена: " + file.name
    }

    private suspend fun installSplitArchive(active: AdbClient, archive: File) {
        val splitDir = File(appContext.cacheDir, "adb-splits").apply {
            deleteRecursively()
            mkdirs()
        }
        try {
            val sources = ZipFile(archive).use { zip ->
                Collections.list(zip.entries())
                    .filter { !it.isDirectory && it.name.endsWith(".apk", ignoreCase = true) }
                    .mapIndexed { index, entry ->
                        val output = File(splitDir, index.toString() + "_" + File(entry.name).name)
                        zip.getInputStream(entry).use { input ->
                            output.outputStream().use { out -> input.copyTo(out) }
                        }
                        output.name to RandomAccessSource.of(output)
                    }
            }
            require(sources.isNotEmpty()) { "Архив не содержит APK-файлов" }
            require(sources.any { it.first.contains("base.apk", ignoreCase = true) }) {
                "В split-архиве отсутствует base.apk"
            }
            active.install.installMultiple(sources, flags = listOf("-r")).collect { }
        } finally {
            splitDir.deleteRecursively()
        }
    }

    suspend fun pull(remotePath: String, output: OutputStream) = withContext(Dispatchers.IO) {
        requireNotNull(client) { "Сначала подключитесь к ADB" }.sync.pull(remotePath, output)
    }

    fun isConnected(): Boolean = client?.isClosed == false

    fun disconnect() = closeClient()

    private fun closeClient() {
        runCatching { client?.close() }
        client = null
    }
}
