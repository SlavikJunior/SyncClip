package io.github.slavikjunior.syncclip.server.app.plugins

import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.sse.SSE

/** Server-Sent Events для `/v1/notifications/stream` (S1). */
fun Application.configureSse() {
    install(SSE)
}
