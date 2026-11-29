package io.github.slavikjunior.syncclip.feature.settings.impl.data.remote

/** Гостевой доступ (US-025): создание приглашения на основном устройстве. */
internal interface GuestApi {

    suspend fun createInvite(): Result<GuestInviteDto>
}
