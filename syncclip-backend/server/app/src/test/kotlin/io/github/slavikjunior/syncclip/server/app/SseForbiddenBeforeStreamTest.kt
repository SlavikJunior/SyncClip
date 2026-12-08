package io.github.slavikjunior.syncclip.server.app

import io.github.slavikjunior.syncclip.server.app.i18n.MessageCatalog
import io.github.slavikjunior.syncclip.server.app.plugins.configureSerialization
import io.github.slavikjunior.syncclip.server.app.plugins.configureSse
import io.github.slavikjunior.syncclip.server.app.plugins.configureStatusPages
import io.github.slavikjunior.syncclip.server.contracts.error.ErrorCode
import io.github.slavikjunior.syncclip.server.contracts.error.ForbiddenException
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.createRouteScopedPlugin
import io.ktor.server.routing.routing
import io.ktor.server.sse.sse
import io.ktor.server.testing.testApplication
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Регрессия: отказ в route-scoped `onCall` обязан вернуть 403 до того, как
 * `Route.sse` закоммитит 200/text-event-stream. Иначе гость получает 200 и обрыв.
 */
class SseForbiddenBeforeStreamTest {
    @Test
    fun `forbidden in route plugin returns 403 instead of a committed stream`() =
        testApplication {
            application {
                configureSerialization()
                configureSse()
                configureStatusPages(MessageCatalog())
                routing {
                    val deny =
                        createRouteScopedPlugin("DenySse") {
                            // Боевая фаза: `onCall` (Plugins) выполняется раньше
                            // аутентификации и видит пустой principal.
                            onCallValidators { throw ForbiddenException(ErrorCode.FORBIDDEN_FOR_GUEST) }
                        }
                    sse("/v1/notifications/stream") {
                        // Пустой поток: если onCall не сработает, ответ будет 200 и закроется.
                    }.install(deny)
                }
            }

            val response =
                client.get("/v1/notifications/stream") {
                    header(HttpHeaders.Accept, "text/event-stream")
                }

            assertEquals(HttpStatusCode.Forbidden, response.status)
            assertTrue(response.bodyAsText().contains("forbidden_for_guest"))
        }
}
