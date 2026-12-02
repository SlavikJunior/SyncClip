package io.github.slavikjunior.syncclip.feature.auth.impl.data.repository

import io.github.slavikjunior.syncclip.core.datastore.SessionStore
import io.github.slavikjunior.syncclip.core.firebase.FirebaseAuthGateway
import io.github.slavikjunior.syncclip.core.platform.ignoreFailure
import io.github.slavikjunior.syncclip.feature.auth.api.SessionTerminator

/**
 * Автоматическое завершение сессии (истёк токен, `SESSION_REVOKED`, таймаут).
 *
 * Чистит только то, что относится к сессии: Firebase-пользователь и токены.
 * Блокировка мастер-пароля остаётся — сбрасывать её при выходе по таймауту
 * означало бы разрешить обход блокировки ожиданием.
 */
internal class AuthSessionTerminator(
    private val gateway: FirebaseAuthGateway,
    private val sessionStore: SessionStore,
) : SessionTerminator {

    override suspend fun terminate() {
        // Сбой платформенного signOut не должен оставлять серверные токены на
        // диске: сессия уже недействительна, главное — стереть её локально.
        ignoreFailure("AuthSessionTerminator.firebase") { gateway.signOut() }
        sessionStore.clear()
    }
}
