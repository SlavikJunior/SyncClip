package io.github.slavikjunior.syncclip.server.feature.notifications.api

import io.github.slavikjunior.syncclip.server.contracts.error.ErrorCode
import io.github.slavikjunior.syncclip.server.contracts.error.ForbiddenException
import io.github.slavikjunior.syncclip.server.contracts.model.AuthContext
import io.github.slavikjunior.syncclip.server.contracts.model.DeviceType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class NotificationStreamAccessTest {
    @Test
    fun `guest is forbidden`() {
        val exception =
            assertFailsWith<ForbiddenException> {
                ensureNotificationStreamAccess(context(DeviceType.GUEST))
            }

        assertEquals(ErrorCode.FORBIDDEN_FOR_GUEST, exception.code)
    }

    @Test
    fun `permanent device passes`() {
        ensureNotificationStreamAccess(context(DeviceType.PERMANENT))
    }

    private fun context(type: DeviceType) =
        AuthContext(
            userId = "user-1",
            deviceId = "device-1",
            deviceName = "Desktop",
            deviceType = type,
        )
}
