package io.github.slavikjunior.syncclip.server.app

import io.github.slavikjunior.syncclip.server.app.i18n.MessageCatalog
import io.github.slavikjunior.syncclip.server.app.plugins.configureSerialization
import io.github.slavikjunior.syncclip.server.app.plugins.configureStatusPages
import io.github.slavikjunior.syncclip.server.contracts.error.UnauthorizedException
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Ошибки должны оставаться JSON при не-JSON `Accept` (SSE). До фикса
 * ContentNegotiation отдавал 406 вместо реального 401/404.
 */
class StatusPagesContentTypeTest {
    @Test
    fun `unauthorized with event stream accept is json`() =
        testApplication {
            application {
                configureSerialization()
                configureStatusPages(MessageCatalog())
                routing {
                    get("/test/unauthorized") { throw UnauthorizedException() }
                }
            }

            val response =
                client.get("/test/unauthorized") {
                    header(HttpHeaders.Accept, "text/event-stream")
                }

            assertEquals(HttpStatusCode.Unauthorized, response.status)
            assertTrue(
                response.headers[HttpHeaders.ContentType].orEmpty().startsWith("application/json"),
            )
            assertTrue(response.bodyAsText().contains("token_invalid"))
        }

    @Test
    fun `not found with event stream accept is json`() =
        testApplication {
            application {
                configureSerialization()
                configureStatusPages(MessageCatalog())
            }

            val response =
                client.get("/test/missing") {
                    header(HttpHeaders.Accept, "text/event-stream")
                }

            assertEquals(HttpStatusCode.NotFound, response.status)
            assertTrue(
                response.headers[HttpHeaders.ContentType].orEmpty().startsWith("application/json"),
            )
            assertTrue(response.bodyAsText().contains("not_found"))
        }
}
