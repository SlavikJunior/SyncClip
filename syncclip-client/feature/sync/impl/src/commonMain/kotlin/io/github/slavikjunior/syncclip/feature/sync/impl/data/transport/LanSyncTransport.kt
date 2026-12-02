package io.github.slavikjunior.syncclip.feature.sync.impl.data.transport

import io.github.slavikjunior.syncclip.core.clipboard.EpochClock
import io.github.slavikjunior.syncclip.core.datastore.ClipboardSettingsStore
import io.github.slavikjunior.syncclip.core.datastore.DeviceIdentityStore
import io.github.slavikjunior.syncclip.core.datastore.SessionState
import io.github.slavikjunior.syncclip.core.datastore.SessionStore
import io.github.slavikjunior.syncclip.core.lan.LanAdvertisement
import io.github.slavikjunior.syncclip.core.lan.LanDiscovery
import io.github.slavikjunior.syncclip.core.lan.LanDiscoveryFactory
import io.github.slavikjunior.syncclip.core.lan.LanFrames
import io.github.slavikjunior.syncclip.core.lan.LanPeer
import io.github.slavikjunior.syncclip.core.lan.LanRawStream
import io.github.slavikjunior.syncclip.core.lan.LanServer
import io.github.slavikjunior.syncclip.core.platform.AppLog
import io.github.slavikjunior.syncclip.core.platform.FailureLog
import io.github.slavikjunior.syncclip.core.platform.ignoreFailure
import io.github.slavikjunior.syncclip.feature.sync.api.LanTransportStarter
import io.github.slavikjunior.syncclip.feature.sync.impl.data.remote.ClientMessage
import io.github.slavikjunior.syncclip.feature.sync.impl.data.remote.ServerMessage
import io.github.slavikjunior.syncclip.feature.sync.impl.data.remote.WsCodec
import io.github.slavikjunior.syncclip.feature.sync.impl.domain.model.SyncPacket
import io.github.slavikjunior.syncclip.feature.sync.impl.domain.repository.ClipboardPacketSource
import io.github.slavikjunior.syncclip.feature.sync.impl.domain.repository.ServerPacketSource
import io.github.slavikjunior.syncclip.shared.crypto.E2eeKeyProvider
import io.github.slavikjunior.syncclip.shared.crypto.PayloadCipher
import io.github.slavikjunior.syncclip.shared.crypto.PayloadHash
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * LAN P2P: анонс через mDNS/NSD, TCP-сервер и параллельная отправка пирам.
 *
 * Пакет уходит всем найденным устройствам аккаунта одновременно (FR-2.6).
 * Сервер получает его только если ни один пир не подтвердил доставку за
 * [ackTimeoutMillis]; тот же `eventId` используется в обоих каналах, поэтому
 * дубль на получателе отбрасывается дедупликацией (FR-2.5).
 */
internal class LanSyncTransport(
    private val server: LanServer,
    private val discoveryFactory: LanDiscoveryFactory,
    private val dialer: io.github.slavikjunior.syncclip.core.lan.LanDialer,
    private val keyProvider: E2eeKeyProvider,
    private val identity: DeviceIdentityStore,
    private val session: SessionStore,
    private val outgoing: ClipboardPacketSource,
    private val processor: IncomingPacketProcessor,
    private val settings: ClipboardSettingsStore,
    private val cipher: PayloadCipher,
    private val clock: EpochClock,
    private val ackTimeoutMillis: Long = DEFAULT_ACK_TIMEOUT_MILLIS,
) : LanTransportStarter, ServerPacketSource {

    /**
     * Очередь пакетов, которые не доставлены по LAN (нет пиров или нет ACK).
     *
     * Ограничена: если WAN-транспорт не подключён (мастер-пароль не введён,
     * сервер недоступен, SUSPENDED), эту очередь никто не читает, и
     * `UNLIMITED` превратился бы в утечку памяти на каждом копировании.
     * Как и исходящий поток захвата, теряем самые старые пакеты.
     */
    private val fallbackQueue = Channel<SyncPacket>(
        capacity = FALLBACK_CAPACITY,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    private val fallbackFlow: Flow<SyncPacket> = fallbackQueue.receiveAsFlow()

    /**
     * Живые пиры LAN. Сбрасывается в ноль, как только анонс/сервер остановлены:
     * экран не должен показывать «устройство в LAN», которого уже нет.
     */
    private val _lanPeerCount = MutableStateFlow(0)
    override val lanPeerCount: StateFlow<Int> = _lanPeerCount.asStateFlow()

    override fun serverPackets(): Flow<SyncPacket> = fallbackFlow

    override suspend fun run() {
        val deviceId = identity.identity().deviceId
        AppLog.i("LanTransport", "run: start", "deviceId" to deviceId)
        val userId = awaitUserId()
        if (userId == null) {
            AppLog.w("LanTransport", "run: no signed-in session, exiting")
            return
        }
        AppLog.d("LanTransport", "session ready", "userId" to userId, "deviceId" to deviceId)

        while (currentCoroutineContext().isActive) {
            if (!settings.current().isOnline) {
                AppLog.d("LanTransport", "waiting for online")
            }
            settings.state.first { it.isOnline }
            val key = keyProvider.key()
            if (key == null) {
                // Мастер-пароль ещё не введён: LAN-пакет шифровать нечем.
                AppLog.d("LanTransport", "key missing, waiting")
                delay(KEY_POLL_MILLIS)
                continue
            }

            AppLog.d("LanTransport", "starting lan server")
            val port = runCatching {
                server.start { stream -> handleConnection(stream, key, deviceId) }
            }.onFailure { error ->
                AppLog.w(
                    "LanTransport",
                    "server start failed",
                    "type" to error::class.simpleName,
                    "message" to error.message,
                )
            }.getOrNull()

            if (port == null) {
                // Сервер не поднялся (занят порт/нет сети): всё уходит на сервер,
                // но через [LAN_RETRY_MILLIS] пробуем поднять LAN снова — сеть
                // могла появиться (VPN отключён, порт освободился).
                AppLog.w("LanTransport", "lan unavailable, forwarding to server", "retryInMs" to LAN_RETRY_MILLIS)
                forwardAllWhileOnline(LAN_RETRY_MILLIS)
                continue
            }
            AppLog.i("LanTransport", "lan server listening", "port" to port)

            val discovery = discoveryFactory.create(
                LanAdvertisement(deviceId = deviceId, userId = userId, port = port),
            )
            var discoveryError: Throwable? = null
            val discoveryStarted = runCatching { discovery.start() }
                .onFailure { error -> discoveryError = error }
                .isSuccess
            if (!discoveryStarted) {
                // mDNS недоступен (порт 5353 занят, VPN, firewall): LAN не
                // работает, но WAN обязан продолжать получать пакеты.
                AppLog.w(
                    "LanTransport",
                    "discovery start failed, forwarding to server",
                    "type" to discoveryError?.let { it::class.simpleName },
                    "message" to discoveryError?.message,
                    "retryInMs" to LAN_RETRY_MILLIS,
                )
                ignoreFailure("LanSyncTransport.discoveryStop") { discovery.stop() }
                ignoreFailure("LanSyncTransport.serverStop") { server.stop() }
                forwardAllWhileOnline(LAN_RETRY_MILLIS)
                continue
            }
            AppLog.i("LanTransport", "discovery started", "port" to port)
            try {
                coroutineScope {
                    launch {
                        settings.state.first { !it.isOnline }
                        AppLog.i("LanTransport", "offline signal: leaving lan mode")
                        throw OfflineSignal()
                    }
                    // Экран синхронизации показывает именно это число: каталог
                    // устройств отвечает на другой вопрос — «сколько их в
                    // аккаунте».
                    launch {
                        discovery.peers.collect { peers ->
                            updatePeerCount(peers.count { it.deviceId != deviceId })
                        }
                    }
                    outgoing.outgoingPackets().collect { packet ->
                        dispatch(packet, discovery, key, deviceId)
                    }
                }
            } catch (_: OfflineSignal) {
                // Переключились в Offline: закрываем анонс и сервер (FR-2.9).
            } finally {
                updatePeerCount(0)
                AppLog.i("LanTransport", "lan mode stopped")
                discovery.stop()
                server.stop()
            }
        }
        AppLog.w("LanTransport", "run: finished")
    }

    /** Пишет изменение числа LAN-пиров: экран и transport должны видеть одно. */
    private fun updatePeerCount(next: Int) {
        val previous = _lanPeerCount.value
        if (previous == next) return
        _lanPeerCount.value = next
        AppLog.state("LanTransport", "peerCount", "from" to previous, "to" to next)
    }

    /**
     * @return `true`, если хотя бы один пир подтвердил доставку.
     */
    private suspend fun dispatch(
        packet: SyncPacket,
        discovery: LanDiscovery,
        key: ByteArray,
        deviceId: String,
    ): Boolean {
        if (!settings.current().isOnline) {
            AppLog.d("LanTransport", "dispatch skipped: offline", "eventId" to packet.eventId)
            return false
        }
        val peers = discovery.peers.value.filter { it.deviceId != deviceId }
        if (peers.isEmpty()) {
            AppLog.d(
                "LanTransport",
                "dispatch: no peers, fallback to server",
                "eventId" to packet.eventId,
            )
            fallbackQueue.send(packet)
            return false
        }

        val startedAt = clock.nowMillis()
        val confirmed = coroutineScope {
            peers.map { peer ->
                async { sendToPeer(peer, packet, key, deviceId) }
            }.awaitAll()
        }
        val confirmedCount = confirmed.count { it }
        if (confirmedCount == 0) {
            AppLog.w(
                "LanTransport",
                "dispatch: no peer acked, fallback to server",
                "eventId" to packet.eventId,
                "peers" to peers.size,
                "elapsedMs" to (clock.nowMillis() - startedAt),
            )
            fallbackQueue.send(packet)
            return false
        }
        AppLog.i(
            "LanTransport",
            "dispatch: delivered over lan",
            "eventId" to packet.eventId,
            "peers" to peers.size,
            "acked" to confirmedCount,
            "elapsedMs" to (clock.nowMillis() - startedAt),
        )
        return true
    }

    private suspend fun sendToPeer(
        peer: LanPeer,
        packet: SyncPacket,
        key: ByteArray,
        deviceId: String,
    ): Boolean {
        val stream = dialer.dial(peer.host, peer.port, ackTimeoutMillis)
        if (stream == null) {
            AppLog.d(
                "LanTransport",
                "dial failed",
                "eventId" to packet.eventId,
                "host" to peer.host,
                "port" to peer.port,
            )
            return false
        }
        return try {
            val startedAt = clock.nowMillis()
            LanFrames.write(
                stream,
                WsCodec.encode(
                    ClientMessage.SyncEvent(
                        eventId = packet.eventId,
                        originDeviceId = deviceId,
                        targetDeviceIds = emptyList(),
                        encryptedPayload = cipher.encrypt(packet.text, key),
                        payloadHash = PayloadHash.of(packet.text),
                        timestamp = packet.copiedAtMillis.takeIf { it > 0 } ?: clock.nowMillis(),
                    ),
                ),
            )

            val remaining = ackTimeoutMillis - (clock.nowMillis() - startedAt)
            if (remaining <= 0) {
                AppLog.d(
                    "LanTransport",
                    "ack timeout before read",
                    "eventId" to packet.eventId,
                    "elapsedMs" to (clock.nowMillis() - startedAt),
                )
                return false
            }
            stream.setReadTimeout(remaining)

            val frame = LanFrames.read(stream)
            if (frame == null) {
                AppLog.d("LanTransport", "no ack frame", "eventId" to packet.eventId)
                return false
            }
            val ack = WsCodec.decode(frame) as? ServerMessage.Ack
            if (ack == null) {
                AppLog.d("LanTransport", "unexpected frame instead of ack", "eventId" to packet.eventId)
                return false
            }
            val matched = ack.eventId == packet.eventId
            AppLog.d(
                "LanTransport",
                "peer ack",
                "eventId" to packet.eventId,
                "matched" to matched,
                "elapsedMs" to (clock.nowMillis() - startedAt),
            )
            matched
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            AppLog.w(
                "LanTransport",
                "send to peer failed",
                "eventId" to packet.eventId,
                "host" to peer.host,
                "type" to error::class.simpleName,
                "message" to error.message,
            )
            false
        } finally {
            stream.close()
        }
    }

    private suspend fun handleConnection(
        stream: LanRawStream,
        key: ByteArray,
        deviceId: String,
    ) {
        try {
            if (!settings.current().isOnline) {
                AppLog.d("LanTransport", "incoming connection ignored: offline")
                return
            }
            // Без таймаута «подключился и молчит» держал бы корутину и сокет
            // вечно: одна такая связь на попытку — и соединения кончатся.
            stream.setReadTimeout(FRAME_READ_TIMEOUT_MILLIS)
            val frame = LanFrames.read(stream)
            if (frame == null) {
                AppLog.d("LanTransport", "incoming frame missing")
                return
            }
            val message = WsCodec.decode(frame)
            if (message == null) {
                AppLog.d("LanTransport", "incoming frame undecodable", "chars" to frame.length)
                return
            }
            if (message !is ServerMessage.SyncEvent) {
                AppLog.d("LanTransport", "incoming message ignored", "type" to message::class.simpleName)
                return
            }

            val applied = processor.apply(
                eventId = message.eventId,
                originDeviceId = message.originDeviceId,
                encryptedPayload = message.encryptedPayload,
                payloadHash = message.payloadHash,
                timestamp = message.timestamp,
                key = key,
                selfDeviceId = deviceId,
            )
            if (applied) {
                LanFrames.write(
                    stream,
                    WsCodec.encode(ClientMessage.Ack(message.eventId, deviceId)),
                )
            }
            AppLog.d(
                "LanTransport",
                "incoming event handled",
                "eventId" to message.eventId,
                "origin" to message.originDeviceId,
                "applied" to applied,
            )
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            // Битая/оборванная связь: пир повторит или выберет сервер.
            FailureLog.report("LanSyncTransport.handleConnection", error)
        }
    }

    /**
     * Отправляет всё на сервер, пока LAN недоступен.
     *
     * @param retryAfterMillis если задано, через это время возвращается, чтобы
     *   внешний цикл попробовал поднять LAN ещё раз.
     */
    private suspend fun forwardAllWhileOnline(retryAfterMillis: Long? = null) {
        AppLog.d("LanTransport", "forward-all mode", "retryAfterMs" to retryAfterMillis)
        try {
            coroutineScope {
                launch {
                    settings.state.first { !it.isOnline }
                    AppLog.d("LanTransport", "forward-all: offline")
                    throw OfflineSignal()
                }
                if (retryAfterMillis != null) {
                    launch {
                        delay(retryAfterMillis)
                        AppLog.d("LanTransport", "forward-all: retry timer fired")
                        throw LanRetrySignal()
                    }
                }
                outgoing.outgoingPackets().collect { packet ->
                    AppLog.d(
                        "LanTransport",
                        "forward-all: packet to server",
                        "eventId" to packet.eventId,
                    )
                    fallbackQueue.send(packet)
                }
            }
        } catch (_: OfflineSignal) {
            // Offline: отправка прекращается до возврата в Online.
        } catch (_: LanRetrySignal) {
            // Пора попробовать LAN заново.
        }
        AppLog.d("LanTransport", "forward-all mode ended")
    }

    private suspend fun awaitUserId(): String? {
        while (currentCoroutineContext().isActive) {
            (session.state.value as? SessionState.SignedIn)?.let { return it.session.userId }
            AppLog.d("LanTransport", "awaiting signed-in session", "state" to session.state.value::class.simpleName)
            delay(KEY_POLL_MILLIS)
        }
        return null
    }

    private class OfflineSignal : Exception()

    private class LanRetrySignal : Exception()

    private companion object {
        /** FR-2.6: ACK от пира ждём не дольше 300 мс. */
        const val DEFAULT_ACK_TIMEOUT_MILLIS = 300L
        const val KEY_POLL_MILLIS = 500L

        /** Сколько ждём кадр от подключившегося пира, прежде чем закрыть связь. */
        const val FRAME_READ_TIMEOUT_MILLIS = 5_000L

        /**
         * Предел неотданных LAN-пакетов; старшие вытесняются (см. [fallbackQueue]).
         * Согласован с очередью WAN-транспорта: переподключение занимает
         * секунды, но при долгом отсутствии сервера запас не должен кончаться
         * после трёх десятков копирований.
         */
        const val FALLBACK_CAPACITY = 128

        /** Как часто пробуем поднять LAN-сервер и mDNS после сбоя. */
        const val LAN_RETRY_MILLIS = 30_000L
    }
}
