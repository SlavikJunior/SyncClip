package io.github.slavikjunior.syncclip.shared.network

import io.ktor.sse.ServerSentEvent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Парсинг SSE-события, политика backoff и цикл переподключения.
 *
 * Полный `events()` через MockEngine не тестируется: MockEngine не объявляет
 * `SSECapability`, и Ktor отклоняет такой запрос до сетевого слоя
 * («Engine doesn't support SSECapability»). Сам цикл покрыт через
 * [notificationEventFlow] с подменёнными `openStream`/`wait`.
 */
internal class NotificationStreamClientTest {

    @Test
    fun `notification event is parsed into stream event`() {
        val event = parseNotificationEvent(
            ServerSentEvent(
                event = "notification",
                data = """{"type":"new_device","title":"SyncClip",""" +
                    """"body":"Новое устройство: Pixel","data":{"deviceId":"abc"}}""",
            ),
        )

        assertNotNull(event)
        assertEquals("new_device", event.type)
        assertEquals("SyncClip", event.title)
        assertEquals("Новое устройство: Pixel", event.body)
        assertEquals(mapOf("deviceId" to "abc"), event.data)
    }

    @Test
    fun `unknown fields are ignored`() {
        val event = parseNotification("""{"type":"master_password_failed","title":"SyncClip",""" +
            """"body":"Неудачный вход","data":{},"serverVersion":"2"}""")

        assertNotNull(event)
        assertEquals("master_password_failed", event.type)
        assertEquals(emptyMap(), event.data)
    }

    @Test
    fun `other event names are ignored`() {
        val event = parseNotificationEvent(
            ServerSentEvent(event = "ping", data = """{"type":"new_device","title":"x","body":"y"}"""),
        )

        assertNull(event)
    }

    @Test
    fun `event without payload is ignored`() {
        assertNull(parseNotificationEvent(ServerSentEvent(event = "notification", data = null)))
    }

    @Test
    fun `malformed payload does not throw`() {
        assertNull(parseNotification("not-a-json"))
        assertNull(parseNotification("""{"type":"new_device"}"""))
    }

    @Test
    fun `backoff doubles up to the maximum`() {
        assertEquals(5.seconds, notificationReconnectDelay(5.seconds, 60.seconds, attempt = 0))
        assertEquals(10.seconds, notificationReconnectDelay(5.seconds, 60.seconds, attempt = 1))
        assertEquals(20.seconds, notificationReconnectDelay(5.seconds, 60.seconds, attempt = 2))
        assertEquals(40.seconds, notificationReconnectDelay(5.seconds, 60.seconds, attempt = 3))
        assertEquals(60.seconds, notificationReconnectDelay(5.seconds, 60.seconds, attempt = 4))
        assertEquals(60.seconds, notificationReconnectDelay(5.seconds, 60.seconds, attempt = 32))
    }

    @Test
    fun `reconnect loop grows backoff and resets after an event`() = runTest {
        val waits = mutableListOf<Duration>()
        val received = mutableListOf<NotificationStreamEvent>()
        var opens = 0

        val stream = notificationEventFlow(
            openStream = { onEvent ->
                when (opens++) {
                    0, 1 -> throw IllegalStateException("handshake failed")
                    2 -> {
                        onEvent(
                            ServerSentEvent(
                                event = "notification",
                                data = """{"type":"new_device","title":"SyncClip","body":"b"}""",
                            ),
                        )
                        throw IllegalStateException("stream closed")
                    }

                    else -> throw StopLoop()
                }
            },
            reconnectDelay = 5.seconds,
            maxReconnectDelay = 60.seconds,
            wait = {
                waits += it
                if (waits.size == 3) throw StopLoop()
            },
            onError = {},
        )

        runCatching { stream.collect { received += it } }

        assertEquals(listOf(5.seconds, 10.seconds, 5.seconds), waits)
        assertEquals(1, received.size)
    }
}

private class StopLoop : RuntimeException()
