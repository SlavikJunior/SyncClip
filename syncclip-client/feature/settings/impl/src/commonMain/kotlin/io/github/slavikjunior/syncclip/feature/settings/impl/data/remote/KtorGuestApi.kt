package io.github.slavikjunior.syncclip.feature.settings.impl.data.remote

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.post

internal class KtorGuestApi(
    private val client: HttpClient,
) : GuestApi {

    override suspend fun createInvite(): Result<GuestInviteDto> = runCatching {
        client.post("v1/auth/guest/invite").body<GuestInviteDto>()
    }
}
