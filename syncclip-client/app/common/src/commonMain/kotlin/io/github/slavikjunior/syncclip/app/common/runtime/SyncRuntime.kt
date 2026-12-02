package io.github.slavikjunior.syncclip.app.common.runtime

import io.github.slavikjunior.syncclip.core.datastore.SessionState
import io.github.slavikjunior.syncclip.core.datastore.SessionStore
import io.github.slavikjunior.syncclip.core.platform.AppLog
import io.github.slavikjunior.syncclip.feature.sync.api.ClipboardCaptureStarter
import io.github.slavikjunior.syncclip.feature.sync.api.LanTransportStarter
import io.github.slavikjunior.syncclip.feature.sync.api.SyncTransportStarter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope

/**
 * Фоновое ядро приложения: захват, LAN и WAN живут вне Compose.
 *
 * На Desktop окно можно скрыть в трей — композиция при этом уничтожается,
 * поэтому конвейер не должен зависеть от неё. `start` идемпотентен: точка входа
 * (Desktop `main`, Android/iOS `SyncClipApp`) вызывает его один раз, повторный
 * вызов ничего не делает, пока корутина жива.
 *
 * Сессия — единственный триггер: при выходе `collectLatest` отменяет все три
 * конвейера, при входе запускает заново.
 *
 * Журнал рантайма: старт/остановка конвейера на каждый переход сессии, падения
 * отдельных конвейеров (иначе видно только «ничего не работает») и heartbeat
 * раз в [HEARTBEAT_INTERVAL_MILLIS] — по нему видно, что процесс жив, сколько
 * LAN-пиров и какая сессия.
 */
public class SyncRuntime(
    private val sessionStore: SessionStore,
    private val capture: ClipboardCaptureStarter,
    private val lan: LanTransportStarter,
    private val transport: SyncTransportStarter,
    private val restartDelayMillis: Long = DEFAULT_RESTART_DELAY_MILLIS,
) {

    private var job: Job? = null

    /**
     * @param scope область жизни процесса. Вызывается только с главного потока,
     *   поэтому гонка двух `start` не создаёт два конвейера.
     */
    public fun start(scope: CoroutineScope) {
        if (job?.isActive == true) {
            AppLog.w("Runtime", "start ignored: already running")
            return
        }
        AppLog.i("Runtime", "start", "scope" to scope.toString())
        job = scope.launch {
            sessionStore.state.collectLatest { state ->
                if (state is SessionState.SignedIn) {
                    AppLog.i(
                        "Runtime",
                        "pipeline start",
                        "userId" to state.session.userId,
                        "deviceId" to state.session.deviceId,
                        "guest" to state.session.isGuest,
                    )
                    // supervisorScope: падение LAN (mDNS занят/нет сети) не должно
                    // останавливать захват и WAN.
                    supervisorScope {
                        launch { supervise("capture") { capture.run() } }
                        launch { supervise("lan") { lan.run() } }
                        launch { supervise("wan") { transport.run() } }
                        launch { heartbeat() }
                    }
                    AppLog.i("Runtime", "pipeline stopped")
                } else {
                    AppLog.i("Runtime", "pipeline idle", "state" to state.kind())
                }
            }
            AppLog.w("Runtime", "session collector finished")
        }
    }

    private fun SessionState.kind(): String = when (this) {
        is SessionState.Loading -> "Loading"
        is SessionState.SignedOut -> "SignedOut"
        is SessionState.SignedIn -> if (session.isGuest) "SignedInGuest" else "SignedIn"
    }

    /**
     * Перезапускает упавший конвейер, пока жива сессия.
     *
     * Без этого одно необработанное исключение (нет места на диске, сбой
     * платформенного API) выключало бы, например, захват буфера до повторного
     * входа в аккаунт — с точки зрения пользователя приложение «умирало».
     *
     * Штатное завершение (`return`) не перезапускается: так `SyncTransport`
     * останавливается после `SESSION_REVOKED`.
     */
    private suspend fun supervise(name: String, block: suspend () -> Unit) {
        var attempt = 0
        while (currentCoroutineContext().isActive) {
            try {
                AppLog.d("Runtime", "supervise:$name start", "attempt" to attempt)
                block()
                AppLog.i("Runtime", "supervise:$name finished normally")
                return
            } catch (cancel: CancellationException) {
                AppLog.d("Runtime", "supervise:$name cancelled")
                throw cancel
            } catch (error: Exception) {
                attempt += 1
                AppLog.e(
                    "Runtime",
                    "supervise:$name crashed, restarting",
                    error,
                    "attempt" to attempt,
                    "restartInMs" to restartDelayMillis,
                )
                delay(restartDelayMillis)
            }
        }
        AppLog.w("Runtime", "supervise:$name stopped: scope not active")
    }

    /** Периодический снимок живого состояния: сессия и число LAN-пиров. */
    private suspend fun heartbeat() {
        while (currentCoroutineContext().isActive) {
            delay(HEARTBEAT_INTERVAL_MILLIS)
            val state = sessionStore.state.value
            AppLog.i(
                "Runtime",
                "heartbeat",
                "session" to state.kind(),
                "lanPeers" to lan.lanPeerCount.value,
            )
        }
    }

    private companion object {
        const val DEFAULT_RESTART_DELAY_MILLIS = 5_000L
        const val HEARTBEAT_INTERVAL_MILLIS = 15_000L
    }
}
