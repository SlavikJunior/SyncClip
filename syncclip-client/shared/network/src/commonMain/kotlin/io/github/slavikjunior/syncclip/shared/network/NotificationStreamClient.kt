package io.github.slavikjunior.syncclip.shared.network

import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.sse.sse
import io.ktor.client.plugins.timeout
import io.ktor.sse.ServerSentEvent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Событие потока уведомлений безопасности.
 *
 * Контракт сервера: `event: notification`, а `data` — JSON с полями
 * [type], [title], [body] и произвольным словарём [data]. Неизвестные поля
 * игнорируются, чтобы сервер мог расширять событие без ломки клиента.
 */
@Serializable
public data class NotificationStreamEvent(
    val type: String,
    val title: String,
    val body: String,
    val data: Map<String, String> = emptyMap(),
)

/**
 * Источник событий безопасности. Интерфейс отделяет Desktop-сервис от сети,
 * чтобы жизненный цикл подписки проверялся фейковым потоком.
 */
public fun interface NotificationStream {
    public fun events(): Flow<NotificationStreamEvent>
}

/**
 * SSE-клиент `GET /v1/notifications/stream`.
 *
 * Авторизацию, refresh по `401` и завершение сессии делает общий
 * [SyncClipHttpClient]; клиент лишь держит поток и переподключается с
 * экспоненциальным backoff, когда сервер закрыл соединение или запрос упал.
 *
 * Переподключение внешнее (а не внутреннее у `SSE`), потому что после refresh
 * нужно заново пройти `defaultRequest` и получить свежий заголовок.
 */
public class NotificationStreamClient(
    private val http: SyncClipHttpClient,
    private val reconnectDelay: Duration = 5.seconds,
    private val maxReconnectDelay: Duration = 60.seconds,
) : NotificationStream {

    override fun events(): Flow<NotificationStreamEvent> =
        notificationEventFlow(
            openStream = { onEvent ->
                http.client.sse(
                    urlString = "${http.baseUrl}$STREAM_PATH",
                    request = {
                        // SSE живёт дольше обычного REST-запроса: сервер шлёт
                        // heartbeat каждые 20 с, поэтому request timeout снимаем,
                        // а socket timeout (45 с) остаётся глобальным.
                        timeout {
                            requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
                        }
                    },
                ) {
                    incoming.collect { onEvent(it) }
                }
            },
            reconnectDelay = reconnectDelay,
            maxReconnectDelay = maxReconnectDelay,
            wait = { delay(it) },
        )

    private companion object {
        const val STREAM_PATH = "/v1/notifications/stream"
    }
}

/**
 * Цикл переподключения, отделённый от сети: тест подменяет [openStream] и
 * [wait], поэтому backoff проверяется без embedded-сервера.
 *
 * [attempt] сбрасывается только после первого события: оборванное рукопожатие
 * без событий продолжает удваивать задержку, а не начинает с 5 с каждый раз.
 */
internal fun notificationEventFlow(
    openStream: suspend (onEvent: suspend (ServerSentEvent) -> Unit) -> Unit,
    reconnectDelay: Duration,
    maxReconnectDelay: Duration,
    wait: suspend (Duration) -> Unit,
    onError: (Exception) -> Unit = { error ->
        NetworkLog.write("SSE stream closed: ${error::class.simpleName}: ${error.message}")
    },
): Flow<NotificationStreamEvent> = flow {
    val downstream = this
    var attempt = 0

    while (currentCoroutineContext().isActive) {
        try {
            openStream { event ->
                val parsed = parseNotificationEvent(event) ?: return@openStream
                attempt = 0
                downstream.emit(parsed)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            onError(error)
        }

        if (!currentCoroutineContext().isActive) break

        val next = notificationReconnectDelay(reconnectDelay, maxReconnectDelay, attempt)
        attempt++
        NetworkLog.write("SSE reconnect in ${next.inWholeMilliseconds}ms, attempt=$attempt")
        wait(next)
    }
}

private const val NOTIFICATION_EVENT = "notification"

private val notificationJson: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
}

/**
 * Достаёт полезную нагрузку из SSE-события. События других типов и битый JSON
 * отбрасываются: один плохой кадр не должен рвать весь поток.
 */
internal fun parseNotificationEvent(event: ServerSentEvent): NotificationStreamEvent? {
    if (event.event != NOTIFICATION_EVENT) return null
    val payload = event.data ?: return null
    return parseNotification(payload)
}

internal fun parseNotification(data: String): NotificationStreamEvent? =
    runCatching { notificationJson.decodeFromString<NotificationStreamEvent>(data) }
        .onFailure { error ->
            NetworkLog.write("SSE notification parse failed: ${error::class.simpleName}")
        }
        .getOrNull()

/**
 * Задержка перед переподключением: старт с [initial], удвоение до [max].
 * Вынесена отдельно как чистый контракт для тестов.
 */
internal fun notificationReconnectDelay(
    initial: Duration,
    max: Duration,
    attempt: Int,
): Duration {
    var current = initial.coerceAtMost(max)
    repeat(attempt.coerceAtLeast(0).coerceAtMost(MAX_BACKOFF_STEPS)) {
        if (current >= max) return max
        current = (current * 2).coerceAtMost(max)
    }
    return current
}

/** Больше 32 удвоений бессмысленны: [max] достигается гораздо раньше. */
private const val MAX_BACKOFF_STEPS = 32
