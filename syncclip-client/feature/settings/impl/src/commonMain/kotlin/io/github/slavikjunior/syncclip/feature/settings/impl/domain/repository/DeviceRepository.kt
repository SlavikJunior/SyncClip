package io.github.slavikjunior.syncclip.feature.settings.impl.domain.repository

import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.DeviceItem
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.DeviceKind
import kotlinx.coroutines.flow.Flow

internal interface DeviceRepository {
    suspend fun loadDevices(): Result<List<DeviceItem>>
    suspend fun updateDevice(
        id: String,
        name: String?,
        icon: DeviceKind?,
    ): Result<DeviceItem>

    /** FR-5.4: удалить устройство из аккаунта (отзывает его сессии). */
    suspend fun deleteDevice(id: String): Result<Unit>

    /** Повторная отправка отложенных изменений после восстановления сети. */
    suspend fun flushPending(): Int
    fun observePendingCount(): Flow<Int>
}
