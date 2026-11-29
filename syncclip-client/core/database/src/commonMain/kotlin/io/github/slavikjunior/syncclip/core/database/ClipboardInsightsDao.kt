package io.github.slavikjunior.syncclip.core.database

import androidx.room.Dao
import androidx.room.Query

/**
 * Агрегаты истории для экрана статистики и поиска дубликатов (US-029, US-030).
 *
 * Отдельный DAO, а не методы [ClipboardEventDao]: экран настроек не должен
 * зависеть от полного контракта истории, а тесты подставляют узкую заглушку.
 */
@Dao
interface ClipboardInsightsDao {

    /** US-029: всего копий за всё время. */
    @Query("SELECT COUNT(*) FROM clipboard_events")
    suspend fun totalCount(): Int

    /** US-029: копии с момента [sinceMillis] (включительно). */
    @Query("SELECT COUNT(*) FROM clipboard_events WHERE timestampMillis >= :sinceMillis")
    suspend fun countSince(sinceMillis: Long): Int

    /**
     * US-029: копии по дням. Деление на длину суток в миллисекундах даёт
     * UTC-день от эпохи — график не зависит от часового пояса устройства.
     */
    @Query(
        "SELECT timestampMillis / 86400000 AS dayIndex, COUNT(*) AS count " +
            "FROM clipboard_events WHERE timestampMillis >= :sinceMillis " +
            "GROUP BY dayIndex ORDER BY dayIndex ASC",
    )
    suspend fun dailyCounts(sinceMillis: Long): List<DailyCountRow>

    /** US-029: топ устройств-источников по количеству пакетов. */
    @Query(
        "SELECT sourceDeviceId, COUNT(*) AS count FROM clipboard_events " +
            "WHERE sourceDeviceId IS NOT NULL " +
            "GROUP BY sourceDeviceId ORDER BY count DESC, sourceDeviceId ASC LIMIT :limit",
    )
    suspend fun topSourceDevices(limit: Int): List<DeviceCountRow>

    /** US-029: средний размер текста записи в байтах UTF-8. */
    @Query("SELECT COALESCE(AVG(LENGTH(CAST(text AS BLOB))), 0) FROM clipboard_events")
    suspend fun averageTextBytes(): Double

    /** US-030: тексты, встречающиеся больше одного раза, по убыванию числа копий. */
    @Query(
        "SELECT text, COUNT(*) AS count FROM clipboard_events " +
            "GROUP BY text HAVING COUNT(*) > 1 ORDER BY count DESC, text ASC LIMIT :limit",
    )
    suspend fun duplicateTexts(limit: Int): List<DuplicateTextRow>

    /** US-030: все копии одного текста, свежие первыми. */
    @Query("SELECT * FROM clipboard_events WHERE text = :text ORDER BY timestampMillis DESC")
    suspend fun entriesWithText(text: String): List<ClipboardEventEntity>

    /** US-030: удалить выбранные копии (оставляем самую свежую). */
    @Query("DELETE FROM clipboard_events WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)
}
