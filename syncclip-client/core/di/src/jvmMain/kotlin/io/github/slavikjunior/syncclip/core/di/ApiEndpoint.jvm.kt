package io.github.slavikjunior.syncclip.core.di

/**
 * Desktop по умолчанию ходит на развёрнутый сервер; `SYNCCLIP_API_BASE_URL`
 * переопределяет адрес без пересборки (локальная разработка, второй инстанс
 * сервера на свободном порту).
 */
private const val DEFAULT_API_BASE_URL = "https://51-38-100-102.sslip.io"

internal actual fun defaultApiBaseUrl(): String =
    System.getenv("SYNCCLIP_API_BASE_URL")?.trim()?.takeIf { it.isNotEmpty() }
        ?: DEFAULT_API_BASE_URL
