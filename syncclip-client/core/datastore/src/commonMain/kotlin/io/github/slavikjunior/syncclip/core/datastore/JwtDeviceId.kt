package io.github.slavikjunior.syncclip.core.datastore

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Достаёт идентификатор устройства из access-токена (claim `dev`).
 *
 * Нужен для сессий, сохранённых старой версией приложения: там `deviceId`
 * не хранился отдельно, а несовпадение с `device.id` ломало WebSocket
 * (сервер отклоняет соединение, если `deviceId` не равен claim `dev`).
 * Подпись не проверяется — значение используется только для сверки
 * собственной идентичности, а не для доверия данным.
 */
internal object JwtDeviceId {

    private val decoder = Base64.UrlSafe.withPadding(Base64.PaddingOption.PRESENT_OPTIONAL)
    private val deviceClaim = Regex("\"dev\"\\s*:\\s*\"([^\"]+)\"")

    @OptIn(ExperimentalEncodingApi::class)
    fun of(accessToken: String): String? {
        val payload = accessToken.split('.').getOrNull(1) ?: return null
        val json = runCatching { decoder.decode(payload).decodeToString() }.getOrNull() ?: return null
        return deviceClaim.find(json)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
    }
}
