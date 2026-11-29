package io.github.slavikjunior.syncclip.feature.settings.impl.data.repository

import io.github.slavikjunior.syncclip.core.database.ClipboardEventEntity
import io.github.slavikjunior.syncclip.core.database.ClipboardInsightsDao
import io.github.slavikjunior.syncclip.core.database.DailyCountRow
import io.github.slavikjunior.syncclip.core.database.DeviceCountRow
import io.github.slavikjunior.syncclip.core.database.DuplicateTextRow

/** DAO статистики в памяти: повторяет SQL из [ClipboardInsightsDao]. */
internal class FakeInsightsDao(
    initial: List<ClipboardEventEntity> = emptyList(),
) : ClipboardInsightsDao {

    private val events = initial.toMutableList()

    override suspend fun totalCount(): Int = events.size

    override suspend fun countSince(sinceMillis: Long): Int =
        events.count { it.timestampMillis >= sinceMillis }

    override suspend fun dailyCounts(sinceMillis: Long): List<DailyCountRow> =
        events.filter { it.timestampMillis >= sinceMillis }
            .groupBy { it.timestampMillis / 86_400_000L }
            .map { (day, rows) -> DailyCountRow(day, rows.size) }
            .sortedBy { it.dayIndex }

    override suspend fun topSourceDevices(limit: Int): List<DeviceCountRow> =
        events.filter { it.sourceDeviceId != null }
            .groupingBy { it.sourceDeviceId!! }
            .eachCount()
            .map { (device, count) -> DeviceCountRow(device, count) }
            .sortedWith(compareByDescending<DeviceCountRow> { it.count }.thenBy { it.sourceDeviceId })
            .take(limit)

    override suspend fun averageTextBytes(): Double =
        if (events.isEmpty()) 0.0 else events.sumOf { it.text.encodeToByteArray().size }.toDouble() / events.size

    override suspend fun duplicateTexts(limit: Int): List<DuplicateTextRow> =
        events.groupingBy { it.text }
            .eachCount()
            .filter { it.value > 1 }
            .map { (text, count) -> DuplicateTextRow(text, count) }
            .sortedWith(compareByDescending<DuplicateTextRow> { it.count }.thenBy { it.text })
            .take(limit)

    override suspend fun entriesWithText(text: String): List<ClipboardEventEntity> =
        events.filter { it.text == text }.sortedByDescending { it.timestampMillis }

    override suspend fun deleteByIds(ids: List<String>) {
        val removed = ids.toSet()
        events.removeAll { it.id in removed }
    }
}
