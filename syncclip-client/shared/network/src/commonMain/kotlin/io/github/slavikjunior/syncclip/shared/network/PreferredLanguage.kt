package io.github.slavikjunior.syncclip.shared.network

/**
 * Язык интерфейса для заголовка `Accept-Language` (FR-8.3).
 *
 * Ручного выбора языка в приложении нет: Compose Resources берёт язык из
 * системных настроек, поэтому и серверу сообщаем тот же язык. Возвращается
 * двухбуквенный код (`ru`, `en`, …) либо `null`, если платформа его не знает —
 * тогда сервер сам отдаст английский.
 */
internal expect fun preferredLanguageTag(): String?
