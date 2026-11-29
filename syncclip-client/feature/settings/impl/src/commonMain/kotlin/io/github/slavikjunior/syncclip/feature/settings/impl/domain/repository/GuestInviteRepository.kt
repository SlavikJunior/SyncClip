package io.github.slavikjunior.syncclip.feature.settings.impl.domain.repository

import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.GuestInvite

/** Гостевой доступ (US-025): создание приглашения на основном устройстве. */
internal interface GuestInviteRepository {

    /** @return приглашение или `null`, если сервер недоступен/отказал. */
    suspend fun createInvite(): GuestInvite?
}
