package io.github.slavikjunior.syncclip.feature.settings.impl.data.mapper

import io.github.slavikjunior.syncclip.feature.settings.impl.data.remote.DeviceDto
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.DeviceItem
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.DeviceKind
import io.github.slavikjunior.syncclip.shared.model.DeviceIcon

/**
 * [currentDeviceId] обязателен: от `isCurrent` зависит, покажет ли экран
 * «удалить» — без него пользователь мог отозвать собственную сессию (FR-5.4).
 */
internal fun DeviceDto.toDomain(currentDeviceId: String?): DeviceItem = DeviceItem(
    id = id,
    name = name,
    icon = runCatching { DeviceKind.valueOf(icon) }.getOrDefault(DeviceKind.DESKTOP),
    platform = platform,
    isCurrent = id == currentDeviceId,
)

internal fun DeviceKind.toTransport(): String =
    runCatching { DeviceIcon.valueOf(name) }.getOrDefault(DeviceIcon.DESKTOP).name
