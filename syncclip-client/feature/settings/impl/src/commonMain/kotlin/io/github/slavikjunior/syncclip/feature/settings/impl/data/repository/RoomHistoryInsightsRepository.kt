package io.github.slavikjunior.syncclip.feature.settings.impl.data.repository

import io.github.slavikjunior.syncclip.core.database.ClipboardInsightsDao
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.DailyCopyCount
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.DeviceCopyCount
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.DuplicateCopy
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.DuplicateGroup
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.HistoryStatistics
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.repository.HistoryInsightsRepository
import io.github.slavikjunior.syncclip.shared.model.Device
import io.github.slavikjunior.syncclip.shared.model.DeviceDirectory
import kotlin.math.roundToInt

private const val DAY_MILLIS = 86_400_000L
private const val STATISTICS_DAYS = 30
private const val CHART_DAYS = 7
private const val TOP_DEVICES = 3

internal class RoomHistoryInsightsRepository(
    private val dao: ClipboardInsightsDao,
    private val devices: DeviceDirectory? = null,
) : HistoryInsightsRepository {

    override suspend fun statistics(nowMillis: Long): HistoryStatistics {
        val today = nowMillis / DAY_MILLIS
        val since30 = (today - (STATISTICS_DAYS - 1)) * DAY_MILLIS
        val since7 = (today - (CHART_DAYS - 1)) * DAY_MILLIS

        val total = dao.totalCount()
        val month = dao.countSince(since30)
        // Заполняем пропуски нулями: график не должен «схлопывать» дни без
        // копий, иначе столбцы визуально не соответствуют календарю.
        val byDay = dao.dailyCounts(since7).associate { it.dayIndex to it.count }
        val week = (today - (CHART_DAYS - 1)..today).map { day ->
            DailyCopyCount(dayIndex = day, count = byDay[day] ?: 0)
        }
        val directory = runCatching { devices?.devices() }.getOrNull().orEmpty()
        val top = dao.topSourceDevices(TOP_DEVICES).map { row ->
            DeviceCopyCount(
                deviceId = row.sourceDeviceId,
                deviceName = directory.nameOf(row.sourceDeviceId),
                count = row.count,
            )
        }
        return HistoryStatistics(
            totalCopies = total,
            averagePerDay = month.toDouble() / STATISTICS_DAYS,
            lastWeek = week,
            topDevices = top,
            averageBytes = dao.averageTextBytes().roundToInt(),
        )
    }

    override suspend fun duplicates(limit: Int): List<DuplicateGroup> =
        dao.duplicateTexts(limit).map { row ->
            DuplicateGroup(text = row.text, count = row.count, removableCount = row.count - 1)
        }

    override suspend fun copies(text: String): List<DuplicateCopy> =
        dao.entriesWithText(text).map { entry ->
            DuplicateCopy(
                id = entry.id,
                timestampMillis = entry.timestampMillis,
                sourceDeviceId = entry.sourceDeviceId,
            )
        }

    override suspend fun deleteDuplicates(): Int {
        var removed = 0
        dao.duplicateTexts(HistoryInsightsRepository.MAX_DUPLICATE_GROUPS).forEach { row ->
            // Свежая копия остаётся: список отсортирован по timestamp DESC.
            val stale = dao.entriesWithText(row.text).drop(1).map { it.id }
            if (stale.isNotEmpty()) {
                dao.deleteByIds(stale)
                removed += stale.size
            }
        }
        return removed
    }

    private fun List<Device>.nameOf(deviceId: String): String =
        firstOrNull { it.id == deviceId }?.name ?: deviceId
}
