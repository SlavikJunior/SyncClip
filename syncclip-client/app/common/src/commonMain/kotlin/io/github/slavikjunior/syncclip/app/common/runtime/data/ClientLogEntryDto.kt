package io.github.slavikjunior.syncclip.app.common.runtime.data

import kotlinx.serialization.Serializable

@Serializable
internal data class ClientLogEntryDto(
    val timestampMillis: Long,
    val level: String,
    val section: String,
    val message: String,
)
