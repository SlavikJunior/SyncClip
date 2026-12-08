package io.github.slavikjunior.syncclip.shared.network

/** Android использует OkHttp, который не умеет maxFrameSize. */
internal actual val supportsWebSocketFrameLimit: Boolean = false
