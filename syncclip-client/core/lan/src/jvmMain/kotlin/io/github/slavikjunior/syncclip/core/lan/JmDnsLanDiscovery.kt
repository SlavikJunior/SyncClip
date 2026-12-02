package io.github.slavikjunior.syncclip.core.lan

import io.github.slavikjunior.syncclip.core.platform.AppLog
import io.github.slavikjunior.syncclip.core.platform.ignoreFailure
import javax.jmdns.JmDNS
import javax.jmdns.ServiceEvent
import javax.jmdns.ServiceInfo
import javax.jmdns.ServiceListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * mDNS-дискавери для Desktop через JmDNS (ADR-003).
 *
 * Публикует `_syncclip._tcp.local.` с TXT `userId`/`deviceId`, слушает чужие
 * анонсы и резолвит адрес. Пиры фильтруются по `userId`: чужие аккаунты в той
 * же сети не должны получать буфер.
 */
internal class JmDnsLanDiscovery(
    private val advertisement: LanAdvertisement,
) : LanDiscovery {

    private val state = MutableStateFlow<List<LanPeer>>(emptyList())
    override val peers: StateFlow<List<LanPeer>> = state.asStateFlow()

    private var jmDns: JmDNS? = null
    private var listener: ServiceListener? = null
    private var registered: ServiceInfo? = null
    private val found = mutableMapOf<String, LanPeer>()

    override suspend fun start() = withContext(Dispatchers.IO) {
        if (jmDns != null) {
            AppLog.d("LanMdns", "start ignored: already started")
            return@withContext
        }
        AppLog.i("LanMdns", "create", "deviceId" to advertisement.deviceId, "port" to advertisement.port)
        val instance = JmDNS.create()
        jmDns = instance

        val info = ServiceInfo.create(
            SERVICE_TYPE,
            advertisement.deviceId,
            advertisement.port,
            0,
            0,
            mapOf(
                "userId" to advertisement.userId,
                "deviceId" to advertisement.deviceId,
            ),
        )
        instance.registerService(info)
        registered = info
        AppLog.i("LanMdns", "service registered", "name" to info.name)

        val serviceListener = object : ServiceListener {
            override fun serviceAdded(event: ServiceEvent) {
                AppLog.d("LanMdns", "service added", "name" to event.name)
                // `true` — ждать полного резолва, иначе hostAddresses пустые.
                instance.requestServiceInfo(event.type, event.name, true)
            }

            override fun serviceResolved(event: ServiceEvent) {
                onResolved(event.info)
            }

            override fun serviceRemoved(event: ServiceEvent) {
                AppLog.i("LanMdns", "service removed", "name" to event.name)
                remove(event.name)
            }
        }
        instance.addServiceListener(SERVICE_TYPE, serviceListener)
        listener = serviceListener
        AppLog.i("LanMdns", "listening", "type" to SERVICE_TYPE)
    }

    override suspend fun stop() = withContext(Dispatchers.IO) {
        val instance = jmDns ?: return@withContext
        AppLog.i("LanMdns", "stop", "peers" to found.size)
        listener?.let { service ->
            ignoreFailure("JmDnsLanDiscovery.stop") { instance.removeServiceListener(SERVICE_TYPE, service) }
        }
        registered?.let { service ->
            ignoreFailure("JmDnsLanDiscovery.stop") { instance.unregisterService(service) }
        }
        ignoreFailure("JmDnsLanDiscovery.stop") { instance.close() }
        jmDns = null
        listener = null
        registered = null
        synchronized(found) {
            found.clear()
            state.value = emptyList()
        }
    }

    private fun onResolved(info: ServiceInfo) {
        val userId = info.getPropertyString("userId")
        if (userId == null) {
            AppLog.d("LanMdns", "resolved: no userId", "name" to info.name)
            return
        }
        val deviceId = info.getPropertyString("deviceId") ?: info.name
        if (userId != advertisement.userId) {
            AppLog.v("LanMdns", "resolved: foreign user", "name" to info.name)
            return
        }
        if (deviceId == advertisement.deviceId) {
            AppLog.v("LanMdns", "resolved: self", "deviceId" to deviceId)
            return
        }

        val address = info.inet4Addresses.firstOrNull()
            ?: info.inetAddresses.firstOrNull()
        if (address == null) {
            AppLog.w("LanMdns", "resolved: no address", "deviceId" to deviceId)
            return
        }
        val host = address.hostAddress
        if (host == null) {
            AppLog.w("LanMdns", "resolved: no hostAddress", "deviceId" to deviceId)
            return
        }
        AppLog.i("LanMdns", "peer resolved", "deviceId" to deviceId, "host" to host, "port" to info.port)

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

    private fun remove(serviceName: String) {
        synchronized(found) {
            val removed = found.entries.removeAll { (_, peer) -> peer.deviceId == serviceName }
            if (removed) state.value = found.values.toList()
        }
    }

    private companion object {
        const val SERVICE_TYPE = "_syncclip._tcp.local."
    }
}
