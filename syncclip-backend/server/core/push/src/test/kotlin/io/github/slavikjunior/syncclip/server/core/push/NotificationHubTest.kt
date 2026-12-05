package io.github.slavikjunior.syncclip.server.core.push

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** S4: hub фильтрует события по userId и раздаёт их всем подписчикам. */
class NotificationHubTest {
    private fun message(type: String) =
        PushMessage(title = "SyncClip", body = "body-$type", data = mapOf("type" to type))

    @Test
    fun `stream filters events by user`() =
        runBlocking {
            val hub = NotificationHub()
            val mine = async(start = CoroutineStart.UNDISPATCHED) { hub.stream("u1").first() }
            val other = async(start = CoroutineStart.UNDISPATCHED) { hub.stream("u2").first() }
            val event = message("new_device")

            hub.publish("u1", event)

            assertEquals(event, mine.await())
            yield()
            assertFalse(other.isCompleted, "чужой пользователь не должен получать событие")
            other.cancel()
        }

    @Test
    fun `several events arrive in order for every subscriber`() =
        runBlocking {
            val hub = NotificationHub()
            val expected =
                listOf(
                    message("new_device"),
                    message("master_password_failed"),
                    message("new_device"),
                )
            val first =
                async(start = CoroutineStart.UNDISPATCHED) {
                    hub.stream("u1").take(expected.size).toList()
                }
            val second =
                async(start = CoroutineStart.UNDISPATCHED) {
                    hub.stream("u1").take(expected.size).toList()
                }

            expected.forEach { hub.publish("u1", it) }

            assertEquals(expected, first.await())
            assertEquals(expected, second.await())
        }
}
