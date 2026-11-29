package io.github.slavikjunior.syncclip.core.datastore

/**
 * Пара токенов сервера SyncClip.
 *
 * Firebase ID token живёт минуту и нужен только для `POST /auth/firebase`;
 * дальше клиент работает с access/refresh JWT сервера.
 */
data class SessionSnapshot(
    val userId: String,
    val accessToken: String,
    val refreshToken: String,
    /**
     * US-025: гостевая сессия (FR-1.6). У неё нет refresh-токена: по истечении
     * часа сервер отвечает `401`, и приложение возвращает экран входа.
     */
    val isGuest: Boolean = false,
)
