package io.github.slavikjunior.syncclip.core.database

import androidx.room.ColumnInfo

/** Копии за календарный день (US-029); [dayIndex] — номер дня от эпохи UTC. */
data class DailyCountRow(
    @ColumnInfo(name = "dayIndex") val dayIndex: Long,
    @ColumnInfo(name = "count") val count: Int,
)

/** Сколько пакетов пришло с устройства (US-029, топ-3). */
data class DeviceCountRow(
    @ColumnInfo(name = "sourceDeviceId") val sourceDeviceId: String,
    @ColumnInfo(name = "count") val count: Int,
)

/** Текст, встречающийся в истории больше одного раза (US-030). */
data class DuplicateTextRow(
    @ColumnInfo(name = "text") val text: String,
    @ColumnInfo(name = "count") val count: Int,
)
