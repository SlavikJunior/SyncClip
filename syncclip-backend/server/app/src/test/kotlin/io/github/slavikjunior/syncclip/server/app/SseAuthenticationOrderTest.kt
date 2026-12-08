package io.github.slavikjunior.syncclip.server.app

import io.github.slavikjunior.syncclip.server.app.i18n.MessageCatalog
import io.github.slavikjunior.syncclip.server.app.plugins.configureAuthentication
import io.github.slavikjunior.syncclip.server.app.plugins.configureSerialization
import io.github.slavikjunior.syncclip.server.app.plugins.configureSse
import io.github.slavikjunior.syncclip.server.app.plugins.configureStatusPages
import io.github.slavikjunior.syncclip.server.contracts.AuthProviderNames
import io.github.slavikjunior.syncclip.server.contracts.error.UnauthorizedException
import io.github.slavikjunior.syncclip.server.core.security.JwtIssuer
import io.github.slavikjunior.syncclip.server.core.security.JwtVerifier
import io.github.slavikjunior.syncclip.server.core.security.SecureTokens
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.createRouteScopedPlugin
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.principal
import io.ktor.server.routing.routing
import io.ktor.server.sse.sse
import io.ktor.server.testing.testApplication
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/**
 * Регрессия: route-scoped проверка доступа к SSE обязана выполняться ПОСЛЕ
 * JWT-провайдера.
 *
 * `onCall` работает в фазе Plugins, а `authenticate` — в Validators, поэтому
 * `principal` в `onCall` ещё пуст. Боевой `NotificationStreamAccess` из
 * `feature:notifications` был написан на `onCall` и отдавал 401 `token_invalid`
 * на валидном токене: desktop уходил в вечный reconnect.
 *
 * Тест повторяет топологию боевого маршрута (плагин на `onCallValidators`
 * внутри `authenticate`): при откате на `onCall` он падает с 401.
 */
class SseAuthenticationOrderTest {
    @Test
    fun `stream check sees the principal authenticated by the parent route`() =
        testApplication {
            val config = IntegrationSupport.config()
            val verifier = JwtVerifier(config.jwt)
            val issuer = JwtIssuer(config.jwt, SecureTokens())
            val userId = UUID.randomUUID().toString()
            val deviceId = UUID.randomUUID().toString()
            val token =
                issuer.issueAccess(userId, deviceId, tokenVersion = 0).first
            var resolvedSubject: String? = null

            application {
                configureSerialization()
                configureSse()
                configureStatusPages(MessageCatalog())
                configureAuthentication(config, verifier, MessageCatalog())
                routing {
                    authenticate(AuthProviderNames.JWT) {
                        val streamAccess =
                            createRouteScopedPlugin("StreamAccessUnderTest") {
                                // Фаза из боевого маршрута: валидаторы родителя уже
                                // выполнили аутентификацию.
                                onCallValidators { call ->
                                    val principal =
                                        call.principal<JWTPrincipal>()
                                            ?: throw UnauthorizedException()
                                    resolvedSubject = principal.payload.subject
                                }
                            }
                        sse("/v1/notifications/stream") {
                            // Пустой поток: нас интересует только статус рукопожатия.
                        }.install(streamAccess)
                    }
                }
            }

            val response =
                client.get("/v1/notifications/stream") {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    header(HttpHeaders.Accept, "text/event-stream")
                }

            assertEquals(HttpStatusCode.OK, response.status)
            assertNotNull(resolvedSubject)
            assertEquals(userId, resolvedSubject)
        }
}
