package io.github.slavikjunior.syncclip.feature.settings.impl.data.remote

import kotlinx.serialization.Serializable

/** Ответ `POST /v1/auth/guest/invite` (US-025, CG-02). */
@Serializable
internal data class GuestInviteDto(
    val inviteToken: String,
    val expiresAt: String,
    val shareUri: String,
)
