package com.greeeatt.adbmanager.data

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import java.util.concurrent.ConcurrentHashMap

data class AdbServiceRecord(
    val name: String,
    val type: String,
    val host: String,
    val port: Int
) {
    val isPairing: Boolean
        get() = type.contains("pairing", ignoreCase = true)
}

class AdbNsdDiscovery(context: Context) {
    private val appContext = context.applicationContext
    private val manager = appContext.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val wifi = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val listeners = ConcurrentHashMap<String, NsdManager.DiscoveryListener>()
    private var multicastLock: WifiManager.MulticastLock? = null

    fun start(onFound: (AdbServiceRecord) -> Unit, onError: (String) -> Unit = {}) {
        stop()
        runCatching {
            multicastLock = wifi?.createMulticastLock("android-adb-manager-mdns")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }
        listOf("_adb-tls-pairing._tcp.", "_adb-tls-connect._tcp.").forEach { serviceType ->
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) = Unit

                override fun onServiceFound(service: NsdServiceInfo) {
                    if (!service.serviceType.orEmpty().contains(serviceType.removeSuffix("."))) return
                    runCatching {
                        @Suppress("DEPRECATION")
                        manager.resolveService(service, object : NsdManager.ResolveListener {
                            override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                                onError("Не удалось разрешить " + info.serviceName + " (код " + errorCode + ")")
                            }

                            override fun onServiceResolved(info: NsdServiceInfo) {
                                val host = info.host?.hostAddress ?: return
                                onFound(
                                    AdbServiceRecord(
                                        name = info.serviceName.orEmpty(),
                                        type = info.serviceType.orEmpty(),
                                        host = host,
                                        port = info.port
                                    )
                                )
                            }
                        })
                    }.onFailure { onError(it.message ?: "Ошибка mDNS resolve") }
                }

                override fun onServiceLost(service: NsdServiceInfo) = Unit
                override fun onDiscoveryStopped(serviceType: String) = Unit

                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                    runCatching { manager.stopServiceDiscovery(this) }
                    onError("Не удалось начать mDNS " + serviceType + " (код " + errorCode + ")")
                }

                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                    runCatching { manager.stopServiceDiscovery(this) }
                }
            }
            listeners[serviceType] = listener
            runCatching {
                manager.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener)
            }.onFailure { onError(it.message ?: "Не удалось запустить mDNS") }
        }
    }

    fun stop() {
        listeners.values.forEach { listener ->
            runCatching { manager.stopServiceDiscovery(listener) }
        }
        listeners.clear()
        runCatching { multicastLock?.let { if (it.isHeld) it.release() } }
        multicastLock = null
    }
}
