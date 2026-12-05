package io.github.slavikjunior.syncclip.server.contracts.dto.notification

import kotlinx.serialization.Serializable

/**
 * Полезная нагрузка SSE-события `notification` (S1): те же title/body/data,
 * что и у push, чтобы Desktop без FCM получал security-уведомления.
 */
@Serializable
data class NotificationStreamEvent(
    val type: String,
    val title: String,
    val body: String,
    val data: Map<String, String> = emptyMap(),
)
