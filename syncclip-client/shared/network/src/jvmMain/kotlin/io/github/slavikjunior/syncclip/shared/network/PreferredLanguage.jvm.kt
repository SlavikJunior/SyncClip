package io.github.slavikjunior.syncclip.shared.network

import java.util.Locale

internal actual fun preferredLanguageTag(): String? =
    Locale.getDefault().language.takeIf { it.isNotBlank() }
