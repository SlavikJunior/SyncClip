package io.github.slavikjunior.syncclip.server.core.push

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map

/**
 * In-memory fan-out уведомлений по пользователю для SSE (S1).
 *
 * Событие публикуется независимо от FCM-токенов: Desktop без push-канала
 * получает его через `/v1/notifications/stream`. Буфер ограничен — медленный
 * клиент теряет старые события, но не блокирует producer (security-события
 * дублируются лентой `/notifications/unread`).
 */
class NotificationHub {
    private val events =
        MutableSharedFlow<Pair<String, PushMessage>>(
            extraBufferCapacity = 64,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )

    fun publish(
        userId: String,
        message: PushMessage,
    ) {
        events.tryEmit(userId to message)
    }

    fun stream(userId: String): Flow<PushMessage> = events.filter { it.first == userId }.map { it.second }
}
