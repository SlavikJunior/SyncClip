package io.github.slavikjunior.syncclip.feature.settings.impl.data.repository

import io.github.slavikjunior.syncclip.core.database.PendingDeviceUpdateDao
import io.github.slavikjunior.syncclip.core.database.PendingDeviceUpdateEntity
import io.github.slavikjunior.syncclip.core.datastore.DeviceIdentityStore
import io.github.slavikjunior.syncclip.feature.settings.impl.data.cache.DeviceCache
import io.github.slavikjunior.syncclip.feature.settings.impl.data.mapper.toDomain
import io.github.slavikjunior.syncclip.feature.settings.impl.data.mapper.toTransport
import io.github.slavikjunior.syncclip.feature.settings.impl.data.remote.DeviceApi
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.DeviceItem
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.DeviceKind
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.repository.DeviceRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

internal class OfflineDeviceRepository(
    private val api: DeviceApi,
    private val pendingDao: PendingDeviceUpdateDao,
    private val deviceCache: DeviceCache,
    private val identity: DeviceIdentityStore,
) : DeviceRepository {

    override suspend fun loadDevices(): Result<List<DeviceItem>> = runCatching {
        val currentDeviceId = identity.identity().deviceId
        val pending = pendingDao.observeAll().first()
        api.getDevices().getOrThrow().map { dto ->
            val update = pending.firstOrNull { it.deviceId == dto.id }
            if (update == null) {
                dto.toDomain(currentDeviceId)
            } else {
                dto.copy(
                    name = update.name ?: dto.name,
                    icon = update.icon ?: dto.icon,
                ).toDomain(currentDeviceId)
            }
        }
    }

    override suspend fun updateDevice(
        id: String,
        name: String?,
        icon: DeviceKind?,
    ): Result<DeviceItem> {
        val result = api.updateDevice(id, name, icon?.toTransport())
        if (result.isFailure) {
            pendingDao.upsert(
                PendingDeviceUpdateEntity(
                    deviceId = id,
                    name = name,
                    icon = icon?.toTransport(),
                ),
            )
            return Result.failure(
                result.exceptionOrNull() ?: IllegalStateException("Device update failed"),
            )
        }
        pendingDao.delete(id)
        // Каталог кэшируется отдельно от экрана настроек: без сброса History
        // показывал бы старое имя до истечения TTL.
        deviceCache.invalidate()
        val updated = result.getOrNull()
            ?: return Result.failure(result.exceptionOrNull() ?: IllegalStateException("Device update failed"))
        return Result.success(updated.toDomain(identity.identity().deviceId))
    }

    override suspend fun deleteDevice(id: String): Result<Unit> {
        val result = api.deleteDevice(id)
        if (result.isSuccess) {
            // Отложенное переименование удалённого устройства больше не нужно.
            pendingDao.delete(id)
            // Каталог кэшируется: без сброса удалённая строка жила бы до TTL.
            deviceCache.invalidate()
        }
        return result
    }

    override suspend fun flushPending(): Int {
        var applied = 0
        pendingDao.observeAll().first().forEach { update ->
            val result = api.updateDevice(update.deviceId, update.name, update.icon)
            if (result.isSuccess) {
                pendingDao.delete(update.deviceId)
                applied++
            }
        }
        if (applied > 0) {
            deviceCache.invalidate()
        }
        return applied
    }

    override fun observePendingCount(): Flow<Int> =
        pendingDao.observeAll().map { it.size }
}
