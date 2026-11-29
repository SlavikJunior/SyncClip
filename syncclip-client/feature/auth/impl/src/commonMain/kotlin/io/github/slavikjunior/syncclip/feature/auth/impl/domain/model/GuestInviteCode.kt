package io.github.slavikjunior.syncclip.feature.auth.impl.domain.model

/**
 * Разбор гостевого кода (US-025).
 *
 * Принимает и ссылку `syncclip://guest?token=...` (её кодирует QR на основном
 * устройстве), и голый токен: пользователь может вставить ссылку из мессенджера
 * или скопировать её из-под QR.
 */
internal object GuestInviteCode {

    private const val PREFIX = "syncclip://guest"
    private const val TOKEN_PARAM = "token="

    /** @return токен приглашения или `null`, если код пуст/не распознан. */
    fun parse(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (!trimmed.startsWith(PREFIX, ignoreCase = true)) {
            return trimmed.takeIf { !it.contains(' ') }
        }
        val query = trimmed.substringAfter('?', missingDelimiterValue = "")
        if (query.isEmpty()) return null
        return query.split('&')
            .firstOrNull { it.startsWith(TOKEN_PARAM) }
            ?.substringAfter(TOKEN_PARAM)
            ?.takeIf { it.isNotBlank() }
    }
}
