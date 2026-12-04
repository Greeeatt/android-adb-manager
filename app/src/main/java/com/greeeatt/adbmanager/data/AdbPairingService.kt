package com.greeeatt.adbmanager.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.util.Log
import com.greeeatt.adbmanager.MainActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.util.Collections

class AdbPairingService : Service() {

    companion object {
        private const val TAG = "AdbPairingService"
        private const val CHANNEL_ID = "adb_pairing"
        private const val NOTIFICATION_ID = 4107
        private const val ACTION_START = "com.greeeatt.adbmanager.action.START_PAIRING"
        private const val ACTION_PAIR = "com.greeeatt.adbmanager.action.SUBMIT_PAIRING"
        private const val ACTION_STOP = "com.greeeatt.adbmanager.action.STOP_PAIRING"
        private const val EXTRA_PORT = "pairing_port"
        private const val REMOTE_INPUT_KEY = "pairing_code"
        private const val REQUEST_STOP = 4108
        private const val TLS_PAIRING = "_adb-tls-pairing._tcp."
        private const val LOOPBACK = "127.0.0.1"

        fun startIntent(context: Context): Intent =
            Intent(context, AdbPairingService::class.java).setAction(ACTION_START)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val notificationManager by lazy { getSystemService(NotificationManager::class.java) }
    private val nsdManager by lazy { getSystemService(NsdManager::class.java) }
    private val wifiManager by lazy { getSystemService(Context.WIFI_SERVICE) as? WifiManager }

    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private var currentPort: Int = -1
    private var currentServiceName: String? = null
    private var pairingInProgress = false

    override fun onCreate() {
        super.onCreate()
        notificationManager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "Сопряжение ADB",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Поиск службы беспроводного сопряжения Android и ввод кода"
                setSound(null, null)
                setShowBadge(false)
            }
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                startInForeground(searchingNotification())
                startSearch()
            }
            ACTION_PAIR -> {
                val port = intent.getIntExtra(EXTRA_PORT, -1)
                val code = RemoteInput.getResultsFromIntent(intent)
                    ?.getCharSequence(REMOTE_INPUT_KEY)
                    ?.toString()
                    .orEmpty()
                startInForeground(workingNotification())
                stopSearch()
                submitPairing(port, code)
            }
            ACTION_STOP -> {
                stopSearch()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            else -> return START_NOT_STICKY
        }
        return START_NOT_STICKY
    }

    private fun startInForeground(notification: Notification) {
        startForeground(NOTIFICATION_ID, notification)
    }

    private fun startSearch() {
        if (discoveryListener != null || pairingInProgress) return
        currentPort = -1
        currentServiceName = null

        runCatching {
            multicastLock = wifiManager?.createMulticastLock("android-adb-manager-pairing")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }

        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {
                Log.d(TAG, "mDNS discovery started: $serviceType")
            }

            override fun onServiceFound(service: NsdServiceInfo) {
                if (!service.serviceType.orEmpty().contains(TLS_PAIRING.removeSuffix("."))) return
                @Suppress("DEPRECATION")
                nsdManager.resolveService(service, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                        Log.w(TAG, "Pairing service resolve failed: $errorCode")
                    }

                    override fun onServiceResolved(info: NsdServiceInfo) {
                        val address = info.host ?: return
                        if (!isLocalAddress(address) || !isPortInUse(info.port)) return
                        if (currentPort == info.port) return
                        currentPort = info.port
                        currentServiceName = info.serviceName
                        Log.i(TAG, "Local ADB pairing service found at 127.0.0.1:${info.port}")
                        notificationManager.notify(NOTIFICATION_ID, serviceFoundNotification(info.port))
                    }
                })
            }

            override fun onServiceLost(service: NsdServiceInfo) {
                if (service.serviceName == currentServiceName && !pairingInProgress) {
                    currentPort = -1
                    currentServiceName = null
                    notificationManager.notify(NOTIFICATION_ID, searchingNotification())
                }
            }

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                Log.e(TAG, "mDNS discovery failed: $serviceType ($errorCode)")
                showResult(false, "Не удалось найти службу сопряжения (код $errorCode)")
            }

            override fun onDiscoveryStopped(serviceType: String) {
                Log.d(TAG, "mDNS discovery stopped: $serviceType")
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                Log.w(TAG, "mDNS stop failed: $serviceType ($errorCode)")
            }
        }

        discoveryListener = listener
        runCatching {
            nsdManager.discoverServices(TLS_PAIRING, NsdManager.PROTOCOL_DNS_SD, listener)
        }.onFailure {
            Log.e(TAG, "Could not start mDNS discovery", it)
            showResult(false, it.message ?: "Не удалось запустить поиск")
        }
    }

    private fun stopSearch() {
        discoveryListener?.let { listener ->
            runCatching { nsdManager.stopServiceDiscovery(listener) }
        }
        discoveryListener = null
        runCatching { multicastLock?.let { if (it.isHeld) it.release() } }
        multicastLock = null
    }

    private fun submitPairing(port: Int, code: String) {
        if (port !in 1..65535 || !code.matches(Regex("\\d{6}"))) {
            showResult(false, "Введите шестизначный код сопряжения")
            return
        }
        pairingInProgress = true
        scope.launch {
            val result = runCatching {
                AdbRepository(applicationContext).pairTls(LOOPBACK, port, code)
            }
            if (result.isSuccess) {
                showResult(true, "Сопряжение завершено. Вернитесь в приложение и найдите TLS-службу.")
            } else {
                val error = result.exceptionOrNull()
                if (error !is CancellationException) Log.e(TAG, "Pairing failed", error)
                showResult(false, error?.message ?: "Не удалось выполнить сопряжение")
            }
            pairingInProgress = false
        }
    }

    private fun showResult(success: Boolean, message: String) {
        stopSearch()
        stopForeground(STOP_FOREGROUND_REMOVE)
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setColor(0xFF4779D8.toInt())
            .setContentTitle(if (success) "Сопряжение выполнено" else "Ошибка сопряжения")
            .setContentText(message)
            .setStyle(Notification.BigTextStyle().bigText(message))
            .setContentIntent(openAppPendingIntent())
            .setAutoCancel(true)
            .setOngoing(false)
            .build()
        notificationManager.notify(NOTIFICATION_ID, notification)
        stopSelf()
    }

    private fun searchingNotification(): Notification =
        Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setColor(0xFF4779D8.toInt())
            .setContentTitle("Поиск службы сопряжения")
            .setContentText("Откройте Wireless debugging и выберите «Сопряжение с помощью кода»")
            .setContentIntent(openAppPendingIntent())
            .setOngoing(true)
            .addAction(stopAction())
            .build()

    private fun serviceFoundNotification(port: Int): Notification {
        val remoteInput = RemoteInput.Builder(REMOTE_INPUT_KEY)
            .setLabel("6-значный код")
            .build()
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val replyIntent = Intent(this, AdbPairingService::class.java)
            .setAction(ACTION_PAIR)
            .putExtra(EXTRA_PORT, port)
        val replyPendingIntent = PendingIntent.getForegroundService(this, port, replyIntent, flags)
        val action = Notification.Action.Builder(
            null,
            "Ввести код подключения",
            replyPendingIntent
        ).addRemoteInput(remoteInput).build()

        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setColor(0xFF4779D8.toInt())
            .setContentTitle("Служба найдена")
            .setContentText("Разверните уведомление и введите код подключения")
            .setContentIntent(openAppPendingIntent())
            .setOngoing(true)
            .addAction(action)
            .build()
    }

    private fun workingNotification(): Notification =
        Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setColor(0xFF4779D8.toInt())
            .setContentTitle("Выполняется сопряжение")
            .setContentText("Проверка кода и установка доверия ADB")
            .setOngoing(true)
            .build()

    private fun stopAction(): Notification.Action {
        val intent = Intent(this, AdbPairingService::class.java).setAction(ACTION_STOP)
        val pendingIntent = PendingIntent.getService(
            this,
            REQUEST_STOP,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Action.Builder(null, "Остановить поиск", pendingIntent).build()
    }

    private fun openAppPendingIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun isLocalAddress(address: InetAddress): Boolean = runCatching {
        Collections.list(NetworkInterface.getNetworkInterfaces()).any { network ->
            Collections.list(network.inetAddresses).any { it.hostAddress == address.hostAddress }
        }
    }.getOrDefault(false)

    private fun isPortInUse(port: Int): Boolean = try {
        ServerSocket().use {
            it.bind(InetSocketAddress(LOOPBACK, port), 1)
            false
        }
    } catch (_: IOException) {
        true
    }

    override fun onTimeout(startId: Int) {
        showResult(false, "Время поиска истекло. Запустите сопряжение ещё раз.")
    }

    override fun onDestroy() {
        stopSearch()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
