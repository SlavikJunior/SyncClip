package io.github.slavikjunior.syncclip.core.lan

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import io.github.slavikjunior.syncclip.core.platform.AppLog
import io.github.slavikjunior.syncclip.core.platform.FailureLog
import io.github.slavikjunior.syncclip.core.platform.ignoreFailure
import java.util.ArrayDeque
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * NSD-дискавери Android через [NsdManager] (FR-2.1).
 *
 * `resolveService` на части версий Android не допускает параллельных вызовов,
 * поэтому найденные сервисы резолвятся по очереди: `onServiceFound` только
 * добавляет в очередь, а следующий резолв запускается после предыдущего.
 */
internal class AndroidNsdLanDiscovery(
    advertisement: LanAdvertisement,
    context: Context,
) : LanDiscovery {

    private val manager = context.applicationContext
        .getSystemService(Context.NSD_SERVICE) as NsdManager
    private val advertisement = advertisement

    private val state = MutableStateFlow<List<LanPeer>>(emptyList())
    override val peers: StateFlow<List<LanPeer>> = state.asStateFlow()

    private val found = mutableMapOf<String, LanPeer>()
    private val queue = ArrayDeque<NsdServiceInfo>()
    private var resolving = false

    private var registration: NsdManager.RegistrationListener? = null
    private var discovery: NsdManager.DiscoveryListener? = null

    override suspend fun start() = withContext(Dispatchers.Main) {
        if (discovery != null) {
            AppLog.d("LanNsd", "start ignored: already started")
            return@withContext
        }
        AppLog.i("LanNsd", "register", "deviceId" to advertisement.deviceId, "port" to advertisement.port)

        val info = NsdServiceInfo().apply {
            serviceName = advertisement.deviceId
            serviceType = SERVICE_TYPE
            port = advertisement.port
            setAttribute("userId", advertisement.userId)
            setAttribute("deviceId", advertisement.deviceId)
        }
        val registrationListener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) {
                AppLog.i("LanNsd", "service registered", "name" to info.serviceName)
            }

            override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) {
                // Без записи в журнал пир не узнает, что нас не видно по LAN, и
                // отправка будет вечно падать в fallback на сервер.
                FailureLog.report(
                    "AndroidNsdLanDiscovery.register",
                    IllegalStateException("NSD registration failed: $errorCode"),
                )
                AppLog.e("LanNsd", "registration failed", null, "errorCode" to errorCode)
                registration = null
            }

            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) = Unit
        }
        manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, registrationListener)
        registration = registrationListener

        val discoveryListener = object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                AppLog.e("LanNsd", "discovery start failed", null, "errorCode" to errorCode)
                FailureLog.report(
                    "AndroidNsdLanDiscovery.start",
                    IllegalStateException("NSD discovery failed: $errorCode"),
                )
                // По документации после неудачного старта discovery нужно
                // остановить, иначе повторный `start()` не сработает.
                ignoreFailure("AndroidNsdLanDiscovery.start") { manager.stopServiceDiscovery(this) }
                discovery = null
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit

            override fun onDiscoveryStarted(serviceType: String) {
                AppLog.i("LanNsd", "discovery started", "type" to serviceType)
            }

            override fun onDiscoveryStopped(serviceType: String) {
                AppLog.i("LanNsd", "discovery stopped", "type" to serviceType)
            }

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                AppLog.d("LanNsd", "service found", "name" to serviceInfo.serviceName)
                synchronized(queue) {
                    queue.addLast(serviceInfo)
                    if (!resolving) resolveNext()
                }
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                synchronized(found) {
                    val removed = found.remove(serviceInfo.serviceName) != null
                    AppLog.i("LanNsd", "service lost", "name" to serviceInfo.serviceName, "removed" to removed)
                    if (removed) state.value = found.values.toList()
                }
            }
        }
        manager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, discoveryListener)
        discovery = discoveryListener
    }

    override suspend fun stop() = withContext(Dispatchers.Main) {
        AppLog.i("LanNsd", "stop", "peers" to found.size)
        discovery?.let { service ->
            ignoreFailure("AndroidNsdLanDiscovery.stop") { manager.stopServiceDiscovery(service) }
        }
        registration?.let { service ->
            ignoreFailure("AndroidNsdLanDiscovery.stop") { manager.unregisterService(service) }
        }
        discovery = null
        registration = null
        synchronized(queue) {
            queue.clear()
            resolving = false
        }
        synchronized(found) {
            found.clear()
            state.value = emptyList()
        }
    }

    private fun resolveNext() {
        val next = synchronized(queue) { queue.pollFirst() }
        if (next == null) {
            resolving = false
            return
        }
        resolving = true
        // Вызов летит из binder-колбэка `onServiceFound`: необработанное
        // исключение здесь — краш процесса, поэтому сбой резолва не выходим
        // наружу, а пропускаем пир и берём следующий.
        val requested = runCatching {
            manager.resolveService(
                next,
                object : NsdManager.ResolveListener {
                    override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                        AppLog.w(
                            "LanNsd",
                            "resolve failed",
                            "name" to serviceInfo.serviceName,
                            "errorCode" to errorCode,
                        )
                        synchronized(queue) { resolving = false; resolveNextLocked() }
                    }

                    override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                        runCatching { onResolved(serviceInfo) }
                            .onFailure { FailureLog.report("AndroidNsdLanDiscovery.resolve", it) }
                        synchronized(queue) { resolving = false; resolveNextLocked() }
                    }
                },
            )
        }
        requested.onFailure { error ->
            FailureLog.report("AndroidNsdLanDiscovery.resolve", error)
            synchronized(queue) { resolving = false; resolveNextLocked() }
        }
    }

    private fun resolveNextLocked() {
        if (queue.isNotEmpty() && !resolving) resolveNext()
    }

    private fun onResolved(info: NsdServiceInfo) {
        val attributes = info.attributes
        if (attributes == null) {
            AppLog.d("LanNsd", "resolved: no attributes", "name" to info.serviceName)
            return
        }
        val userId = attributes["userId"]?.decodeToString()
        if (userId == null) {
            AppLog.d("LanNsd", "resolved: no userId", "name" to info.serviceName)
            return
        }
        val deviceId = attributes["deviceId"]?.decodeToString() ?: info.serviceName
        if (userId != advertisement.userId) {
            AppLog.v("LanNsd", "resolved: foreign user", "name" to info.serviceName)
            return
        }
        if (deviceId == advertisement.deviceId) {
            AppLog.v("LanNsd", "resolved: self", "deviceId" to deviceId)
            return
        }
        val host = info.host?.hostAddress
        if (host == null) {
            AppLog.w("LanNsd", "resolved: no host", "deviceId" to deviceId)
            return
        }
        AppLog.i("LanNsd", "peer resolved", "deviceId" to deviceId, "host" to host, "port" to info.port)

        synchronized(found) {
            found[deviceId] = LanPeer(
                deviceId = deviceId,
                userId = userId,
                host = host,
                port = info.port,
            )
            state.value = found.values.toList()
        }
    }

    private companion object {
        const val SERVICE_TYPE = "_syncclip._tcp"
    }
}
