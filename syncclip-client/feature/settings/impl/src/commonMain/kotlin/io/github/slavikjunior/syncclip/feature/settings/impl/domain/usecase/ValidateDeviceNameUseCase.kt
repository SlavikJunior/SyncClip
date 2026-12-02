package io.github.slavikjunior.syncclip.feature.settings.impl.domain.usecase

import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.DeviceNameError

/**
 * Валидация имени по контракту `PATCH /devices/{id}` (US-001).
 *
 * Пробелы по краям обрезаются, а не считаются частью имени: иначе «Phone »
 * и «Phone» — разные устройства, а строка из одних пробелов проходит как
 * валидное имя. Буквы и цифры берутся из Unicode, а не из латиницы: имя
 * «Ноутбук» — нормальное имя устройства, и запрещать кириллицу нельзя.
 */
internal class ValidateDeviceNameUseCase {

    operator fun invoke(name: String): Result<String> {
        val trimmed = name.trim()
        return when {
            trimmed.isEmpty() -> Result.failure(DeviceNameError.Empty)
            trimmed.length > MAX_LENGTH -> Result.failure(DeviceNameError.TooLong)
            !NAME_PATTERN.matches(trimmed) -> Result.failure(DeviceNameError.InvalidFormat)
            else -> Result.success(trimmed)
        }
    }

    private companion object {
        const val MAX_LENGTH = 50

        /**
         * Буквы/цифры любого алфавита, пробел и дефис.
         *
         * Подчёркивание и точка запрещены намеренно: символы ломают читаемость
         * списка устройств, а старые клиенты уже отсеивали их.
         */
        val NAME_PATTERN = Regex("^[\\p{L}\\p{N} -]{1,$MAX_LENGTH}$")
    }
}
