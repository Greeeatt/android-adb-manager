package com.greeeatt.adbmanager.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.greeeatt.adbmanager.data.AdbServiceRecord
import com.greeeatt.adbmanager.model.AppAction
import com.greeeatt.adbmanager.model.AppEntry
import com.greeeatt.adbmanager.model.AppFilter
import com.greeeatt.adbmanager.model.DebloatAdvisor
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import java.util.Locale

private enum class MainTab(val label: String) {
    APPS("Приложения"),
    CONNECT("ADB"),
    INSTALLER("Установка"),
    SHELL("Shell"),
    TOOLS("Инструменты")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(viewModel: MainViewModel) {
    val state by viewModel.uiState.collectAsState()
    var selectedTab by rememberSaveable { mutableStateOf(MainTab.APPS) }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(state.message, state.error) {
        val message = state.error ?: state.message
        if (!message.isNullOrBlank()) snackbar.showSnackbar(message)
        viewModel.clearMessage()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Android ADB Manager", style = MaterialTheme.typography.titleLarge)
                        Text(
                            state.connectionStatus,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (state.isConnected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = viewModel::refreshApps) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Обновить список")
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                MainTab.entries.forEach { tab ->
                    val icon = when (tab) {
                        MainTab.APPS -> Icons.Filled.Apps
                        MainTab.CONNECT -> Icons.Filled.Wifi
                        MainTab.INSTALLER -> Icons.Filled.CloudUpload
                        MainTab.SHELL -> Icons.Filled.Terminal
                        MainTab.TOOLS -> Icons.Filled.Build
                    }
                    NavigationBarItem(
                        selected = selectedTab == tab,
                        onClick = { selectedTab = tab },
                        icon = { Icon(icon, contentDescription = tab.label) },
                        label = { Text(tab.label, maxLines = 1) }
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            when (selectedTab) {
                MainTab.APPS -> AppsScreen(state, viewModel)
                MainTab.CONNECT -> ConnectScreen(state, viewModel)
                MainTab.INSTALLER -> InstallerScreen(state, viewModel)
                MainTab.SHELL -> ShellScreen(state, viewModel)
                MainTab.TOOLS -> ToolsScreen(state, viewModel)
            }
        }
    }
}

@Composable
private fun AppsScreen(state: ManagerUiState, viewModel: MainViewModel) {
    var query by rememberSaveable { mutableStateOf("") }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var sortMenu by remember { mutableStateOf(false) }
    var sortBy by rememberSaveable { mutableStateOf("name") }
    var pendingAction by remember { mutableStateOf<Pair<List<String>, AppAction>?>(null) }
    var showRemoved by remember { mutableStateOf(false) }

    val filtered = remember(state.apps, state.filter, query, sortBy) {
        val matching = state.apps.filter { app ->
            val filterMatches = when (state.filter) {
                AppFilter.ALL -> true
                AppFilter.USER -> !app.isSystem
                AppFilter.SYSTEM -> app.isSystem
                AppFilter.DISABLED -> !app.enabled
            }
            filterMatches && (
                query.isBlank() ||
                    app.label.contains(query, ignoreCase = true) ||
                    app.packageName.contains(query, ignoreCase = true)
                )
        }
        when (sortBy) {
            "size" -> matching.sortedByDescending { it.apkSizeBytes }
            "date" -> matching.sortedByDescending { it.firstInstallTime }
            else -> matching.sortedBy { it.label.lowercase() }
        }
    }

    pendingAction?.let { request ->
        val packages = request.first
        val action = request.second
        AlertDialog(
            onDismissRequest = { pendingAction = null },
            title = { Text(action.title) },
            text = {
                Text(
                    when (action) {
                        AppAction.UNINSTALL ->
                            "Пакет будет удалён только для пользователя 0. Для системного пакета обычно доступно восстановление через install-existing. Продолжить?"
                        AppAction.CLEAR_DATA ->
                            "Все данные и настройки приложения будут удалены без возможности отмены. Продолжить?"
                        else -> "Выполнить операцию для " + packages.size + " пакетов?"
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.runAppAction(packages, action)
                    pendingAction = null
                    selected = emptySet()
                }) { Text("Продолжить") }
            },
            dismissButton = { TextButton(onClick = { pendingAction = null }) { Text("Отмена") } }
        )
    }

    if (showRemoved) {
        AlertDialog(
            onDismissRequest = { showRemoved = false },
            title = { Text("Удалённые для пользователя пакеты") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    state.removedPackages.forEach { packageName ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(packageName, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = {
                                viewModel.restorePackage(packageName)
                                showRemoved = false
                            }) { Text("Восстановить") }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showRemoved = false }) { Text("Закрыть") }
            }
        )
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Поиск по названию или package name") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            AppFilter.entries.forEach { filter ->
                FilterChip(
                    selected = state.filter == filter,
                    onClick = { viewModel.setFilter(filter) },
                    label = { Text(filter.title, maxLines = 1) }
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(filtered.size.toString() + " приложений", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.weight(1f))
            Box {
                TextButton(onClick = { sortMenu = true }) {
                    Text("Сортировка: " + when (sortBy) {
                        "size" -> "размер"
                        "date" -> "дата установки"
                        else -> "имя"
                    })
                }
                DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                    listOf(
                        "name" to "По имени",
                        "size" to "По размеру APK",
                        "date" to "По дате установки"
                    ).forEach { item ->
                        DropdownMenuItem(
                            text = { Text(item.second) },
                            onClick = { sortBy = item.first; sortMenu = false }
                        )
                    }
                }
            }
        }
        if (selected.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 5.dp).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(selected.size.toString() + " выбрано")
                OutlinedButton(onClick = { pendingAction = selected.toList() to AppAction.FREEZE }) {
                    Text("Заморозить")
                }
                OutlinedButton(onClick = { pendingAction = selected.toList() to AppAction.ENABLE }) {
                    Text("Включить")
                }
                OutlinedButton(onClick = { pendingAction = selected.toList() to AppAction.UNINSTALL }) {
                    Text("Удалить")
                }
            }
        }
        if (state.removedPackages.isNotEmpty()) {
            TextButton(onClick = { showRemoved = true }) {
                Text("Восстановить удалённые пакеты (" + state.removedPackages.size + ")")
            }
        }
        if (!state.isConnected) {
            Text(
                "Список получен через PackageManager. Для действий над пакетами подключите ADB на вкладке ADB.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (state.isLoadingApps) {
            CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).padding(10.dp))
        }
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(filtered, key = { it.packageName }) { app ->
                AppRow(
                    app = app,
                    selected = app.packageName in selected,
                    onSelected = { checked ->
                        selected = if (checked) selected + app.packageName else selected - app.packageName
                    },
                    onAction = { action ->
                        if (action == AppAction.UNINSTALL || action == AppAction.CLEAR_DATA) {
                            pendingAction = listOf(app.packageName) to action
                        } else {
                            viewModel.runAppAction(listOf(app.packageName), action)
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun AppRow(
    app: AppEntry,
    selected: Boolean,
    onSelected: (Boolean) -> Unit,
    onAction: (AppAction) -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val iconBitmap = remember(app.packageName) {
        runCatching { app.icon.toBitmap(88, 88).asImageBitmap() }.getOrNull()
    }

    Card {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(checked = selected, onCheckedChange = onSelected)
            if (iconBitmap != null) {
                Image(iconBitmap, contentDescription = null, modifier = Modifier.size(42.dp))
            } else {
                Icon(Icons.Filled.Apps, contentDescription = null, modifier = Modifier.size(42.dp))
            }
            Spacer(Modifier.width(9.dp))
            Column(Modifier.weight(1f)) {
                Text(app.label, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(app.packageName, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "v" + app.versionName + " · " + formatBytes(app.apkSizeBytes) + " · " +
                        if (app.isSystem) "Системное" else "Пользовательское",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    DebloatAdvisor.recommendation(app.packageName).title,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "Действия")
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    val actions = listOf(
                        if (app.enabled) AppAction.FREEZE else AppAction.ENABLE,
                        AppAction.CLEAR_DATA,
                        AppAction.UNINSTALL,
                        AppAction.EXTRACT
                    )
                    actions.forEach { action ->
                        DropdownMenuItem(
                            text = { Text(action.title) },
                            onClick = { menuExpanded = false; onAction(action) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectScreen(state: ManagerUiState, viewModel: MainViewModel) {
    val context = LocalContext.current
    var host by rememberSaveable { mutableStateOf("127.0.0.1") }
    var pairingPort by rememberSaveable { mutableStateOf("") }
    var tlsPort by rememberSaveable { mutableStateOf("") }
    var pairingCode by rememberSaveable { mutableStateOf("") }
    var tcpPort by rememberSaveable { mutableStateOf("5555") }

    val pairingServices = state.services.filter { it.isPairing }
    val connectServices = state.services.filterNot { it.isPairing }

    LaunchedEffect(pairingServices.firstOrNull()?.host, pairingServices.firstOrNull()?.port) {
        pairingServices.firstOrNull()?.let {
            host = it.host
            pairingPort = it.port.toString()
        }
    }
    LaunchedEffect(connectServices.firstOrNull()?.host, connectServices.firstOrNull()?.port) {
        connectServices.firstOrNull()?.let {
            host = it.host
            tlsPort = it.port.toString()
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Text("Подключение к ADB", style = MaterialTheme.typography.titleLarge)
        Text(
            "Без root. Включите «Для разработчиков → Беспроводная отладка». Для Android 11+ используйте pairing, для Android 8–10 и ТВ — заранее включённый TCP/IP.",
            style = MaterialTheme.typography.bodyMedium
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = viewModel::startDiscovery, enabled = !state.isDiscovering) {
                Text(if (state.isDiscovering) "Поиск…" else "Поиск mDNS")
            }
            OutlinedButton(onClick = viewModel::stopDiscovery, enabled = state.isDiscovering) {
                Text("Остановить")
            }
        }
        if (state.services.isNotEmpty()) {
            Text("Найденные сервисы", fontWeight = FontWeight.SemiBold)
            state.services.forEach { service ->
                ServiceCard(service) {
                    host = service.host
                    if (service.isPairing) {
                        pairingPort = service.port.toString()
                    } else {
                        tlsPort = service.port.toString()
                        viewModel.connectTls(service.host, service.port)
                    }
                }
            }
        }
        Divider()
        Text("Wireless debugging · Android 11+", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = host, onValueChange = { host = it },
            label = { Text("IP-адрес") }, modifier = Modifier.fillMaxWidth(), singleLine = true
        )
        OutlinedTextField(
            value = pairingPort, onValueChange = { pairingPort = it.filter(Char::isDigit) },
            label = { Text("Pairing port") }, modifier = Modifier.fillMaxWidth(), singleLine = true
        )
        OutlinedTextField(
            value = pairingCode, onValueChange = { pairingCode = it.filter(Char::isDigit).take(6) },
            label = { Text("6-значный код сопряжения") }, modifier = Modifier.fillMaxWidth(), singleLine = true
        )
        Button(
            onClick = { viewModel.pair(host, pairingPort.toIntOrNull() ?: 0, pairingCode) },
            enabled = pairingPort.toIntOrNull() != null && pairingCode.length == 6
        ) { Text("Сопрячь устройство") }
        OutlinedTextField(
            value = tlsPort, onValueChange = { tlsPort = it.filter(Char::isDigit) },
            label = { Text("TLS connect port") }, modifier = Modifier.fillMaxWidth(), singleLine = true
        )
        Button(
            onClick = { viewModel.connectTls(host, tlsPort.toIntOrNull() ?: 0) },
            enabled = tlsPort.toIntOrNull() != null
        ) { Text("Подключиться TLS") }

        Divider()
        Text("Классический ADB TCP/IP · Android 8–10 / ТВ", style = MaterialTheme.typography.titleMedium)
        Text(
            "Порт 5555 должен быть заранее включён на целевом устройстве. Обычное приложение не может включить этот режим без уже имеющегося привилегированного канала.",
            style = MaterialTheme.typography.bodySmall
        )
        OutlinedTextField(
            value = tcpPort, onValueChange = { tcpPort = it.filter(Char::isDigit) },
            label = { Text("TCP port") }, modifier = Modifier.fillMaxWidth(), singleLine = true
        )
        Button(
            onClick = { viewModel.connectTcp(host, tcpPort.toIntOrNull() ?: 5555) },
            enabled = tcpPort.toIntOrNull() != null
        ) { Text("Подключиться TCP") }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
                }.onFailure {
                    context.startActivity(Intent(Settings.ACTION_SETTINGS))
                }
            }) { Text("Настройки разработчика") }
            if (state.isConnected) {
                Button(onClick = viewModel::disconnect) { Text("Отключить") }
            }
        }
        Text(
            "Код pairing показывается в системном окне. Настройки можно открыть рядом в режиме разделённого экрана и ввести код вручную.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ServiceCard(service: AdbServiceRecord, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(
            Modifier.fillMaxWidth().padding(11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.Wifi, contentDescription = null)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(if (service.isPairing) "Pairing service" else "TLS connect service", fontWeight = FontWeight.SemiBold)
                Text(service.host + ":" + service.port)
                Text(service.name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text("Выбрать", color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun InstallerScreen(state: ManagerUiState, viewModel: MainViewModel) {
    val qrBitmap = remember(state.serverUrl) { state.serverUrl?.let(::createQrBitmap) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Установка APK по Wi‑Fi", style = MaterialTheme.typography.titleLarge)
        Text(
            "Запустите локальный HTTP-сервер на порту 8080. Откройте QR-ссылку на другом устройстве в той же Wi‑Fi сети и отправьте .apk, .apks или .xapk."
        )
        if (!state.serverRunning) {
            Button(
                onClick = viewModel::startUploadServer,
                modifier = Modifier.fillMaxWidth(),
                enabled = state.isConnected
            ) { Text("Запустить сервер") }
        } else {
            Button(onClick = viewModel::stopUploadServer, modifier = Modifier.fillMaxWidth()) {
                Text("Остановить сервер")
            }
            qrBitmap?.let {
                Image(it.asImageBitmap(), contentDescription = "QR-код загрузки", modifier = Modifier.size(220.dp))
            }
            state.serverUrl?.let { url ->
                SelectionContainer { Text(url, fontWeight = FontWeight.SemiBold) }
            }
            Text(
                "Сервер доступен устройствам в локальной сети, знающим URL. Не запускайте его в публичных сетях.",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
        if (!state.isConnected) {
            Text("Для установки требуется активное ADB-подключение.", color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun ShellScreen(state: ManagerUiState, viewModel: MainViewModel) {
    var command by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current
    Column(
        Modifier.fillMaxSize().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("ADB Shell · UID shell (2000)", style = MaterialTheme.typography.titleLarge)
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            listOf(
                "getprop ro.product.model" to "Модель",
                "pm list packages -f" to "Пакеты",
                "top -n 1" to "Процессы",
                "logcat -d -t 200" to "Logcat",
                "reboot" to "Перезагрузка"
            ).forEach { item ->
                OutlinedButton(onClick = { viewModel.runShell(item.first) }) { Text(item.second) }
            }
        }
        OutlinedTextField(
            value = command, onValueChange = { command = it },
            label = { Text("Команда shell") }, modifier = Modifier.fillMaxWidth(), singleLine = true
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { viewModel.runShell(command); command = "" },
                enabled = command.isNotBlank() && state.isConnected
            ) { Text("Выполнить") }
            OutlinedButton(onClick = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("ADB output", state.shellOutput))
            }) {
                Icon(Icons.Filled.ContentCopy, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("Копировать")
            }
        }
        if (state.commandHistory.isNotEmpty()) {
            Text("История", style = MaterialTheme.typography.labelLarge)
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                state.commandHistory.take(5).forEach { item ->
                    OutlinedButton(onClick = { command = item }) {
                        Text(item, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        OutlinedTextField(
            value = state.shellOutput, onValueChange = {}, readOnly = true,
            modifier = Modifier.fillMaxSize().weight(1f), label = { Text("Вывод") }
        )
    }
}

@Composable
private fun ToolsScreen(state: ManagerUiState, viewModel: MainViewModel) {
    var size by rememberSaveable { mutableStateOf("") }
    var density by rememberSaveable { mutableStateOf("") }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Экран и система", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(
            value = size, onValueChange = { size = it },
            label = { Text("Разрешение W×H, например 1080x2400") },
            modifier = Modifier.fillMaxWidth(), singleLine = true
        )
        OutlinedTextField(
            value = density, onValueChange = { density = it.filter(Char::isDigit) },
            label = { Text("Плотность DPI, например 420") },
            modifier = Modifier.fillMaxWidth(), singleLine = true
        )
        Button(
            onClick = { viewModel.applyDisplaySettings(size.ifBlank { null }, density.ifBlank { null }) },
            modifier = Modifier.fillMaxWidth(),
            enabled = state.isConnected && (size.isNotBlank() || density.isNotBlank())
        ) { Text("Применить · автооткат через 15 секунд") }

        state.displayCountdown?.let { seconds ->
            Card {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Text("Проверьте отображение. Автооткат через " + seconds + " сек.")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = viewModel::confirmDisplaySettings) { Text("Оставить") }
                        OutlinedButton(onClick = viewModel::rollbackDisplaySettingsNow) { Text("Откатить") }
                    }
                }
            }
        }
        OutlinedButton(
            onClick = viewModel::resetDisplaySettings,
            modifier = Modifier.fillMaxWidth(),
            enabled = state.isConnected
        ) { Text("Сбросить размер и DPI") }
        Divider()
        Text("Перезагрузка", style = MaterialTheme.typography.titleMedium)
        Button(
            onClick = { viewModel.reboot() },
            modifier = Modifier.fillMaxWidth(),
            enabled = state.isConnected
        ) { Text("Обычная перезагрузка") }
        OutlinedButton(
            onClick = { viewModel.reboot("recovery") },
            modifier = Modifier.fillMaxWidth(),
            enabled = state.isConnected
        ) { Text("Recovery") }
        OutlinedButton(
            onClick = { viewModel.reboot("bootloader") },
            modifier = Modifier.fillMaxWidth(),
            enabled = state.isConnected
        ) { Text("Bootloader") }
        Text(
            "Доступность Recovery и Bootloader зависит от прошивки и загрузчика. Команды выполняются через ADB shell.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun createQrBitmap(value: String): Bitmap? = runCatching {
    val matrix = QRCodeWriter().encode(value, BarcodeFormat.QR_CODE, 480, 480)
    Bitmap.createBitmap(matrix.width, matrix.height, Bitmap.Config.ARGB_8888).apply {
        for (x in 0 until matrix.width) {
            for (y in 0 until matrix.height) {
                setPixel(x, y, if (matrix[x, y]) Color.BLACK else Color.WHITE)
            }
        }
    }
}.getOrNull()

private fun formatBytes(bytes: Long): String = when {
    bytes <= 0L -> "—"
    bytes >= 1024L * 1024L -> String.format(Locale.getDefault(), "%.1f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> String.format(Locale.getDefault(), "%.0f KB", bytes / 1024.0)
    else -> bytes.toString() + " B"
}
