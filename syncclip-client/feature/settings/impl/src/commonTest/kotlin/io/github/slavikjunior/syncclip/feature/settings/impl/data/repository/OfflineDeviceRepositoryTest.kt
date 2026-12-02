package io.github.slavikjunior.syncclip.feature.settings.impl.data.repository

import io.github.slavikjunior.syncclip.core.cache.KacheWrapper
import io.github.slavikjunior.syncclip.core.database.PendingDeviceUpdateEntity
import io.github.slavikjunior.syncclip.core.datastore.DeviceIdentity
import io.github.slavikjunior.syncclip.core.datastore.DeviceIdentityStore
import io.github.slavikjunior.syncclip.feature.settings.impl.data.cache.DeviceCache
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.DeviceKind
import io.github.slavikjunior.syncclip.shared.model.Device
import io.github.slavikjunior.syncclip.shared.model.DeviceIcon
import io.github.slavikjunior.syncclip.shared.model.DevicePlatform
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes

internal class OfflineDeviceRepositoryTest {

    private val clock = MutableClock()
    private val identity = FakeDeviceIdentityStore()
    private val cache = DeviceCache(
        cache = KacheWrapper(maxSize = 1, defaultTtl = 5.minutes, clock = clock),
        clock = clock,
    )

    @Test
    fun `successful rename drops the cached directory`() = runTest {
        cache.store(listOf(device()))
        val repository = OfflineDeviceRepository(FakeDeviceApi(), FakePendingDeviceUpdateDao(), cache, identity)

        repository.updateDevice("id-1", "new name", DeviceKind.LAPTOP)

        assertNull(cache.lastKnown(), "каталог больше не должен отдавать старое имя")
    }

    @Test
    fun `failed rename keeps the cached directory`() = runTest {
        cache.store(listOf(device()))
        val api = FakeDeviceApi().apply { respondWith(Result.failure(IllegalStateException("offline"))) }
        val repository = OfflineDeviceRepository(api, FakePendingDeviceUpdateDao(), cache, identity)

        repository.updateDevice("id-1", "new name", DeviceKind.LAPTOP)

        assertNotNull(cache.lastKnown(), "без подтверждения сервера имя остаётся прежним")
    }

    @Test
    fun `flush with applied updates drops the cached directory`() = runTest {
        cache.store(listOf(device()))
        val pending = FakePendingDeviceUpdateDao(
            listOf(PendingDeviceUpdateEntity(deviceId = "id-1", name = "new name", icon = null)),
        )
        val repository = OfflineDeviceRepository(FakeDeviceApi(), pending, cache, identity)

        repository.flushPending()

        assertNull(cache.lastKnown())
    }

    @Test
    fun `flush without pending updates keeps the cached directory`() = runTest {
        cache.store(listOf(device()))
        val repository = OfflineDeviceRepository(FakeDeviceApi(), FakePendingDeviceUpdateDao(), cache, identity)

        repository.flushPending()

        assertNotNull(cache.lastKnown())
    }

    private fun device(): Device = Device(
        id = "id-1",
        name = "laptop",
        icon = DeviceIcon.DESKTOP,
        platform = DevicePlatform.ANDROID,
    )

    @Test
    fun `device list marks exactly the current device`() = runTest {
        identity.deviceId = "id-1"
        val api = FakeDeviceApi(devices = listOf(FakeDeviceApi.dto("id-1"), FakeDeviceApi.dto("id-2")))

        val devices = OfflineDeviceRepository(api, FakePendingDeviceUpdateDao(), cache, identity)
            .loadDevices()
            .getOrThrow()

        assertEquals(listOf(true, false), devices.map { it.isCurrent })
    }
}

/** Идентичность, которую тест задаёт сам: `deviceId` не должен генерироваться. */
private class FakeDeviceIdentityStore(
    var deviceId: String = "current-device",
) : DeviceIdentityStore {
    override suspend fun identity(): DeviceIdentity = DeviceIdentity(
        deviceId = deviceId,
        deviceName = "test device",
        osType = "ANDROID",
    )
}
