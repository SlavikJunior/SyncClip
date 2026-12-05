package io.github.slavikjunior.syncclip.server.contracts.dto.log

import kotlinx.serialization.Serializable

/**
 * Батч диагностических строк клиента (`POST /v1/client-logs`).
 *
 * Контракт намеренно плоский: клиент не обязан отдавать PII, а сервер
 * дополняет каждую строку deviceId/deviceName из проверенного JWT.
 */
@Serializable
data class ClientLogBatch(
    val sessionId: String? = null,
    val entries: List<ClientLogEntry>,
)

@Serializable
data class ClientLogEntry(
    val timestampMillis: Long,
    val level: String,
    val section: String,
    val message: String,
)
