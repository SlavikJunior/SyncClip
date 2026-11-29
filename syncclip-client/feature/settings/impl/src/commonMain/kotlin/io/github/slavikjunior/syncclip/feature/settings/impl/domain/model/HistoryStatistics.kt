package io.github.slavikjunior.syncclip.feature.settings.impl.domain.model

/** Одна точка графика «копии по дням» (US-029). */
internal data class DailyCopyCount(
    /** День от эпохи UTC. */
    val dayIndex: Long,
    val count: Int,
)

/** Сколько пакетов дало устройство (US-029). */
internal data class DeviceCopyCount(
    val deviceId: String,
    val deviceName: String,
    val count: Int,
)

/** Агрегаты истории для экрана статистики (US-029). */
internal data class HistoryStatistics(
    val totalCopies: Int = 0,
    /** Среднее число копий в день за последние 30 дней. */
    val averagePerDay: Double = 0.0,
    /** Семь дней, включая сегодняшний; пустые дни — с нулём. */
    val lastWeek: List<DailyCopyCount> = emptyList(),
    val topDevices: List<DeviceCopyCount> = emptyList(),
    val averageBytes: Int = 0,
)

/** Группа одинаковых записей (US-030). */
internal data class DuplicateGroup(
    val text: String,
    val count: Int,
    /** Сколько дублей удалит «Удалить дубли»: все копии, кроме самой свежей. */
    val removableCount: Int,
)

/** Одна копия текста в группе дубликатов: время и устройство-источник. */
internal data class DuplicateCopy(
    val id: String,
    val timestampMillis: Long,
    val sourceDeviceId: String?,
)
