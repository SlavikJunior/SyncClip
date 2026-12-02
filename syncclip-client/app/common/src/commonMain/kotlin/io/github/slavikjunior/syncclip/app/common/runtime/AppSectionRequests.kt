package io.github.slavikjunior.syncclip.app.common.runtime

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Запросы от платформенных точек входа к UI.
 *
 * Трей и глобальный хоткей должны открыть историю, но не знают о Compose-навигации.
 *
 * Replay = 0 намеренно: запрос — это команда «покажи историю сейчас», а не
 * состояние. С replay = 1 каждая новая композиция каркаса (разблокировка,
 * смена сессии, поворот) получала бы старый запрос заново и сбрасывала
 * пользователя на корень истории, даже если он сидел в настройках.
 * Композиция каркаса живёт всё время работы приложения — в том числе когда
 * окно скрыто в трей, — поэтому эмиссия не теряется.
 */
public class AppSectionRequests {

    private val requests = MutableSharedFlow<Unit>(
        replay = 0,
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    public val history: SharedFlow<Unit> = requests.asSharedFlow()

    public fun openHistory() {
        requests.tryEmit(Unit)
    }
}
