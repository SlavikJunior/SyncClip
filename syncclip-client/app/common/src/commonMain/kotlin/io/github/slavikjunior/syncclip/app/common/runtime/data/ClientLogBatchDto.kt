package io.github.slavikjunior.syncclip.app.common.runtime.data

import kotlinx.serialization.Serializable

@Serializable
internal data class ClientLogBatchDto(
    val sessionId: String? = null,
    val entries: List<ClientLogEntryDto>,
)
