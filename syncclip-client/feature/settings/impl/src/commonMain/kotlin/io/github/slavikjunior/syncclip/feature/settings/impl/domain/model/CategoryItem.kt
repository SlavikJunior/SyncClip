package io.github.slavikjunior.syncclip.feature.settings.impl.domain.model

/** Категория истории в настройках (US-023). */
internal data class CategoryItem(
    val id: String,
    val name: String,
    /** ARGB без зависимости от Compose. */
    val color: Long,
    val isPreset: Boolean,
)

/** Приглашение гостя (US-025): то, что показывает QR-диалог. */
internal data class GuestInvite(
    val inviteToken: String,
    val shareUri: String,
    /** Момент истечения приглашения, epoch millis. */
    val expiresAtMillis: Long,
)
