package io.github.slavikjunior.syncclip.feature.sync.impl.data.repository

import io.github.slavikjunior.syncclip.core.clipboard.EpochClock
import io.github.slavikjunior.syncclip.core.datastore.AppSettingsStore
import io.github.slavikjunior.syncclip.core.datastore.ClipboardSettingsStore
import io.github.slavikjunior.syncclip.core.database.ClipboardEventDao
import io.github.slavikjunior.syncclip.core.database.ClipboardEventEntity
import io.github.slavikjunior.syncclip.core.platform.AppLog
import io.github.slavikjunior.syncclip.feature.sync.impl.domain.model.SensitiveContentDetector
import io.github.slavikjunior.syncclip.feature.sync.impl.domain.repository.ClipboardHistoryWriter
import kotlin.uuid.Uuid

/**
 * Запись копирования в Room с политикой вытеснения FR-4.3.
 *
 * Лимиты берутся из [ClipboardSettingsStore] на момент каждой записи, поэтому
 * изменение настроек применяется к следующему же событию. Вытесняются только
 * непривязанные записи: закреплённые не удаляются по количеству и TTL, но
 * учитываются в лимите памяти.
 *
 * US-021: если включена автоочистка чувствительных данных, запись получает
 * `expiresAtMillis = сейчас + 5 минут`. Просроченные записи удаляются при
 * следующей записи: отдельный планировщик не нужен, а данные не переживают
 * пятиминутное окно, даже если приложение закрыли сразу после копирования.
 */
internal class RoomClipboardHistoryWriter(
    private val dao: ClipboardEventDao,
    private val clock: EpochClock,
    private val settings: ClipboardSettingsStore,
    private val appSettings: AppSettingsStore? = null,
    private val newId: () -> String = { Uuid.random().toString() },
) : ClipboardHistoryWriter {

    override suspend fun save(
        text: String,
        timestampMillis: Long,
        sourceDeviceId: String?,
        eventId: String?,
    ) {
        val nowMillis = clock.nowMillis()
        val expiresAt = sensitiveExpiry(text, nowMillis)
        AppLog.d(
            "HistoryWriter",
            "save",
            "eventId" to eventId,
            "source" to (sourceDeviceId ?: "local"),
            "text" to AppLog.fingerprint(text),
            "timestamp" to timestampMillis,
            "expiresAt" to expiresAt,
        )
        dao.upsert(
            ClipboardEventEntity(
                // Входящий пакет идемпотентен по `eventId`: сервер повторяет
                // доставку после потерянного ACK, а реестр дедупликации живёт
                // только в памяти и пуст после перезапуска.
                id = eventId ?: newId(),
                text = text,
                timestampMillis = timestampMillis,
                sourceDeviceId = sourceDeviceId,
                isPinned = false,
                isFavorite = false,
                expiresAtMillis = expiresAt,
            ),
        )
        evict(nowMillis)
    }

    /** Срок жизни чувствительной записи; `null` — обычная запись. */
    private suspend fun sensitiveExpiry(text: String, nowMillis: Long): Long? {
        val store = appSettings ?: return null
        // Сбой чтения настроек не должен мешать сохранить запись.
        val autoClear = runCatching { store.current().autoClearSensitive }.getOrDefault(false)
        if (!autoClear) return null
        if (!SensitiveContentDetector.isSensitive(text)) return null
        return nowMillis + SensitiveContentDetector.SENSITIVE_TTL_MILLIS
    }

    private suspend fun evict(nowMillis: Long) {
        // Просроченные чувствительные записи удаляются первыми: это обещание
        // пользователю, а не оптимизация.
        val expiredSensitive = dao.expiredSensitiveIds(nowMillis)
        if (expiredSensitive.isNotEmpty()) dao.deleteWithAssignments(expiredSensitive)

        val limits = settings.current()
        val ttlMillis = limits.ttlHours * 60L * 60L * 1000L

        if (expiredSensitive.isNotEmpty()) {
            AppLog.i("HistoryWriter", "evicted expired sensitive", "count" to expiredSensitive.size)
        }

        val expired = dao.expiredUnpinnedIds(nowMillis - ttlMillis)
        if (expired.isNotEmpty()) {
            dao.deleteWithAssignments(expired)
            AppLog.i("HistoryWriter", "evicted by ttl", "count" to expired.size, "ttlHours" to limits.ttlHours)
        }

        val excess = dao.count("") - limits.maxEntries
        if (excess > 0) {
            val removed = dao.oldestUnpinnedIds(excess)
            dao.deleteWithAssignments(removed)
            AppLog.i("HistoryWriter", "evicted by count", "count" to removed.size, "maxEntries" to limits.maxEntries)
        }

        val overflow = dao.totalBytes() - limits.maxBytes
        if (overflow > 0) {
            // Размеры берём одним запросом и удаляем ровно до покрытия
            // превышения: пересчёт `SUM` после каждой записи был O(n²) на
            // полной истории. Закреплённые не вытесняются, поэтому остаток
            // превышения дотянет следующая запись.
            var remaining = overflow
            val victims = mutableListOf<String>()
            for (row in dao.oldestUnpinnedSizes(EVICTION_SCAN_LIMIT)) {
                if (remaining <= 0) break
                victims += row.id
                remaining -= row.bytes
            }
            if (victims.isNotEmpty()) {
                dao.deleteWithAssignments(victims)
                AppLog.i(
                    "HistoryWriter",
                    "evicted by bytes",
                    "count" to victims.size,
                    "overflow" to overflow,
                    "maxBytes" to limits.maxBytes,
                )
            }
        }
    }

    private companion object {
        /** Сколько старейших записей просматривать за одну очистку. */
        const val EVICTION_SCAN_LIMIT = 200
    }
}
