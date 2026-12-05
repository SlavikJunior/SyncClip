package io.github.slavikjunior.syncclip.server.feature.notifications.api

import io.github.slavikjunior.syncclip.server.contracts.ApiPaths
import io.github.slavikjunior.syncclip.server.contracts.error.ForbiddenException
import io.github.slavikjunior.syncclip.server.contracts.model.AuthContext
import io.github.slavikjunior.syncclip.server.contracts.model.DeviceType
import io.github.slavikjunior.syncclip.server.core.push.NotificationHub
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.install
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.response.respondText
import io.ktor.server.routing.routing
import io.ktor.server.sse.SSE
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Регрессия на реальный `notificationStreamRoute`: отказ гостя обязан
 * случиться в route-scoped `onCall`, до того как `Route.sse` закоммитит
 * 200/text-event-stream. Синтетический роут из `SseForbiddenBeforeStreamTest`
 * эту установку не проверяет.
 */
class NotificationStreamRouteTest {
    @Test
    fun `guest is forbidden before the stream is committed`() =
        testApplication {
            application {
                install(SSE)
                install(StatusPages) {
                    exception<ForbiddenException> { call, _ ->
                        call.respondText(
                            text = """{"error":"forbidden_for_guest","message":"guest"}""",
                            contentType = ContentType.Application.Json,
                            status = HttpStatusCode.Forbidden,
                        )
                    }
                }
                routing {
                    notificationStreamRoute(NotificationHub(), Json { ignoreUnknownKeys = true }) {
                        AuthContext(
                            userId = "guest-1",
                            deviceId = "device-1",
                            deviceName = "Guest",
                            deviceType = DeviceType.GUEST,
                        )
                    }
                }
            }

            val response =
                client.get(ApiPaths.NOTIFICATIONS_STREAM) {
                    header(HttpHeaders.Accept, ContentType.Text.EventStream.toString())
                }
            assertEquals(HttpStatusCode.Forbidden, response.status)
            assertFalse(
                response.headers[HttpHeaders.ContentType].orEmpty().contains("text/event-stream"),
            )
            assertTrue(response.bodyAsText().contains("forbidden_for_guest"))
        }
}
