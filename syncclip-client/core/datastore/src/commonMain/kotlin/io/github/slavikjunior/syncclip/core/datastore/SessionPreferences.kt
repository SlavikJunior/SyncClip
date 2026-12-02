package io.github.slavikjunior.syncclip.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.slavikjunior.syncclip.core.platform.AppLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first

/**
 * Сессия сервера в DataStore.
 *
 * `IOException` при чтении не пробрасывается наружу: повреждённый/недоступный
 * файл означает «пользователь не авторизован», а не падение приложения.
 */
internal class SessionPreferences(
    private val dataStore: DataStore<Preferences>,
) : SessionStore {

    private val currentState = MutableStateFlow<SessionState>(SessionState.Loading)

    override val state: StateFlow<SessionState> = currentState.asStateFlow()

    override fun accessToken(): String? =
        (currentState.value as? SessionState.SignedIn)?.session?.accessToken

    override suspend fun refresh() {
        val state = read()
        publish(state, reason = "refresh")
        // iOS Share Extension читает access-токен из App Group: зеркалим и при
        // чтении, иначе сессия, сохранённая до появления расширения, осталась
        // бы невидимой.
        val session = (state as? SessionState.SignedIn)?.session
        shareBridge().session(session?.userId, session?.accessToken)
    }

    override suspend fun save(session: SessionSnapshot) {
        dataStore.edit { preferences ->
            preferences[USER_ID] = session.userId
            preferences[ACCESS_TOKEN] = session.accessToken
            preferences[REFRESH_TOKEN] = session.refreshToken
            preferences[GUEST] = session.isGuest
            if (session.deviceId != null) {
                preferences[SESSION_DEVICE_ID] = session.deviceId
            }
        }
        currentState.value = SessionState.SignedIn(session)
        publish(SessionState.SignedIn(session), reason = "save")
        shareBridge().session(session.userId, session.accessToken)
    }

    override suspend fun updateTokens(accessToken: String, refreshToken: String) {
        val current = (currentState.value as? SessionState.SignedIn) ?: return
        val updated = current.session.copy(
            accessToken = accessToken,
            refreshToken = refreshToken,
        )
        dataStore.edit { preferences ->
            preferences[ACCESS_TOKEN] = accessToken
            preferences[REFRESH_TOKEN] = refreshToken
        }
        currentState.value = SessionState.SignedIn(updated)
        publish(SessionState.SignedIn(updated), reason = "tokens-updated")
        shareBridge().session(updated.userId, updated.accessToken)
    }

    override suspend fun clear() {
        dataStore.edit { preferences -> preferences.clear() }
        currentState.value = SessionState.SignedOut
        publish(SessionState.SignedOut, reason = "clear")
        shareBridge().session(null, null)
    }

    /**
     * Публикует состояние и пишет переход в журнал.
     *
     * Токены не логируются даже частично: в записи только userId, deviceId,
     * признак гостя и длина access-токена (для проверки, что он непустой).
     */
    private fun publish(state: SessionState, reason: String) {
        val previous = currentState.value
        currentState.value = state
        AppLog.state(
            "Session",
            "change",
            "reason" to reason,
            "from" to previous.kind(),
            "to" to state.kind(),
            *state.describe().toTypedArray(),
        )
    }

    private fun SessionState.kind(): String = when (this) {
        is SessionState.Loading -> "Loading"
        is SessionState.SignedOut -> "SignedOut"
        is SessionState.SignedIn -> if (session.isGuest) "SignedInGuest" else "SignedIn"
    }

    private fun SessionState.describe(): List<Pair<String, Any?>> = when (this) {
        is SessionState.Loading, is SessionState.SignedOut -> emptyList()
        is SessionState.SignedIn -> listOf(
            "userId" to session.userId,
            "deviceId" to session.deviceId,
            "guest" to session.isGuest,
            "accessToken" to AppLog.length(session.accessToken),
            "refreshToken" to AppLog.length(session.refreshToken),
        )
    }

    private suspend fun read(): SessionState = runCatching {
        val preferences = dataStore.data.first()
        val userId = preferences[USER_ID]
        val accessToken = preferences[ACCESS_TOKEN]
        val refreshToken = preferences[REFRESH_TOKEN]
        val guest = preferences[GUEST] ?: false
        // Гостю refresh не выдаётся (FR-1.6), поэтому пустой refresh допустим
        // только для гостевой сессии.
        val missingRefresh = refreshToken.isNullOrEmpty() && !guest
        if (userId == null || accessToken == null || missingRefresh) {
            AppLog.d(
                "Session",
                "read: incomplete snapshot",
                "hasUserId" to (userId != null),
                "hasAccessToken" to (accessToken != null),
                "hasRefreshToken" to !refreshToken.isNullOrEmpty(),
                "guest" to guest,
            )
            SessionState.SignedOut
        } else {
            SessionState.SignedIn(
                SessionSnapshot(
                    userId = userId,
                    accessToken = accessToken,
                    refreshToken = refreshToken.orEmpty(),
                    isGuest = guest,
                    // Старые сессии не хранили deviceId — берём claim `dev`.
                    deviceId = preferences[SESSION_DEVICE_ID] ?: JwtDeviceId.of(accessToken),
                ),
            )
        }
    }.getOrElse { error ->
        AppLog.w(
            "Session",
            "read failed",
            "type" to error::class.simpleName,
            "message" to error.message,
        )
        SessionState.SignedOut
    }

    private companion object {
        val USER_ID = stringPreferencesKey("session.user_id")
        val ACCESS_TOKEN = stringPreferencesKey("session.access_token")
        val REFRESH_TOKEN = stringPreferencesKey("session.refresh_token")
        val GUEST = booleanPreferencesKey("session.is_guest")
        val SESSION_DEVICE_ID = stringPreferencesKey("session.device_id")
    }
}
