package io.github.slavikjunior.syncclip.shared.network

/**
 * Умеет ли движок Ktor ограничивать размер входящего WS-кадра.
 *
 * OkHttp (Android) не реализует `maxFrameSize`: сеттер бросает
 * `WebSocketException` ещё до обмена кадрами, и транспорт не подключается
 * вовсе. На таком движке лимит не выставляем — размер полезной нагрузки всё
 * равно проверяется после расшифровки (`ClipboardLimits.MAX_TEXT_BYTES`).
 */
internal expect val supportsWebSocketFrameLimit: Boolean
