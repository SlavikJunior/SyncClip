package io.github.slavikjunior.syncclip.shared.network

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.get
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * FR-8.3: каждый REST-запрос несёт `Accept-Language`, чтобы сервер вернул
 * сообщение об ошибке на языке интерфейса; пустой код не отправляется.
 */
internal class AcceptLanguageTest {

    @Test
    fun `requests carry the interface language`() = runTest {
        val seen = mutableListOf<String?>()
        val engine = MockEngine { request ->
            seen += request.headers[HttpHeaders.AcceptLanguage]
            respond("", HttpStatusCode.OK)
        }
        val client = SyncClipHttpClient(
            baseUrl = "http://test",
            tokenProvider = { null },
            engine = engine,
            languageTagProvider = { "ru" },
        )

        client.client.get("/v1/devices")

        assertEquals("ru", seen.single())
    }

    @Test
    fun `blank language is not sent`() = runTest {
        val seen = mutableListOf<String?>()
        val engine = MockEngine { request ->
            seen += request.headers[HttpHeaders.AcceptLanguage]
            respond("", HttpStatusCode.OK)
        }
        val client = SyncClipHttpClient(
            baseUrl = "http://test",
            tokenProvider = { null },
            engine = engine,
            languageTagProvider = { " " },
        )

        client.client.get("/v1/devices")

        assertNull(seen.single(), "сервер сам выберет fallback, если языка нет")
    }
}
