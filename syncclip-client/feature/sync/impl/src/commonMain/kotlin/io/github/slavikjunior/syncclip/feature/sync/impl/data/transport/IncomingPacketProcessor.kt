package io.github.slavikjunior.syncclip.feature.sync.impl.data.transport

import io.github.slavikjunior.syncclip.feature.sync.impl.domain.model.IncomingClipboardPacket
import io.github.slavikjunior.syncclip.feature.sync.impl.domain.repository.ClipboardIncomingSink
import io.github.slavikjunior.syncclip.core.platform.AppLog
import io.github.slavikjunior.syncclip.shared.crypto.CryptoException
import io.github.slavikjunior.syncclip.shared.crypto.PayloadCipher
import io.github.slavikjunior.syncclip.shared.crypto.PayloadHash

/**
 * Общая обработка входящего пакета для LAN и WAN.
 *
 * Транспорт не дублирует правила: своё событие не применяется, расшифровка и
 * сверка хеша обязательны, решение «сохранить/вставить/игнорировать» принимает
 * [ClipboardIncomingSink].
 *
 * @return `true`, если пакет принят и его нужно подтвердить ACK.
 */
internal class IncomingPacketProcessor(
    private val cipher: PayloadCipher,
    private val sink: ClipboardIncomingSink,
) {

    suspend fun apply(
        eventId: String,
        originDeviceId: String,
        encryptedPayload: String,
        payloadHash: String,
        timestamp: Long,
        key: ByteArray,
        selfDeviceId: String,
    ): Boolean {
        if (originDeviceId == selfDeviceId) {
            AppLog.v("Incoming", "skip: own packet", "eventId" to eventId)
            return false
        }

        val text = try {
            cipher.decrypt(encryptedPayload, key)
        } catch (error: CryptoException) {
            AppLog.w(
                "Incoming",
                "decrypt failed",
                "eventId" to eventId,
                "origin" to originDeviceId,
                "type" to error::class.simpleName,
                "message" to error.message,
            )
            return false
        } catch (error: IllegalArgumentException) {
            // Ключ неверной длины (повреждённое хранилище) — пакет не наш.
            // Такое исключение не должно доходить до receiveLoop: транспорт
            // принял бы его за обрыв и переподключался бы на каждом кадре.
            AppLog.e(
                "Incoming",
                "decrypt failed: bad key",
                error,
                "eventId" to eventId,
                "origin" to originDeviceId,
            )
            return false
        }
        if (PayloadHash.of(text) != payloadHash) {
            AppLog.w(
                "Incoming",
                "hash mismatch",
                "eventId" to eventId,
                "origin" to originDeviceId,
            )
            return false
        }

        val action = sink.receive(
            IncomingClipboardPacket(
                eventId = eventId,
                originDeviceId = originDeviceId,
                text = text,
                copiedAtMillis = timestamp,
            ),
        )
        AppLog.d(
            "Incoming",
            "processed",
            "eventId" to eventId,
            "origin" to originDeviceId,
            "action" to action,
        )
        return true
    }
}
