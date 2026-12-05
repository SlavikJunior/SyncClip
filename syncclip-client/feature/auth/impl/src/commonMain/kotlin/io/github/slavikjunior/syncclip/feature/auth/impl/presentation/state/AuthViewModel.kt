package io.github.slavikjunior.syncclip.feature.auth.impl.presentation.state

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.slavikjunior.syncclip.core.platform.AppLog
import io.github.slavikjunior.syncclip.feature.auth.impl.domain.model.AuthFailureReason
import io.github.slavikjunior.syncclip.feature.auth.impl.domain.model.AuthResult
import io.github.slavikjunior.syncclip.feature.auth.impl.domain.repository.AuthRepository
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * MVI-состояние экрана входа.
 *
 * Состояние мутируется только `_state.update { }` (INV-09); навигация и
 * сообщения — через `Channel` (INV-11).
 */
internal class AuthViewModel(
    private val repository: AuthRepository,
) : ViewModel() {

    private val currentState = MutableStateFlow(AuthUiState())

    val state: StateFlow<AuthUiState> = currentState.asStateFlow()

    private val effects = Channel<AuthEffect>(Channel.BUFFERED)

    val effect: Flow<AuthEffect> = effects.receiveAsFlow()

    init {
        // Секреты в лог не попадают: только длина/хеш и служебные поля.
        state.onEach { snapshot ->
            AppLog.state(
                SECTION,
                "ui",
                "email" to AppLog.length(snapshot.email),
                "password" to AppLog.length(snapshot.password),
                "mode" to snapshot.mode,
                "submitting" to snapshot.isSubmitting,
                "failure" to snapshot.failure,
                "guestCode" to AppLog.length(snapshot.guestCode),
                "joiningGuest" to snapshot.isJoiningGuest,
            )
        }.launchIn(viewModelScope)
    }

    fun handleIntent(intent: AuthIntent) {
        AppLog.d(SECTION, "intent", "type" to intent::class.simpleName)
        when (intent) {
            is AuthIntent.EmailChanged -> currentState.update {
                it.copy(email = intent.value, failure = null)
            }

            is AuthIntent.PasswordChanged -> currentState.update {
                it.copy(password = intent.value, failure = null)
            }

            AuthIntent.ToggleMode -> currentState.update {
                it.copy(
                    mode = if (it.mode == AuthMode.SIGN_IN) AuthMode.SIGN_UP else AuthMode.SIGN_IN,
                    failure = null,
                )
            }

            AuthIntent.Submit -> submit()

            is AuthIntent.GuestCodeChanged -> currentState.update {
                it.copy(guestCode = intent.value, failure = null)
            }

            AuthIntent.JoinAsGuest -> joinAsGuest()
        }
    }

    private fun joinAsGuest() {
        val snapshot = currentState.value
        if (!snapshot.canJoinAsGuest) {
            AppLog.d(SECTION, "joinAsGuest ignored: form incomplete")
            return
        }
        AppLog.i(SECTION, "joinAsGuest start", "code" to AppLog.length(snapshot.guestCode))
        currentState.update { it.copy(isJoiningGuest = true, failure = null) }
        viewModelScope.launch {
            val result = runCatching { repository.joinAsGuest(snapshot.guestCode) }
                .getOrElse {
                    AppLog.w(SECTION, "joinAsGuest crashed", "type" to it::class.simpleName, "message" to it.message)
                    AuthResult.Failure(AuthFailureReason.UNKNOWN)
                }
            when (result) {
                AuthResult.Success -> {
                    AppLog.i(SECTION, "joinAsGuest success")
                    currentState.update { it.copy(isJoiningGuest = false, guestCode = "") }
                    AppLog.d(SECTION, "effect", "type" to AuthEffect.Authenticated::class.simpleName)
                    effects.send(AuthEffect.Authenticated)
                }

                is AuthResult.Failure -> {
                    AppLog.w(SECTION, "joinAsGuest failed", "reason" to result.reason)
                    currentState.update {
                        it.copy(isJoiningGuest = false, failure = result.reason)
                    }
                    AppLog.d(SECTION, "effect", "type" to "ShowMessage", "reason" to result.reason)
                    effects.send(AuthEffect.ShowMessage(result.reason))
                }
            }
        }
    }

    private fun submit() {
        val snapshot = currentState.value
        if (!snapshot.canSubmit) {
            AppLog.d(SECTION, "submit ignored: form invalid", "mode" to snapshot.mode)
            return
        }

        AppLog.i(
            SECTION,
            "submit start",
            "mode" to snapshot.mode,
            "email" to AppLog.length(snapshot.email),
            "password" to AppLog.length(snapshot.password),
        )
        currentState.update { it.copy(isSubmitting = true, failure = null) }
        viewModelScope.launch {
            // Вход трогает DataStore (сохранение сессии, идентичность
            // устройства) и сеть: сбой диска не должен ронять приложение на
            // экране входа и оставлять кнопку «Войти» заблокированной.
            val result = runCatching {
                when (snapshot.mode) {
                    AuthMode.SIGN_IN -> repository.signIn(snapshot.email, snapshot.password)
                    AuthMode.SIGN_UP -> repository.signUp(snapshot.email, snapshot.password)
                }
            }.getOrElse {
                AppLog.w(SECTION, "submit crashed", "type" to it::class.simpleName, "message" to it.message)
                AuthResult.Failure(AuthFailureReason.UNKNOWN)
            }
            when (result) {
                AuthResult.Success -> {
                    AppLog.i(SECTION, "submit success", "mode" to snapshot.mode)
                    currentState.update { it.copy(isSubmitting = false, password = "") }
                    AppLog.d(SECTION, "effect", "type" to AuthEffect.Authenticated::class.simpleName)
                    effects.send(AuthEffect.Authenticated)
                }

                is AuthResult.Failure -> {
                    AppLog.w(SECTION, "submit failed", "mode" to snapshot.mode, "reason" to result.reason)
                    currentState.update { it.copy(isSubmitting = false, failure = result.reason) }
                    AppLog.d(SECTION, "effect", "type" to "ShowMessage", "reason" to result.reason)
                    effects.send(AuthEffect.ShowMessage(result.reason))
                }
            }
        }
    }

    private companion object {
        const val SECTION = "AuthVM"
    }
}
