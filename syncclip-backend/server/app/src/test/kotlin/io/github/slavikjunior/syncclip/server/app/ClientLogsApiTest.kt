package io.github.slavikjunior.syncclip.server.app

import io.github.slavikjunior.syncclip.server.app.logging.sanitizeMessage
import io.github.slavikjunior.syncclip.server.app.plugins.ServerJson
import io.github.slavikjunior.syncclip.server.contracts.dto.log.ClientLogBatch
import io.github.slavikjunior.syncclip.server.contracts.dto.log.ClientLogEntry
import io.github.slavikjunior.syncclip.server.core.database.DatabaseFactory
import io.ktor.client.HttpClient
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Приём клиентской диагностики: контракт, авторизация и редакция секретов. */
class ClientLogsApiTest {
    private lateinit var database: DatabaseFactory

    @BeforeEach
    fun setUp() {
        IntegrationSupport.assumeDatabase()
        database = IntegrationSupport.database()
        IntegrationSupport.truncate(database)
    }

    @AfterEach
    fun tearDown() {
        if (::database.isInitialized) database.close()
    }

    private fun ApplicationTestBuilder.jsonClient(): HttpClient =
        createClient {
            install(ContentNegotiation) { json(ServerJson) }
        }

    @Test
    fun `batch is accepted only with a valid access token`() =
        testApplication {
            application { module(IntegrationSupport.config(), database) }
            val client = jsonClient()
            val tokens = client.register(IntegrationSupport.registerRequest()).authTokens()
            val batch =
                ClientLogBatch(
                    sessionId = "session-1",
                    entries =
                        listOf(
                            ClientLogEntry(1_700_000_000_000, "INFO", "History", "intent type=Load"),
                            ClientLogEntry(1_700_000_000_001, "DEBUG", "Http", "GET /v1/history"),
                        ),
                )

            val unauthorized =
                client.post("/v1/client-logs") {
                    contentType(ContentType.Application.Json)
                    setBody(batch)
                }
            assertEquals(HttpStatusCode.Unauthorized, unauthorized.status)

            val accepted =
                client.post("/v1/client-logs") {
                    contentType(ContentType.Application.Json)
                    header(HttpHeaders.Authorization, "Bearer ${tokens.accessToken}")
                    setBody(batch)
                }
            assertEquals(HttpStatusCode.Accepted, accepted.status)
        }

    @Test
    fun `too many entries are rejected`() =
        testApplication {
            application { module(IntegrationSupport.config(), database) }
            val client = jsonClient()
            val tokens = client.register(IntegrationSupport.registerRequest()).authTokens()
            val batch =
                ClientLogBatch(
                    entries =
                        (0..200).map {
                            ClientLogEntry(1_700_000_000_000 + it, "INFO", "History", "entry-$it")
                        },
                )
            val response =
                client.post("/v1/client-logs") {
                    contentType(ContentType.Application.Json)
                    header(HttpHeaders.Authorization, "Bearer ${tokens.accessToken}")
                    setBody(batch)
                }
            assertEquals(HttpStatusCode.BadRequest, response.status)
        }

    @Test
    fun `secret assignments and bearer tokens are redacted`() {
        val sanitized =
            sanitizeMessage(
                "password=hunter2 Authorization: Bearer abc.def token=refresh-123 encryptedPayload=xyz",
            )
        assertFalse(sanitized.contains("hunter2"), sanitized)
        assertFalse(sanitized.contains("abc.def"), sanitized)
        assertFalse(sanitized.contains("refresh-123"), sanitized)
        assertFalse(sanitized.contains("xyz"), sanitized)
        assertTrue(sanitized.contains("***"), sanitized)
    }
}
