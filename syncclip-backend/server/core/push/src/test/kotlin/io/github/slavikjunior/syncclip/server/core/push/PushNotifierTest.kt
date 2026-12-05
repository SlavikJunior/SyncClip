package io.github.slavikjunior.syncclip.server.core.push

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** S2/S4: событие уходит в SSE-hub даже при пустом списке FCM-токенов. */
class PushNotifierTest {
    private class FakeTokenStore(
        private val tokens: List<String>,
    ) : FcmTokenStore {
        var lookups = 0
            private set
        val deleted = mutableListOf<String>()

        override suspend fun tokensFor(
            userId: String,
            exceptDeviceId: String?,
        ): List<String> {
            lookups++
            return tokens
        }

        override suspend fun delete(tokens: List<String>) {
            deleted += tokens
        }
    }

    private class RecordingSender(
        private val result: PushResult = PushResult(delivered = 0),
    ) : PushSender {
        val calls = mutableListOf<List<String>>()

        override suspend fun send(
            tokens: List<String>,
            message: PushMessage,
        ): PushResult {
            calls += tokens
            return result
        }
    }

    @Test
    fun `publishes to hub when user has no fcm tokens`() =
        runBlocking {
            val hub = NotificationHub()
            val store = FakeTokenStore(tokens = emptyList())
            val sender = RecordingSender()
            val notifier = PushNotifier(tokenStore = store, sender = sender, scope = this, hub = hub)
            val message =
                PushMessage(
                    title = "SyncClip",
                    body = "Новое устройство: Pixel",
                    data = mapOf("type" to "new_device", "deviceId" to "abc"),
                )
            val received = async(start = CoroutineStart.UNDISPATCHED) { hub.stream("u1").first() }

            val result = notifier.notifyUserAwait("u1", message)

            assertEquals(0, result.delivered)
            assertEquals(1, store.lookups)
            assertEquals(message, received.await())
            assertTrue(sender.calls.isEmpty(), "без токенов FCM не вызывается")
        }

    @Test
    fun `publishes before querying fcm tokens`() =
        runBlocking {
            val hub = NotificationHub()
            val seen = CompletableDeferred<PushMessage>()
            launch(Dispatchers.Unconfined) { seen.complete(hub.stream("u1").first()) }
            var publishedBeforeLookup = false
            val store =
                object : FcmTokenStore {
                    override suspend fun tokensFor(
                        userId: String,
                        exceptDeviceId: String?,
                    ): List<String> {
                        // К моменту чтения токенов событие уже обязано быть в hub.
                        publishedBeforeLookup = seen.isCompleted
                        return emptyList()
                    }

                    override suspend fun delete(tokens: List<String>) = Unit
                }
            val notifier = PushNotifier(tokenStore = store, sender = RecordingSender(), scope = this, hub = hub)

            notifier.notifyUserAwait("u1", PushMessage(title = "t", body = "b", data = mapOf("type" to "x")))

            assertEquals("x", seen.await().data["type"])
            assertTrue(publishedBeforeLookup, "hub.publish должен идти до listFcmTokensForUser")
        }
}
