package io.github.slavikjunior.syncclip.app.desktop

import io.github.slavikjunior.syncclip.core.datastore.AppSettingsStore
import io.github.slavikjunior.syncclip.core.datastore.SessionState
import io.github.slavikjunior.syncclip.core.datastore.SessionStore
import io.github.slavikjunior.syncclip.core.platform.AppLog
import io.github.slavikjunior.syncclip.core.platform.FailureLog
import io.github.slavikjunior.syncclip.core.platform.SecurityNotifier
import io.github.slavikjunior.syncclip.shared.network.NotificationStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch

/**
 * Держит SSE-поток уведомлений безопасности при активной сессии.
 *
 * Живёт в app-scope рядом с `SyncRuntime`: `SignedIn` открывает поток,
 * `SignedOut`/`Loading` отменяет его. Ключ `userId to isGuest` не даёт
 * перезапускать поток на refresh access-токена. Повторный [start]
 * ничего не делает — сервис не должен плодить параллельные подписки.
 */
internal class DesktopNotificationService(
    private val sessionStore: SessionStore,
    private val settings: AppSettingsStore,
    private val stream: NotificationStream,
    private val notifier: SecurityNotifier,
    private val policy: DesktopNotificationPolicy = DesktopNotificationPolicy,
) {

    private var job: Job? = null

    fun start(scope: CoroutineScope) {
        if (job?.isActive == true) return

        job = scope.launch {
            AppLog.i(TAG, "start")
            var activeKey: Pair<String, Boolean>? = null
            var streamJob: Job? = null
            sessionStore.state.collect { state ->
                val session = (state as? SessionState.SignedIn)?.session
                val key = session?.let { it.userId to it.isGuest }
                // access-token refresh публикует новый SignedIn с тем же
                // пользователем: поток не перезапускаем.
                if (key == activeKey) return@collect
                activeKey = key
                streamJob?.cancelAndJoin()
                streamJob = null
                if (session == null || session.isGuest) return@collect
                AppLog.i(TAG, "session signed in: subscribing to notification stream")
                streamJob =
                    launch {
                        stream.events().collect { event ->
                            val notifications = runCatching { settings.current() }
                                .onFailure { error ->
                                    FailureLog.report("$TAG.settings", error)
                                }
                                .getOrNull()
                                ?.notifications
                                ?: return@collect

                            val decision = policy.decide(event.type, notifications)
                            if (!decision.show) return@collect

                            notifier.notify(
                                title = event.title,
                                body = event.body,
                                sound = decision.sound,
                                // Вибрация на Desktop не поддерживается.
                                vibrate = false,
                            )
                        }
                    }
            }
        }
    }

    private companion object {
        const val TAG = "DesktopNotifications"
    }
}
