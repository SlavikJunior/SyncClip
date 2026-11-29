package io.github.slavikjunior.syncclip.feature.auth.impl.data.remote

import kotlinx.serialization.Serializable

/** `POST /v1/auth/guest/exchange` (US-025). */
@Serializable
internal data class GuestExchangeRequestDto(
    val inviteToken: String,
    val deviceId: String,
    val deviceName: String,
    val osType: String,
)

/** Гость получает только access-токен, без refresh (FR-1.6). */
@Serializable
internal data class GuestExchangeDto(
    val userId: String,
    val deviceId: String,
    val accessToken: String,
    val expiresAt: String,
)
