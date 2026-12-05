package io.github.slavikjunior.syncclip.server.app.logging

import io.github.slavikjunior.syncclip.server.contracts.ApiPaths
import io.github.slavikjunior.syncclip.server.contracts.AuthProviderNames
import io.github.slavikjunior.syncclip.server.contracts.dto.log.ClientLogBatch
import io.github.slavikjunior.syncclip.server.contracts.dto.log.ClientLogEntry
import io.github.slavikjunior.syncclip.server.contracts.error.UnauthorizedException
import io.github.slavikjunior.syncclip.server.contracts.error.ValidationException
import io.github.slavikjunior.syncclip.server.core.auth.DeviceAuthenticator
import io.github.slavikjunior.syncclip.server.core.security.ApiRateLimiter
import io.github.slavikjunior.syncclip.server.core.security.JwtClaims
import io.github.slavikjunior.syncclip.server.core.security.RateLimitScope
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.principal
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import org.slf4j.LoggerFactory
import org.slf4j.MDC

/**
 * Приём диагностики клиента.
 *
 * Строки не пишутся в БД: единственный потребитель — stdout-лог, который
 * Promtail забирает в Loki, откуда их читает Grafana. Один HTTP-батч
 * превращается в N JSON-строк logger'а `client.logs`, поэтому фильтры
 * Grafana работают по MDC-полям, а не по разбору вложенного JSON.
 */
fun Route.clientLogRoutes(
    deviceAuthenticator: DeviceAuthenticator,
    rateLimiter: ApiRateLimiter,
) {
    authenticate(AuthProviderNames.JWT) {
        post(ApiPaths.CLIENT_LOGS) {
            val context = call.requireContext(deviceAuthenticator)
            rateLimiter.check(RateLimitScope.DEFAULT, "client-logs:${context.deviceId}")
            val batch = call.receive<ClientLogBatch>()
            validate(batch)
            val sessionId = batch.sessionId?.trim()?.take(MAX_SESSION_ID)
            val logger = LoggerFactory.getLogger("client.logs")
            try {
                MDC.put("clientDeviceId", context.deviceId)
                MDC.put("clientDeviceName", sanitize(context.deviceName))
                MDC.put("clientDeviceType", context.deviceType.wire)
                sessionId?.takeIf { it.isNotEmpty() }?.let { MDC.put("clientSessionId", it) }
                batch.entries.forEach { entry ->
                    MDC.put("clientLevel", entry.level)
                    MDC.put("clientSection", sanitize(entry.section))
                    MDC.put("clientTsMillis", entry.timestampMillis.toString())
                    logger.info(sanitizeMessage(entry.message))
                }
            } finally {
                MDC.clear()
            }
            // 202: батч принят и уже отдан логгеру; ретрай не нужен.
            call.respond(HttpStatusCode.Accepted)
        }
    }
}

private fun validate(batch: ClientLogBatch) {
    val error = batchError(batch) ?: return
    throw ValidationException(error.first, error.second)
}

/** Одна ошибка на батч: контракт отвечает 400 одинаково, детали — в field/reason. */
private fun batchError(batch: ClientLogBatch): Pair<String, String>? {
    val sessionId = batch.sessionId
    val entryError = batch.entries.firstNotNullOfOrNull(::entryError)
    val total = batch.entries.sumOf { it.message.length }
    return when {
        batch.entries.isEmpty() -> {
            "entries" to "empty"
        }

        batch.entries.size > MAX_ENTRIES -> {
            "entries" to "too_many"
        }

        sessionId != null && sessionId.length > MAX_SESSION_ID -> {
            "sessionId" to "too_long"
        }

        entryError != null -> {
            entryError
        }

        total > MAX_TOTAL_CHARS -> {
            "entries" to "too_large"
        }

        else -> {
            null
        }
    }
}

private fun entryError(entry: ClientLogEntry): Pair<String, String>? =
    when {
        entry.timestampMillis <= 0 -> {
            "entries.timestampMillis" to "invalid"
        }

        entry.level !in ALLOWED_LEVELS -> {
            "entries.level" to "invalid"
        }

        entry.section.isBlank() || entry.section.length > MAX_SECTION -> {
            "entries.section" to "invalid_length"
        }

        entry.message.isBlank() || entry.message.length > MAX_MESSAGE -> {
            "entries.message" to "invalid_length"
        }

        else -> {
            null
        }
    }

/**
 * Клиент уже редактирует значения, но защита не должна зависеть от версии
 * клиента: секреты могут попасть в текст через URL/ошибку библиотеки.
 */
internal fun sanitizeMessage(message: String): String {
    val assignments =
        SECRET_ASSIGNMENT.replace(message) { match ->
            "${match.groupValues[1]}${match.groupValues[2]}***"
        }
    return BEARER.replace(assignments, "$1***").take(MAX_MESSAGE)
}

private fun sanitize(value: String): String = value.replace(Regex("[\\r\\n\\t]"), " ").take(MAX_SECTION)

private suspend fun ApplicationCall.requireContext(authenticator: DeviceAuthenticator) =
    JwtClaims
        .fromPayload(
            principal<JWTPrincipal>()?.payload ?: throw UnauthorizedException(),
        ).let { claims ->
            authenticator.authenticate(
                userId = claims.subject,
                deviceId = claims.deviceId,
                tokenVersion = claims.tokenVersion,
            )
        }

private val ALLOWED_LEVELS = setOf("VERBOSE", "DEBUG", "INFO", "WARN", "ERROR")
private val SECRET_ASSIGNMENT =
    Regex(
        "(?i)(password|passwd|secret|token|authorization|encryptedPayload|encryptedCanary|" +
            "refreshToken|accessToken|inviteToken)([=:]\\s*)(\\S+)",
    )
private val BEARER = Regex("(?i)(bearer\\s+)\\S+")

private const val MAX_ENTRIES = 200
private const val MAX_SESSION_ID = 128
private const val MAX_SECTION = 64
private const val MAX_MESSAGE = 2_048
private const val MAX_TOTAL_CHARS = 200_000
