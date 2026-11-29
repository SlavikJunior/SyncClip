package io.github.slavikjunior.syncclip.feature.settings.impl.data.repository

import io.github.slavikjunior.syncclip.feature.settings.impl.data.remote.GuestApi
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.GuestInvite
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.repository.GuestInviteRepository
import kotlin.time.Clock
import kotlin.time.Instant

/** TTL приглашения на сервере — 10 минут (CG-02). */
private const val GUEST_INVITE_TTL_MILLIS = 10 * 60_000L

internal class RoomGuestInviteRepository(
    private val api: GuestApi,
    private val nowMillis: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) : GuestInviteRepository {

    override suspend fun createInvite(): GuestInvite? {
        val dto = api.createInvite().getOrNull() ?: return null
        val expires = runCatching { Instant.parse(dto.expiresAt).toEpochMilliseconds() }
            .getOrDefault(nowMillis() + GUEST_INVITE_TTL_MILLIS)
        return GuestInvite(
            inviteToken = dto.inviteToken,
            shareUri = dto.shareUri,
            expiresAtMillis = expires,
        )
    }
}
