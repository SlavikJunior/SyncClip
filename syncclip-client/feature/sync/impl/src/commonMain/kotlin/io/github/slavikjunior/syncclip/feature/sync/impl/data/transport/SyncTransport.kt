package io.github.slavikjunior.syncclip.feature.sync.impl.data.transport

import io.github.slavikjunior.syncclip.core.clipboard.EpochClock
import io.github.slavikjunior.syncclip.core.clipboard.ClipboardLimits
import io.github.slavikjunior.syncclip.core.clipboard.TargetedClipboardSender
import io.github.slavikjunior.syncclip.core.clipboard.TargetedSendResult
import io.github.slavikjunior.syncclip.core.datastore.ClipboardSettingsStore
import io.github.slavikjunior.syncclip.core.datastore.DeviceIdentityStore
import io.github.slavikjunior.syncclip.core.datastore.SessionRefresher
import io.github.slavikjunior.syncclip.core.datastore.SessionStore
import io.github.slavikjunior.syncclip.core.platform.AppLog
import io.github.slavikjunior.syncclip.core.platform.FailureLog
import io.github.slavikjunior.syncclip.core.platform.ignoreFailure
import io.github.slavikjunior.syncclip.feature.sync.api.SyncTransportStarter
import io.github.slavikjunior.syncclip.feature.sync.impl.data.remote.ClientMessage
import io.github.slavikjunior.syncclip.feature.sync.impl.data.remote.ServerMessage
import io.github.slavikjunior.syncclip.feature.sync.impl.data.remote.SyncSocket
import io.github.slavikjunior.syncclip.feature.sync.impl.data.remote.SyncSocketFactory
import io.github.slavikjunior.syncclip.feature.sync.impl.data.remote.WsCodec
import io.github.slavikjunior.syncclip.feature.sync.impl.domain.model.SyncConnectionStatus
import io.github.slavikjunior.syncclip.feature.sync.impl.domain.model.SyncPacket
import io.github.slavikjunior.syncclip.feature.sync.impl.domain.repository.ClipboardIncomingSink
import io.github.slavikjunior.syncclip.feature.sync.impl.domain.repository.ServerPacketSource
import io.github.slavikjunior.syncclip.shared.crypto.E2eeKeyProvider
import io.github.slavikjunior.syncclip.shared.crypto.PayloadHash
import io.github.slavikjunior.syncclip.shared.crypto.PayloadCipher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * WebSocket-транспорт: шифрует исходящие копирования и применяет входящие.
 *
 * Ответственность ровно одна — доставка. Правила «что делать с текстом»
 * (дедупликация, авто-вставка, история) остаются в [ClipboardIncomingSink],
 * поэтому LAN-транспорт подключится в ту же точку без дублирования логики.
 *
 * Порядок исходящего пакета (FR-2.5, §8.1):
 * `eventId` → AES-256-GCM(`IV || ciphertext || tag`, base64) → `payloadHash`
 * (SHA-256 открытого текста) → `SYNC_EVENT`.
 *
 * Входящий пакет доверенный только после расшифровки и сверки хеша: иначе
 * повреждённый/подменённый пакет попал бы в историю.
 */
internal class SyncTransport(
    private val socketFactory: SyncSocketFactory,
    private val keyProvider: E2eeKeyProvider,
    private val identity: DeviceIdentityStore,
    private val serverPackets: ServerPacketSource,
    private val incomingSink: ClipboardIncomingSink,
    private val settings: ClipboardSettingsStore,
    private val cipher: PayloadCipher,
    private val clock: EpochClock,
    private val sessionRefresher: SessionRefresher? = null,
    /**
     * FR-5.4: при `SESSION_REVOKED` сессию нужно погасить, иначе экран навсегда
     * остаётся «Сервер недоступен» без пути назад. `null` — только для тестов
     * транспорта, которым сессия не нужна.
     */
    private val sessionStore: SessionStore? = null,
    private val backoff: BackoffPolicy = BackoffPolicy(),
    private val timeSource: TimeSource = TimeSource.Monotonic,
) : SyncTransportStarter, TargetedClipboardSender {

    private val processor = IncomingPacketProcessor(cipher, incomingSink)

    private val status = MutableStateFlow(SyncConnectionStatus.LOCKED)
    val connectionStatus: StateFlow<SyncConnectionStatus> = status.asStateFlow()

    /**
     * Адресные пакеты (US-016) идут только через сервер: LAN-пир не знает, кому
     * именно они предназначены, а сервер фильтрует по `targetDeviceIds`.
     */
    private val targetedPackets = MutableSharedFlow<SyncPacket>(
        extraBufferCapacity = TARGETED_BUFFER_CAPACITY,
        // SUSPEND, а не DROP_OLDEST: при переполнении `trySend` возвращает
        // `false`, и вызывающий получает честный отказ вместо «Queued» с
        // молча потерянным пакетом.
        onBufferOverflow = BufferOverflow.SUSPEND,
    )

    /**
     * Пакеты, ожидающие записи в сокет.
     *
     * Канал живёт всё время работы транспорта и наполняется отдельным
     * «насосом», поэтому пакет, пришедший во время обрыва/переподключения или
     * паузы, не теряется. Пакет, извлечённый перед неудачной записью,
     * возвращается в очередь: дубль на сервере и получателе отсекается по
     * `eventId`, потеря — нет.
     */
    private val outboundQueue = Channel<SyncPacket>(
        capacity = OUTBOUND_CAPACITY,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    /**
     * Пакет, который не удалось записать в сокет. Хранится отдельно от
     * [outboundQueue]: возврат «в хвост» очереди ломал порядок доставки, а
     * канал ёмкостью 1 гарантирует, что после переподключения этот пакет
     * уйдёт первым.
     */
    private val requeued = Channel<SyncPacket>(capacity = 1)

    override suspend fun send(text: String, targetDeviceIds: List<String>): TargetedSendResult {
        if (text.isBlank() || ClipboardLimits.utf8Size(text) > ClipboardLimits.MAX_TEXT_BYTES) {
            AppLog.d(
                "SyncTransport",
                "targeted send rejected: empty/oversize",
                "targets" to targetDeviceIds.size,
                "text" to AppLog.fingerprint(text),
            )
            return TargetedSendResult.Empty
        }
        if (!settings.current().isOnline || status.value != SyncConnectionStatus.ONLINE) {
            AppLog.w(
                "SyncTransport",
                "targeted send rejected: offline",
                "online" to settings.current().isOnline,
                "status" to status.value,
                "targets" to targetDeviceIds.size,
            )
            return TargetedSendResult.Offline
        }
        // Буфер адресных отправок заполняется только при шторме нажатий:
        // сообщаем об этом как «Offline», а не теряем пакет тихо.
        val queued = targetedPackets.tryEmit(
            SyncPacket(
                eventId = Uuid.random().toString(),
                text = text,
                copiedAtMillis = clock.nowMillis(),
                isProgrammatic = true,
                targetDeviceIds = targetDeviceIds,
            ),
        )
        AppLog.i(
            "SyncTransport",
            "targeted send",
            "queued" to queued,
            "targets" to targetDeviceIds.size,
            "text" to AppLog.fingerprint(text),
        )
        return if (queued) TargetedSendResult.Queued else TargetedSendResult.Offline
    }

    override suspend fun run() {
        AppLog.i("SyncTransport", "run: start")
        coroutineScope {
            // Насос наполняет очередь всё время работы транспорта, включая
            // периоды Offline и переподключений. Раньше пакеты терялись, если
            // попадали в момент, когда `sendLoop` не подписан.
            val pump = launch { pumpOutgoing() }
            try {
                connectionLoop()
            } finally {
                // Штатное завершение (SESSION_REVOKED) останавливает транспорт:
                // без отмены насоса `run()` ждал бы вечно и supervision не
                // увидел бы, что конвейер остановлен.
                pump.cancel()
            }
        }
        AppLog.i("SyncTransport", "run: finished")
    }

    private suspend fun pumpOutgoing() {
        // Обычные и адресные пакеты идут в одну очередь: порядок записи в сокет
        // сохраняется, а шифрование и формат кадра не дублируются.
        merge(serverPackets.serverPackets(), targetedPackets).collect { packet ->
            AppLog.d(
                "SyncTransport",
                "packet queued",
                "eventId" to packet.eventId,
                "targeted" to packet.targetDeviceIds.isNotEmpty(),
                "targets" to packet.targetDeviceIds.size,
            )
            outboundQueue.send(packet)
        }
        AppLog.w("SyncTransport", "pumpOutgoing finished")
    }

    private suspend fun connectionLoop() {
        var attempt = 0
        AppLog.d("SyncTransport", "connectionLoop: start")
        while (currentCoroutineContext().isActive) {
            // FR-2.9: в Offline соединение не держим — сервер не получает
            // входящие, а локальные события не уходят в сеть.
            if (!settings.current().isOnline) {
                updateStatus(SyncConnectionStatus.OFFLINE, reason = "user-offline")
                AppLog.d("SyncTransport", "waiting for online")
                settings.state.first { it.isOnline }
                AppLog.d("SyncTransport", "online restored")
                continue
            }

            val key = keyProvider.key()
            if (key == null) {
                updateStatus(SyncConnectionStatus.LOCKED, reason = "key-missing")
                delay(LOCK_POLL_MILLIS)
                continue
            }

            // Access-токен живёт час: обновляем пару до рукопожатия, иначе
            // переподключение после простоя получит 401.
            ignoreFailure("SyncTransport.refresh") { sessionRefresher?.ensureFresh() }

            AppLog.d("SyncTransport", "socket open attempt", "attempt" to attempt)
            val socket = openSocket()
            if (socket == null) {
                attempt++
                val next = if (attempt >= backoff.maxAttempts) {
                    SyncConnectionStatus.SUSPENDED
                } else {
                    SyncConnectionStatus.OFFLINE
                }
                val delayMillis = backoff.delayForAttempt(attempt)
                updateStatus(
                    next,
                    reason = "connect-failed",
                    "attempt" to attempt,
                    "maxAttempts" to backoff.maxAttempts,
                    "nextDelayMs" to delayMillis,
                )
                delay(delayMillis)
                continue
            }

            // Счётчик неудач сбрасывает только соединение, прожившее достаточно
            // долго: рукопожатие, закрытое сразу, — тоже неудача (см. ниже).
            updateStatus(SyncConnectionStatus.ONLINE, reason = "connected")
            val connectedAt = timeSource.markNow()
            var revoked = false
            var closeReason = "peer-closed"
            try {
                val deviceId = identity.identity().deviceId
                coroutineScope {
                    val lastSendMillis = MutableStateFlow(clock.nowMillis())
                    // Живость соединения определяется входящими кадрами:
                    // полуоткрытый TCP не сообщает об обрыве, и без этой метки
                    // транспорт оставался бы ONLINE навсегда.
                    val lastIncomingMillis = MutableStateFlow(clock.nowMillis())
                    val pingJob = launch { pingLoop(socket, lastSendMillis, lastIncomingMillis) }
                    val sendJob = launch { sendLoop(socket, key, deviceId, lastSendMillis) }
                    val offlineWatcher = launch {
                        settings.state.first { !it.isOnline }
                        // Закрытие сокета останавливает receiveLoop, а finally
                        // отменяет остальные дочерние корутины.
                        closeReason = "user-offline"
                        AppLog.i("SyncTransport", "closing socket: user went offline")
                        socket.close()
                    }
                    try {
                        receiveLoop(socket, key, deviceId, lastIncomingMillis)
                    } finally {
                        offlineWatcher.cancel()
                        sendJob.cancel()
                        pingJob.cancel()
                    }
                }
            } catch (_: SessionRevokedException) {
                revoked = true
                closeReason = "session-revoked"
            } catch (cancel: CancellationException) {
                AppLog.d("SyncTransport", "connection cancelled")
                throw cancel
            } catch (error: Exception) {
                // Обрыв соединения — штатный путь: внешний цикл переподключится,
                // но причина обрыва должна быть видна в логе.
                closeReason = "error:${error::class.simpleName}"
                FailureLog.report("SyncTransport.session", error)
            } finally {
                socket.close()
            }

            val livedMillis = connectedAt.elapsedNow().inWholeMilliseconds
            if (revoked) {
                updateStatus(
                    SyncConnectionStatus.SUSPENDED,
                    reason = "session-revoked",
                    "livedMs" to livedMillis,
                )
                // Устройство удалено из аккаунта (или сессии отозваны): токены
                // больше не действуют. Без выхода экран оставался бы
                // «Сервер недоступен» до перезапуска и ручного входа.
                ignoreFailure("SyncTransport.clearSession") { sessionStore?.clear() }
                return
            }

            // Соединение, закрытое сразу после рукопожатия (отказ сервера,
            // сетевой экран, чужой deviceId), — это такая же неудача, как
            // неудачный connect. Без backoff клиент молотил бы переподключения
            // раз в секунду и никогда не показал бы SUSPENDED (FR-2.3).
            // Пауза самим пользователем (Offline) неудачей не считается.
            val pausedByUser = !settings.current().isOnline
            if (!pausedByUser && connectedAt.elapsedNow() < HEALTHY_CONNECTION_WINDOW) {
                attempt++
                val next = if (attempt >= backoff.maxAttempts) {
                    SyncConnectionStatus.SUSPENDED
                } else {
                    SyncConnectionStatus.OFFLINE
                }
                val delayMillis = backoff.delayForAttempt(attempt)
                updateStatus(
                    next,
                    reason = "unhealthy-connection",
                    "closeReason" to closeReason,
                    "livedMs" to livedMillis,
                    "attempt" to attempt,
                    "nextDelayMs" to delayMillis,
                )
                delay(delayMillis)
            } else {
                attempt = 0
                updateStatus(
                    SyncConnectionStatus.OFFLINE,
                    reason = if (pausedByUser) "user-offline" else "reconnect",
                    "closeReason" to closeReason,
                    "livedMs" to livedMillis,
                )
                delay(RECONNECT_DELAY_MILLIS)
            }
        }
        AppLog.w("SyncTransport", "connectionLoop: stopped")
    }

    /**
     * Публикует статус соединения и пишет переход в журнал.
     *
     * Статус — главное состояние WAN-транспорта; в логе он всегда идёт парой
     * `from`/`to` с причиной, иначе последовательность OFFLINE↔ONLINE нечитаема.
     */
    private fun updateStatus(
        next: SyncConnectionStatus,
        reason: String,
        vararg fields: Pair<String, Any?>,
    ) {
        val previous = status.value
        status.value = next
        AppLog.state(
            "SyncTransport",
            "status",
            "reason" to reason,
            "from" to previous,
            "to" to next,
            *fields,
        )
    }

    private suspend fun openSocket(): SyncSocket? = try {
        socketFactory.open().also { AppLog.i("SyncTransport", "socket opened") }
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (error: Exception) {
        AppLog.w(
            "SyncTransport",
            "socket open failed",
            "type" to error::class.simpleName,
            "message" to error.message,
        )
        null
    }

    private suspend fun sendLoop(
        socket: SyncSocket,
        key: ByteArray,
        deviceId: String,
        lastSendMillis: MutableStateFlow<Long>,
    ) {
        AppLog.d("SyncTransport", "sendLoop: start")
        while (currentCoroutineContext().isActive) {
            // Неотправленный пакет идёт первым: порядок кадра в сокете не
            // должен зависеть от переподключений.
            val packet = requeued.tryReceive().getOrNull() ?: outboundQueue.receive()
            if (!settings.current().isOnline) {
                // Пакет уже извлечён — возвращаем, чтобы он ушёл после
                // возобновления, а не пропал вместе с закрытым сокетом.
                AppLog.d("SyncTransport", "sendLoop: offline, packet requeued", "eventId" to packet.eventId)
                requeued.send(packet)
                return
            }
            val message = ClientMessage.SyncEvent(
                eventId = packet.eventId,
                originDeviceId = deviceId,
                targetDeviceIds = packet.targetDeviceIds,
                encryptedPayload = cipher.encrypt(packet.text, key),
                payloadHash = PayloadHash.of(packet.text),
                timestamp = packet.copiedAtMillis.takeIf { it > 0 } ?: clock.nowMillis(),
            )
            try {
                socket.send(WsCodec.encode(message))
            } catch (failure: Throwable) {
                // Сокет оборвался на середине записи: пакет обязан пережить
                // переподключение. Повторная отправка безопасна — получатель
                // и сервер дедуплицируют по eventId.
                AppLog.w(
                    "SyncTransport",
                    "send failed, packet requeued",
                    "eventId" to packet.eventId,
                    "type" to failure::class.simpleName,
                    "message" to failure.message,
                )
                requeued.trySend(packet)
                throw failure
            }
            lastSendMillis.value = clock.nowMillis()
            AppLog.d(
                "SyncTransport",
                "packet sent",
                "eventId" to packet.eventId,
                "targeted" to packet.targetDeviceIds.isNotEmpty(),
                "targets" to packet.targetDeviceIds.size,
            )
        }
    }

    private suspend fun pingLoop(
        socket: SyncSocket,
        lastSendMillis: MutableStateFlow<Long>,
        lastIncomingMillis: MutableStateFlow<Long>,
    ) {
        while (currentCoroutineContext().isActive) {
            delay(PING_INTERVAL_MILLIS)
            val now = clock.nowMillis()
            // Три интервала без единого входящего кадра — соединение мёртвое
            // (Wi-Fi → LTE, NAT-таймаут, «чёрная дыра»). Сервер отвечает на
            // каждый PING, поэтому живое соединение всегда обновляет метку.
            val silenceMillis = now - lastIncomingMillis.value
            if (silenceMillis > STALE_CONNECTION_MILLIS) {
                AppLog.w(
                    "SyncTransport",
                    "connection stale",
                    "silenceMs" to silenceMillis,
                    "thresholdMs" to STALE_CONNECTION_MILLIS,
                )
                throw StaleConnectionException()
            }
            if (now - lastSendMillis.value < PING_INTERVAL_MILLIS) continue
            AppLog.v("SyncTransport", "ping", "silenceMs" to silenceMillis)
            socket.send(WsCodec.encode(ClientMessage.Ping(now)))
            lastSendMillis.value = now
        }
    }

    private suspend fun receiveLoop(
        socket: SyncSocket,
        key: ByteArray,
        deviceId: String,
        lastIncomingMillis: MutableStateFlow<Long>,
    ) {
        AppLog.d("SyncTransport", "receiveLoop: start")
        socket.incoming().collect { frame ->
            // Метка живости — до разбора: PONG, ACK и мусор одинаково
            // доказывают, что соединение ещё живо.
            lastIncomingMillis.value = clock.nowMillis()
            when (val message = WsCodec.decode(frame)) {
                null -> AppLog.v("SyncTransport", "undecodable frame", "chars" to frame.length)
                is ServerMessage.SyncEvent -> {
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
                        socket.send(WsCodec.encode(ClientMessage.Ack(message.eventId, deviceId)))
                    }
                    AppLog.d(
                        "SyncTransport",
                        "sync event received",
                        "eventId" to message.eventId,
                        "origin" to message.originDeviceId,
                        "applied" to applied,
                        "acked" to applied,
                    )
                }
                is ServerMessage.SessionRevoked -> {
                    AppLog.w("SyncTransport", "session revoked by server")
                    throw SessionRevokedException()
                }
                is ServerMessage.Pong -> AppLog.v("SyncTransport", "pong")
                is ServerMessage.Ack -> AppLog.v("SyncTransport", "ack", "eventId" to message.eventId)
                is ServerMessage.Error -> FailureLog.report(
                    "SyncTransport.serverError",
                    IllegalStateException("${message.code}: ${message.message}"),
                )
            }
        }
        AppLog.w(
            "SyncTransport",
            "receiveLoop: stream closed",
            "close" to socket.closeDescription(),
        )
    }

    private class SessionRevokedException : Exception()

    /** Соединение не подаёт признаков жизни дольше [STALE_CONNECTION_MILLIS]. */
    private class StaleConnectionException : Exception()

    private companion object {
        const val PING_INTERVAL_MILLIS = 30_000L
        const val RECONNECT_DELAY_MILLIS = 1_000L
        const val LOCK_POLL_MILLIS = 500L

        /** Очередь адресных отправок: пользователь нажимает «Отправить» редко. */
        const val TARGETED_BUFFER_CAPACITY = 16

        /**
         * Предел пакетов, ждущих сокета. Больше не нужно: сервер принимает
         * офлайн-очередь на 30 пакетов на устройство, а переподключение
         * происходит за секунды.
         */
        const val OUTBOUND_CAPACITY = 128

        /**
         * Сколько молчания терпим до переподключения. Три интервала PING:
         * один потерянный PONG не должен рвать рабочее соединение.
         */
        const val STALE_CONNECTION_MILLIS = 3 * PING_INTERVAL_MILLIS

        /**
         * Соединение, прожившее меньше этого окна, считается неудачной попыткой
         * подключения: иначе сервер, рвущий WebSocket сразу после рукопожатия,
         * вызывал бы бесконечный шторм переподключений без backoff.
         */
        val HEALTHY_CONNECTION_WINDOW: Duration = 10.seconds
    }
}
