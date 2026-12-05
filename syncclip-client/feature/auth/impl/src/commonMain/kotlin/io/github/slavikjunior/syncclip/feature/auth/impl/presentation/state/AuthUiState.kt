package io.github.slavikjunior.syncclip.feature.auth.impl.presentation.state

import io.github.slavikjunior.syncclip.feature.auth.impl.domain.model.AuthFailureReason

/** Состояние экрана входа: поля формы, режим, отправка и последняя ошибка. */
internal data class AuthUiState(
    val email: String = "",
    val password: String = "",
    val mode: AuthMode = AuthMode.SIGN_IN,
    val isSubmitting: Boolean = false,
    val failure: AuthFailureReason? = null,
    /** US-025: код/ссылка гостевого приглашения. */
    val guestCode: String = "",
    val isJoiningGuest: Boolean = false,
    val isSigningInWithGoogle: Boolean = false,
    val isGoogleSignInAvailable: Boolean = false,
    val isSigningInWithGithub: Boolean = false,
    val isGithubSignInAvailable: Boolean = false,
) {
    val isSocialSignIn: Boolean
        get() = isSigningInWithGoogle || isSigningInWithGithub

    val canSubmit: Boolean
        get() = email.isNotBlank() &&
            password.length >= MIN_PASSWORD_LENGTH &&
            !isSubmitting &&
            !isJoiningGuest &&
            !isSocialSignIn

    val canJoinAsGuest: Boolean
        get() = guestCode.isNotBlank() &&
            !isJoiningGuest &&
            !isSubmitting &&
            !isSocialSignIn

    val canSignInWithGoogle: Boolean
        get() = isGoogleSignInAvailable && !isSocialSignIn && !isSubmitting && !isJoiningGuest

    val canSignInWithGithub: Boolean
        get() = isGithubSignInAvailable && !isSocialSignIn && !isSubmitting && !isJoiningGuest

    private companion object {
        const val MIN_PASSWORD_LENGTH = 8
    }
}
