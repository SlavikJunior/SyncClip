package io.github.slavikjunior.syncclip.server.contracts

import io.github.slavikjunior.syncclip.server.contracts.dto.notification.NotificationStreamEvent
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

/** S1/S4: проводной формат SSE-события `notification`. */
class NotificationStreamEventTest {
    private val json =
        Json {
            ignoreUnknownKeys = true
            explicitNulls = false
            encodeDefaults = false
        }

    @Test
    fun `event encodes to the documented shape`() {
        val event =
            NotificationStreamEvent(
                type = "new_device",
                title = "SyncClip",
                body = "Новое устройство: Pixel",
                data = mapOf("type" to "new_device", "deviceId" to "abc"),
            )

        val encoded = json.encodeToString(NotificationStreamEvent.serializer(), event)

        assertEquals(
            """{"type":"new_device","title":"SyncClip","body":"Новое устройство: Pixel",""" +
                """"data":{"type":"new_device","deviceId":"abc"}}""",
            encoded,
        )
    }

    @Test
    fun `event decodes and data defaults to empty`() {
        val decoded =
            json.decodeFromString(
                NotificationStreamEvent.serializer(),
                """{"type":"master_password_failed","title":"SyncClip","body":"x"}""",
            )

        assertEquals("master_password_failed", decoded.type)
        assertEquals(emptyMap(), decoded.data)
    }
}
