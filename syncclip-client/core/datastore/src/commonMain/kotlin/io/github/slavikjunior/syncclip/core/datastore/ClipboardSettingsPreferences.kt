package io.github.slavikjunior.syncclip.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import io.github.slavikjunior.syncclip.core.platform.AppLog
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlin.time.Clock

/**
 * Тумблеры синхронизации и лимиты истории в DataStore.
 *
 * Повреждённый файл настроек не должен блокировать синхронизацию, поэтому
 * ошибка чтения трактуется как значения по умолчанию.
 *
 * Пауза (FR-11.1) хранится как отметка времени: поток сам «просыпается» в
 * момент её окончания и эмитит `isOnline = true`, поэтому транспорты,
 * ожидающие `state.first { it.isOnline }`, не зависают.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
internal class ClipboardSettingsPreferences(
    private val dataStore: DataStore<Preferences>,
    private val nowMillis: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) : ClipboardSettingsStore {

    override val state: Flow<ClipboardSettings> = dataStore.data
        // Битый файл настроек (краш при записи, «нет места», ручная правка) не
        // должен ронять коллекторов: `viewModelScope.launch { state.collect }`
        // на Android убил бы процесс, а транспорты перезапускались бы вечно.
        // Как у [E2eeLockoutPreferences]: считаем, что настроек нет.
        .catch { error ->
            AppLog.w(
                "ClipboardSettings",
                "read failed, using defaults",
                "type" to error::class.simpleName,
                "message" to error.message,
            )
            emit(emptyPreferences())
        }
        .map { preferences ->
            preferences.toSettings() to (preferences[IS_ONLINE] ?: true)
        }
        // flatMapLatest, а не transform: ожидание паузы не должно блокировать
        // апстрим, иначе досрочная отмена паузы из UI (clearPause/setOnline)
        // не дойдёт до транспортов до истечения исходного дедлайна.
        .flatMapLatest { (settings, baseOnline) ->
            val until = settings.pauseUntilMillis ?: return@flatMapLatest flowOf(settings)
            flow {
                emit(settings)
                val remaining = until - nowMillis()
                if (remaining > 0) {
                    // По истечении паузы состояние снова онлайн — без записи в файл:
                    // отметка времени уже в прошлом, а ручной Offline сохраняется.
                    delay(remaining)
                    emit(settings.copy(isOnline = baseOnline, pauseUntilMillis = null))
                }
            }
        }

    override suspend fun current(): ClipboardSettings =
        runCatching { state.first() }.getOrElse { error ->
            AppLog.w(
                "ClipboardSettings",
                "current() failed, using defaults",
                "type" to error::class.simpleName,
                "message" to error.message,
            )
            ClipboardSettings()
        }

    override suspend fun setOnline(isOnline: Boolean) {
        AppLog.i("ClipboardSettings", "write:isOnline", "value" to isOnline)
        dataStore.edit { preferences ->
            preferences[IS_ONLINE] = isOnline
            // Ручное выключение отменяет запланированную паузу.
            if (!isOnline) preferences.remove(PAUSE_UNTIL)
        }
    }

    override suspend fun setAutoInsert(autoInsert: Boolean) {
        AppLog.i("ClipboardSettings", "write:autoInsert", "value" to autoInsert)
        dataStore.edit { preferences -> preferences[AUTO_INSERT] = autoInsert }
    }

    override suspend fun setMaxEntries(value: Int): Boolean {
        if (!HistoryLimitsRules.isValidEntries(value)) {
            AppLog.w("ClipboardSettings", "reject:maxEntries", "value" to value)
            return false
        }
        AppLog.i("ClipboardSettings", "write:maxEntries", "value" to value)
        dataStore.edit { preferences -> preferences[MAX_ENTRIES] = value }
        return true
    }

    override suspend fun setTtlHours(value: Int): Boolean {
        if (!HistoryLimitsRules.isValidTtlHours(value)) {
            AppLog.w("ClipboardSettings", "reject:ttlHours", "value" to value)
            return false
        }
        AppLog.i("ClipboardSettings", "write:ttlHours", "value" to value)
        dataStore.edit { preferences -> preferences[TTL_HOURS] = value }
        return true
    }

    override suspend fun setMaxBytes(value: Long): Boolean {
        if (!HistoryLimitsRules.isValidBytes(value)) {
            AppLog.w("ClipboardSettings", "reject:maxBytes", "value" to value)
            return false
        }
        AppLog.i("ClipboardSettings", "write:maxBytes", "value" to value)
        dataStore.edit { preferences -> preferences[MAX_BYTES] = value }
        return true
    }

    override suspend fun setHistoryLimits(
        maxEntries: Int,
        ttlHours: Int,
        maxBytes: Long,
    ): Boolean {
        if (!HistoryLimitsRules.validate(maxEntries, ttlHours, maxBytes)) {
            AppLog.w(
                "ClipboardSettings",
                "reject:historyLimits",
                "maxEntries" to maxEntries,
                "ttlHours" to ttlHours,
                "maxBytes" to maxBytes,
            )
            return false
        }
        AppLog.i(
            "ClipboardSettings",
            "write:historyLimits",
            "maxEntries" to maxEntries,
            "ttlHours" to ttlHours,
            "maxBytes" to maxBytes,
        )
        dataStore.edit { preferences ->
            preferences[MAX_ENTRIES] = maxEntries
            preferences[TTL_HOURS] = ttlHours
            preferences[MAX_BYTES] = maxBytes
        }
        return true
    }

    override suspend fun setPauseUntil(untilMillis: Long) {
        AppLog.i("ClipboardSettings", "write:pauseUntil", "untilMillis" to untilMillis)
        dataStore.edit { preferences -> preferences[PAUSE_UNTIL] = untilMillis }
    }

    override suspend fun clearPause() {
        AppLog.i("ClipboardSettings", "write:clearPause")
        dataStore.edit { preferences -> preferences.remove(PAUSE_UNTIL) }
    }

    private fun Preferences.toSettings(): ClipboardSettings {
        val baseOnline = this[IS_ONLINE] ?: true
        // Просроченная отметка — не пауза: иначе после перезапуска устройство
        // осталось бы офлайн без объяснения в UI.
        val pauseUntil = this[PAUSE_UNTIL]?.takeIf { it > nowMillis() }
        return ClipboardSettings(
            isOnline = baseOnline && pauseUntil == null,
            autoInsert = this[AUTO_INSERT] ?: true,
            // Лимиты проверяются и на чтении: отрицательный `ttlHours` из
            // повреждённого файла сделал бы cutoff в будущем, и вытеснение
            // стёрло бы всю историю; невалидные байты — то же самое.
            maxEntries = this[MAX_ENTRIES]
                ?.takeIf(HistoryLimitsRules::isValidEntries)
                ?: ClipboardSettings.DEFAULT_MAX_ENTRIES,
            ttlHours = this[TTL_HOURS]
                ?.takeIf(HistoryLimitsRules::isValidTtlHours)
                ?: ClipboardSettings.DEFAULT_TTL_HOURS,
            maxBytes = this[MAX_BYTES]
                ?.takeIf(HistoryLimitsRules::isValidBytes)
                ?: ClipboardSettings.DEFAULT_MAX_BYTES,
            pauseUntilMillis = pauseUntil,
        )
    }

    private companion object {
        val IS_ONLINE = booleanPreferencesKey("clipboard.is_online")
        val AUTO_INSERT = booleanPreferencesKey("clipboard.auto_insert")
        val MAX_ENTRIES = intPreferencesKey("history.max_entries")
        val TTL_HOURS = intPreferencesKey("history.ttl_hours")
        val MAX_BYTES = longPreferencesKey("history.max_bytes")
        val PAUSE_UNTIL = longPreferencesKey("clipboard.pause_until")
    }
}
