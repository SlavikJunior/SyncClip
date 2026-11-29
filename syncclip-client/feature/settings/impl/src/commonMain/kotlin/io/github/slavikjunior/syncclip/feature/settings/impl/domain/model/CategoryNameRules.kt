package io.github.slavikjunior.syncclip.feature.settings.impl.domain.model

/** Правила имени категории (US-023). */
internal object CategoryNameRules {

    const val MIN_LENGTH: Int = 1
    const val MAX_LENGTH: Int = 30

    fun normalize(raw: String): String = raw.trim()

    fun isValid(name: String): Boolean =
        name.length in MIN_LENGTH..MAX_LENGTH && name.none { it == '\n' || it == '\t' }
}
