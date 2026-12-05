package io.github.slavikjunior.syncclip.feature.auth.impl.domain.repository

import io.github.slavikjunior.syncclip.feature.auth.impl.domain.model.AuthFailureReason
import io.github.slavikjunior.syncclip.feature.auth.impl.domain.model.AuthResult

/**
 * Вход и регистрация: Firebase Auth выдаёт ID token, сервер — свои JWT.
 *
 * Сессия сохраняется в `:core:datastore`, поэтому повторный запуск приложения
 * не требует входа.
 */
internal interface AuthRepository {

    suspend fun signIn(email: String, password: String): AuthResult

    suspend fun signUp(email: String, password: String): AuthResult

    /** Вход по Google ID token (Android Credential Manager, iOS GoogleSignIn). */
    suspend fun signInWithGoogle(idToken: String, accessToken: String? = null): AuthResult

    /** Доступен ли нативный Google-вход на текущей платформе. */
    val supportsGoogleSignIn: Boolean get() = false

    /** Получает Google ID token у платформы и входит через Firebase. */
    suspend fun signInWithGoogle(): AuthResult =
        AuthResult.Failure(AuthFailureReason.NOT_SUPPORTED)

    /** Доступен ли нативный GitHub-вход на текущей платформе. */
    val supportsGithubSignIn: Boolean get() = false

    /** Открывает GitHub OAuth у платформы и входит через Firebase. */
    suspend fun signInWithGithub(): AuthResult =
        AuthResult.Failure(AuthFailureReason.NOT_SUPPORTED)

    suspend fun signOut()

    /** Регистрирует текущий FCM-токен на сервере (`POST /fcm/register`). */
    suspend fun registerPushToken()

    /**
     * US-025: гостевой вход по коду приглашения.
     *
     * Сессия сохраняется без refresh-токена: сервер не выдаёт его гостю
     * (FR-1.6), а по истечении часа приложение возвращается на экран входа.
     */
    suspend fun joinAsGuest(inviteCode: String): AuthResult
}
