package io.github.slavikjunior.syncclip.server.feature.notifications.api

import io.github.slavikjunior.syncclip.server.contracts.ApiPaths
import io.github.slavikjunior.syncclip.server.contracts.AuthProviderNames
import io.github.slavikjunior.syncclip.server.contracts.dto.auth.SuccessDto
import io.github.slavikjunior.syncclip.server.contracts.dto.fcm.FcmRegisterRequest
import io.github.slavikjunior.syncclip.server.contracts.dto.notification.NotificationStreamEvent
import io.github.slavikjunior.syncclip.server.contracts.error.ErrorCode
import io.github.slavikjunior.syncclip.server.contracts.error.ForbiddenException
import io.github.slavikjunior.syncclip.server.contracts.error.UnauthorizedException
import io.github.slavikjunior.syncclip.server.contracts.model.AuthContext
import io.github.slavikjunior.syncclip.server.core.auth.DeviceAuthenticator
import io.github.slavikjunior.syncclip.server.core.push.NotificationHub
import io.github.slavikjunior.syncclip.server.core.security.ApiRateLimiter
import io.github.slavikjunior.syncclip.server.core.security.JwtClaims
import io.github.slavikjunior.syncclip.server.core.security.RateLimitScope
import io.github.slavikjunior.syncclip.server.feature.notifications.domain.FcmRegistrationService
import io.github.slavikjunior.syncclip.server.feature.notifications.domain.UnreadFeedService
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.createRouteScopedPlugin
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.principal
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.sse.heartbeat
import io.ktor.server.sse.sse
import io.ktor.sse.ServerSentEvent
import io.ktor.util.AttributeKey
import kotlinx.serialization.json.Json
import kotlin.time.Duration.Companion.seconds

private val notificationStreamContextKey = AttributeKey<AuthContext>("NotificationStreamContext")

/**
 * Гость не читает security-ленту и не подписывается на SSE (SEC-02).
 * Проверка вынесена из SSE-хендлера: к моменту его вызова статус 200 уже
 * закоммичен, поэтому 403 должен бросаться раньше (route-scoped `onCall`).
 */
internal fun ensureNotificationStreamAccess(context: AuthContext) {
    if (context.isGuest) throw ForbiddenException(ErrorCode.FORBIDDEN_FOR_GUEST)
}

fun Route.notificationRoutes(
    fcmRegistrationService: FcmRegistrationService,
    unreadFeedService: UnreadFeedService,
    deviceAuthenticator: DeviceAuthenticator,
    rateLimiter: ApiRateLimiter,
    notificationHub: NotificationHub,
    json: Json,
) {
    authenticate(AuthProviderNames.JWT) {
        post(ApiPaths.FCM_REGISTER) {
            val claims = call.claims()
            val context = deviceAuthenticator.authenticate(claims.subject, claims.deviceId, claims.tokenVersion)
            rateLimiter.check(RateLimitScope.DEFAULT, context.userId)
            val request = call.receive<FcmRegisterRequest>()
            fcmRegistrationService.register(context, request.deviceId, request.fcmToken)
            call.respond(SuccessDto())
        }

        get(ApiPaths.NOTIFICATIONS_UNREAD) {
            val claims = call.claims()
            val context = deviceAuthenticator.authenticate(claims.subject, claims.deviceId, claims.tokenVersion)
            rateLimiter.check(RateLimitScope.DEFAULT, context.userId)
            val since = call.request.queryParameters[ApiPaths.SINCE_PARAM]
            val limit = call.request.queryParameters[ApiPaths.LIMIT_PARAM]?.toIntOrNull() ?: 50
            call.respond(unreadFeedService.unread(context, since, limit))
        }

        notificationStreamRoute(notificationHub, json) { call ->
            val claims = call.claims()
            val context =
                deviceAuthenticator.authenticate(claims.subject, claims.deviceId, claims.tokenVersion)
            rateLimiter.check(RateLimitScope.DEFAULT, context.userId)
            context
        }
    }
}

/**
 * SSE-поток вынесен из [notificationRoutes], чтобы route-level тест подменял
 * только резолвер контекста: установка `streamAccess` и порядок «отказ до
 * коммита 200» остаются боевыми.
 */
internal fun Route.notificationStreamRoute(
    notificationHub: NotificationHub,
    json: Json,
    resolveContext: suspend (ApplicationCall) -> AuthContext,
) {
    val streamAccess =
        createRouteScopedPlugin("NotificationStreamAccess") {
            // Проверка обязана идти ПОСЛЕ аутентификации: `onCall` выполняется
            // в фазе Plugins, а JWT-провайдер — в Validators, и `principal`
            // ещё пуст. Из-за этого SSE всегда отвечал 401 `token_invalid`
            // при валидном токене, а клиент уходил в вечный reconnect.
            // `onCallValidators` — фаза для auth/rate-limit проверок, в ней
            // родительские маршруты (`authenticate`) уже отработали.
            onCallValidators { call ->
                val context = resolveContext(call)
                ensureNotificationStreamAccess(context)
                call.attributes.put(notificationStreamContextKey, context)
            }
        }

    sse(ApiPaths.NOTIFICATIONS_STREAM) {
        val context = call.attributes[notificationStreamContextKey]
        // Heartbeat короче клиентского socket timeout 45 с (S3).
        heartbeat { period = 20.seconds }
        notificationHub.stream(context.userId).collect { message ->
            val event =
                NotificationStreamEvent(
                    type = message.data["type"] ?: "unknown",
                    title = message.title,
                    body = message.body,
                    data = message.data,
                )
            send(
                ServerSentEvent(
                    event = "notification",
                    data = json.encodeToString(NotificationStreamEvent.serializer(), event),
                ),
            )
        }
    }.install(streamAccess)
}

private fun ApplicationCall.claims(): JwtClaims =
    JwtClaims.fromPayload(principal<JWTPrincipal>()?.payload ?: throw UnauthorizedException())
