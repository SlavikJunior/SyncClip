package io.github.slavikjunior.syncclip.shared.network

import platform.Foundation.NSLocale
import platform.Foundation.preferredLanguages

internal actual fun preferredLanguageTag(): String? =
    (NSLocale.preferredLanguages.firstOrNull() as? String)
        ?.substringBefore('-')
        ?.takeIf { it.isNotBlank() }
