package io.github.slavikjunior.syncclip.app.common.runtime

import io.github.slavikjunior.syncclip.app.common.runtime.data.ClientLogBatchDto
import io.github.slavikjunior.syncclip.app.common.runtime.data.ClientLogEntryDto
import io.github.slavikjunior.syncclip.core.datastore.SessionStore
import io.github.slavikjunior.syncclip.core.platform.LogLevel
import io.github.slavikjunior.syncclip.core.platform.LogSink
import io.github.slavikjunior.syncclip.shared.network.SyncClipHttpClient
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlin.concurrent.Volatile
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.time.Clock

/**
 * Отправка диагностики на сервер для просмотра в Grafana.
 *
 * Это [LogSink], а не отдельный перехватчик: всё, что уже пишется в AppLog,
 * автоматически попадает и в файл, и на сервер. Очередь неблокирующая —
 * `AppLog.log()` не должен ждать сеть; при переполнении теряются самые старые
 * строки, а не свежие.
 *
 * Во время HTTP-запроса собственные логи Ktor (`section=Http`) не ставятся в
 * очередь: иначе каждая отправка порождала бы новую отправку.
 */
internal class ClientLogUploader(
    private val sender: ClientLogSender,
    private val session: SessionStore,
    private val nowMillis: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) : LogSink {

    private val queue = Channel<ClientLogEntryDto>(
        capacity = MAX_QUEUE,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    private val sessionId = "run-${nowMillis()}-${Random.nextInt(100_000, 999_999)}"

    @Volatile
    private var running = false

    @Volatile
    private var uploading = false

    @Volatile
    private var job: Job? = null

    override fun write(level: LogLevel, section: String, message: String) {
        if (!running) return
        if (uploading && section == "Http") return
        queue.trySend(
            ClientLogEntryDto(
                timestampMillis = nowMillis(),
                level = level.name,
                section = section,
                message = message,
            ),
        )
    }

    /** Идемпотентно запускает фоновый воркер в переданной области жизни. */
    public fun start(scope: CoroutineScope) {
        if (job?.isActive == true) return
        running = true
        job = scope.launch { runLoop() }
    }

    public fun stop() {
        running = false
        job?.cancel()
        job = null
        while (queue.tryReceive().isSuccess) {
            // Хвост очереди после выключения не нужен.
        }
    }

    private suspend fun runLoop() {
        var pending: List<ClientLogEntryDto>? = null
        while (running) {
            val batch = pending ?: buildBatch()
            pending = null
            if (session.accessToken() == null) {
                // Пользователь ещё не вошёл: не теряем батч, но и не долбим 401.
                pending = batch
                delay(RETRY_DELAY_MS)
                continue
            }
            val uploaded = upload(batch)
            if (!uploaded) {
                pending = batch
                delay(RETRY_DELAY_MS)
            }
        }
    }

    private suspend fun buildBatch(): List<ClientLogEntryDto> {
        val first = queue.receive()
        // Короткая пауза собирает пачку соседних действий в один запрос.
        delay(GATHER_DELAY_MS)
        val rest = buildList {
            while (size < MAX_BATCH - 1) {
                val next = queue.tryReceive().getOrNull() ?: break
                add(next)
            }
        }
        return listOf(first) + rest
    }

    private suspend fun upload(batch: List<ClientLogEntryDto>): Boolean {
        uploading = true
        return try {
            sender.send(ClientLogBatchDto(sessionId = sessionId, entries = batch))
        } finally {
            uploading = false
        }
    }

    private companion object {
        const val MAX_QUEUE = 4_096
        const val MAX_BATCH = 200
        // Не чаще раза в секунду: серверный лимит для диагностики — 100
        // запросов в минуту на устройство.
        const val GATHER_DELAY_MS = 1_000L
        const val RETRY_DELAY_MS = 5_000L
    }
}

/** Транспорт батча: вынесен, чтобы тесты не зависели от Ktor и планировщика. */
internal fun interface ClientLogSender {
    suspend fun send(batch: ClientLogBatchDto): Boolean
}

/** Боевой транспорт: авторизацию и base URL подставляет общий SyncClipHttpClient. */
internal class HttpLogSender(private val http: SyncClipHttpClient) : ClientLogSender {
    override suspend fun send(batch: ClientLogBatchDto): Boolean = try {
        val response = http.client.post("/v1/client-logs") {
            contentType(ContentType.Application.Json)
            setBody(batch)
        }
        response.status == HttpStatusCode.Accepted || response.status == HttpStatusCode.NoContent
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Throwable) {
        // Ошибку отправки не логируем: это замкнуло бы цикл. Следующий
        // успешный батч покажет разрыв по timestamp.
        false
    }
}
