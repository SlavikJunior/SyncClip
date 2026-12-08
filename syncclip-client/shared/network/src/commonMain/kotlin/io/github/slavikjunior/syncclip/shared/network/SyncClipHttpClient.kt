package io.github.slavikjunior.syncclip.shared.network

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpSend
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.plugins.logging.Logger
import io.ktor.client.plugins.logging.Logging
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.plugins.plugin
import io.ktor.client.plugins.sse.SSE
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.client.request.header
import io.ktor.client.request.url
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.util.AttributeKey
import kotlinx.serialization.json.Json
import kotlin.time.TimeSource

/**
 * Ручное управление рукопожатием: WS переподключает `SyncTransport`, а тело
 * upgrade-запроса не переотправляемо, поэтому авто-refresh его не трогает.
 */
internal val NO_AUTO_REFRESH: AttributeKey<Boolean> = AttributeKey("syncclip.no-auto-refresh")

/**
 * Общий Ktor-клиент. Движок подключается в platform-наборах `shared:network`
 * (OkHttp / CIO / Darwin), а вызывающий код передаёт только настройки.
 *
 * `401` обрабатывается один раз: [tokenRefresher] обновляет пару, запрос
 * повторяется с новым заголовком. Если refresh отвергнут — [onSessionExpired]
 * завершает сессию; при сетевой ошибке ответ `401` уходит вызывающему.
 */
public class SyncClipHttpClient(
    baseUrl: String,
    private val tokenProvider: () -> String?,
    private val tokenRefresher: TokenRefresher? = null,
    private val onSessionExpired: (suspend () -> Unit)? = null,
    engine: HttpClientEngine? = null,
    private val languageTagProvider: () -> String? = ::preferredLanguageTag,
) {
    public val baseUrl: String = baseUrl.trimEnd('/')

    public val client: HttpClient = if (engine == null) {
        HttpClient { configure() }
    } else {
        // Явный движок нужен тестам (MockEngine); в приложении — платформенный.
        HttpClient(engine) { configure() }
    }

    init {
        // Тайминги и исход каждого HTTP-вызова: без них в логах видно «запрос
        // был», но не видно «сколько ждали» и «чем закончилось».
        client.plugin(HttpSend).intercept { request ->
            val path = request.url.build().encodedPath
            val method = request.method.value
            val started = TimeSource.Monotonic.markNow()
            NetworkLog.write("-> $method $path")
            try {
                val call = execute(request)
                NetworkLog.write(
                    "<- $method $path ${call.response.status.value} ${started.elapsedNow().inWholeMilliseconds}ms",
                )
                call
            } catch (error: Throwable) {
                NetworkLog.write(
                    "!! $method $path ${error::class.simpleName}: ${error.message} " +
                        "${started.elapsedNow().inWholeMilliseconds}ms",
                )
                throw error
            }
        }
        tokenRefresher?.let { refresher ->
            client.plugin(HttpSend).intercept { request ->
                val call = execute(request)

                // Обновляем только истёкший access, а не сам refresh и не
                // запросы без авторизации.
                if (call.response.status != HttpStatusCode.Unauthorized) return@intercept call
                if (request.url.build().encodedPath.endsWith(REFRESH_PATH)) return@intercept call
                if (request.attributes.getOrNull(NO_AUTO_REFRESH) == true) return@intercept call

                val staleToken = request.headers[HttpHeaders.Authorization]
                    ?.removePrefix(AUTHORIZATION_PREFIX)
                    ?.trim()

                when (refresher.refresh(staleToken)) {
                    TokenRefreshOutcome.REFRESHED -> {
                        request.headers.remove(HttpHeaders.Authorization)
                        tokenProvider()
                            ?.takeIf { it.isNotBlank() }
                            ?.let { token ->
                                request.headers.append(
                                    HttpHeaders.Authorization,
                                    "$AUTHORIZATION_PREFIX$token",
                                )
                            }
                        // Повтор ровно один: если и он 401, ошибка уходит наверх.
                        execute(request)
                    }

                    TokenRefreshOutcome.REJECTED -> {
                        onSessionExpired?.invoke()
                        call
                    }

                    TokenRefreshOutcome.UNAVAILABLE -> call
                }
            }
        }
    }

    private fun HttpClientConfig<*>.configure() {
        install(ContentNegotiation) {
            json(
                Json {
                    ignoreUnknownKeys = true
                    explicitNulls = false
                },
                contentType = ContentType.Application.Json,
            )
        }
        // Без таймаутов полуоткрытый TCP (потерянный Wi-Fi, NAT-таймаут)
        // оставляет запрос висеть навсегда: пользователь видит вечный спиннер,
        // а WebSocket не узнаёт, что соединение мертво.
        install(HttpTimeout) {
            requestTimeoutMillis = REQUEST_TIMEOUT_MILLIS
            connectTimeoutMillis = CONNECT_TIMEOUT_MILLIS
            socketTimeoutMillis = SOCKET_TIMEOUT_MILLIS
        }
        install(WebSockets) {
            // Сервер не должен присылать кадры больше полезной нагрузки паспорта
            // (512 КиБ + base64 + JSON). Без лимита скомпрометированный relay
            // или прокси может прислать кадр в сотни мегабайт, и клиент упадёт
            // по OOM до того, как применит проверку размера после расшифровки.
            // OkHttp таких движков не умеет и падает на одном только
            // объявлении лимита — там полагаемся на проверку после расшифровки.
            if (supportsWebSocketFrameLimit) {
                maxFrameSize = MAX_FRAME_BYTES
            }
            // Ping заставляет мёртвое соединение «отвалиться» по таймауту:
            // без него переподключение в `SyncTransport` не запускается.
            pingIntervalMillis = WS_PING_INTERVAL_MILLIS
        }
        install(SSE)
        install(Logging) {
            // Только метод/URL/статус: тела запросов не логируются (SEC-06).
            logger = object : Logger {
                override fun log(message: String) {
                    NetworkLog.write(message)
                }
            }
            level = LogLevel.INFO
        }
        defaultRequest {
            url(baseUrl)
            // FR-8.3: сервер локализует ошибки по языку интерфейса.
            languageTagProvider()
                ?.takeIf { it.isNotBlank() }
                ?.let { tag -> header(HttpHeaders.AcceptLanguage, tag) }
            tokenProvider()
                ?.takeIf { it.isNotBlank() }
                ?.let { token -> header("Authorization", "Bearer $token") }
        }
    }

    /**
     * Открывает WebSocket к API.
     *
     * Токен ставится заголовком явно: сервер разрешает query-токен только при
     * `WS_ALLOW_QUERY_TOKEN=true`, а заголовок работает всегда и не попадает
     * в логи прокси.
     */
    public suspend fun openWebSocket(
        path: String,
        extraHeaders: Map<String, String> = emptyMap(),
    ): DefaultClientWebSocketSession {
        val url = webSocketUrl(path)
        return client.webSocketSession {
            attributes.put(NO_AUTO_REFRESH, true)
            url(url)
            tokenProvider()
                ?.takeIf { it.isNotBlank() }
                ?.let { token -> header(HttpHeaders.Authorization, "Bearer $token") }
            // Язык фиксируется на handshake: сервер запоминает его для WS-ошибок.
            languageTagProvider()
                ?.takeIf { it.isNotBlank() }
                ?.let { tag -> header(HttpHeaders.AcceptLanguage, tag) }
            extraHeaders.forEach { (name, value) -> header(name, value) }
        }
    }

    /** `http(s)` → `ws(s)`: тот же хост, другая схема. */
    public fun webSocketUrl(path: String): String {
        val scheme = when {
            baseUrl.startsWith("https://") -> "wss://"
            else -> "ws://"
        }
        val host = baseUrl.substringAfter("://")
        val normalizedPath = if (path.startsWith('/')) path else "/$path"
        return scheme + host + normalizedPath
    }

    public fun close() = client.close()

    private companion object {
        const val REFRESH_PATH = "/auth/refresh"
        const val AUTHORIZATION_PREFIX = "Bearer "

        /**
         * Тот же лимит, что у LAN-кадров: 512 КиБ нагрузки + base64 + JSON.
         * Держится в двух местах осознанно — модули не зависят друг от друга.
         */
        const val MAX_FRAME_BYTES = 1024L * 1024L

        /** Обычный REST-вызов: паспорт требует ответ за секунды, не минуты. */
        const val REQUEST_TIMEOUT_MILLIS = 20_000L

        /** Установка соединения: мобильная сеть после пробуждения может думать. */
        const val CONNECT_TIMEOUT_MILLIS = 10_000L

        /**
         * Тишина в сокете дольше — соединение считается мёртвым.
         *
         * Значение обязано быть больше серверного ping-периода (30 с): иначе
         * простаивающий WebSocket умирает по таймауту раньше, чем сервер
         * пришлёт свой ping, и транспорт переподключается каждые 20 секунд.
         */
        const val SOCKET_TIMEOUT_MILLIS = 45_000L

        /** Ping WebSocket: быстрее серверного простоя, медленнее UI-таймаута. */
        const val WS_PING_INTERVAL_MILLIS = 20_000L
    }
}
