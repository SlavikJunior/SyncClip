package io.github.slavikjunior.syncclip.feature.auth.impl.presentation.state

/** Действия пользователя на экране входа (INV-10). */
internal sealed interface AuthIntent {

    data class EmailChanged(val value: String) : AuthIntent

    data class PasswordChanged(val value: String) : AuthIntent

    data object Submit : AuthIntent

    data object ToggleMode : AuthIntent

    data object GoogleSignIn : AuthIntent

    data object GithubSignIn : AuthIntent

    /** US-025: гостевой код из QR/ссылки. */
    data class GuestCodeChanged(val value: String) : AuthIntent

    data object JoinAsGuest : AuthIntent
}
