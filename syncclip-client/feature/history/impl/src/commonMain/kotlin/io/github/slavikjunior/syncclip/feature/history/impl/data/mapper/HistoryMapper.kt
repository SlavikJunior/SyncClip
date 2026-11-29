package io.github.slavikjunior.syncclip.feature.history.impl.data.mapper

import io.github.slavikjunior.syncclip.core.database.CategoryEntity
import io.github.slavikjunior.syncclip.core.database.ClipboardEventEntity
import io.github.slavikjunior.syncclip.feature.history.impl.domain.model.HistoryCategory
import io.github.slavikjunior.syncclip.feature.history.impl.domain.model.HistoryEntry

internal fun ClipboardEventEntity.toDomain(): HistoryEntry = HistoryEntry(
    id = id,
    text = text,
    timestampMillis = timestampMillis,
    sourceDeviceId = sourceDeviceId,
    isPinned = isPinned,
    isFavorite = isFavorite,
    expiresAtMillis = expiresAtMillis,
)

internal fun HistoryEntry.toEntity(): ClipboardEventEntity = ClipboardEventEntity(
    id = id,
    text = text,
    timestampMillis = timestampMillis,
    sourceDeviceId = sourceDeviceId,
    isPinned = isPinned,
    isFavorite = isFavorite,
    expiresAtMillis = expiresAtMillis,
)

/** US-023: категория для UI-слоя. */
internal fun CategoryEntity.toDomain(): HistoryCategory = HistoryCategory(
    id = id,
    name = name,
    color = color,
)
