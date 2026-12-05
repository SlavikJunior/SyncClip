package io.github.slavikjunior.syncclip.app.desktop

import io.github.slavikjunior.syncclip.core.datastore.AppSettings
import io.github.slavikjunior.syncclip.core.datastore.AppSettingsStore
import io.github.slavikjunior.syncclip.core.datastore.NotificationSettings
import io.github.slavikjunior.syncclip.core.datastore.SessionSnapshot
import io.github.slavikjunior.syncclip.core.datastore.SessionState
import io.github.slavikjunior.syncclip.core.datastore.SessionStore
import io.github.slavikjunior.syncclip.core.platform.LogLevel
import io.github.slavikjunior.syncclip.core.platform.SecurityNotifier
import io.github.slavikjunior.syncclip.shared.network.NotificationStream
import io.github.slavikjunior.syncclip.shared.network.NotificationStreamEvent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Жизненный цикл подписки Desktop-сервиса: кого не подписываем, кого
 * подписываем, когда отменяем и что делаем с настройками.
 */
internal class DesktopNotificationServiceTest {

    @Test
    fun `guest is not subscribed`() = runTest {
        val stream = FakeStream()
        val service = service(FakeSessionStore(signedIn(isGuest = true)), stream = stream)

        service.start(backgroundScope)
        runCurrent()

        assertEquals(0, stream.subscriptions)
    }

    @Test
    fun `signed in non guest receives events`() = runTest {
        val stream = FakeStream()
        val notifier = RecordingNotifier()
        val service = service(FakeSessionStore(signedIn()), stream = stream, notifier = notifier)

        service.start(backgroundScope)
        runCurrent()
        stream.events.emit(NotificationStreamEvent("new_device", "SyncClip", "Новое устройство"))
        runCurrent()

        assertEquals(1, stream.subscriptions)
        assertEquals(1, notifier.calls.size)
        assertEquals("SyncClip", notifier.calls.single().title)
        assertTrue(notifier.calls.single().sound)
    }

    @Test
    fun `signed out stops deliveries`() = runTest {
        val store = FakeSessionStore(signedIn())
        val stream = FakeStream()
        val notifier = RecordingNotifier()
        val service = service(store, stream = stream, notifier = notifier)

        service.start(backgroundScope)
        runCurrent()
        store.mutable.value = SessionState.SignedOut
        advanceUntilIdle()
        stream.events.emit(NotificationStreamEvent("new_device", "SyncClip", "Новое устройство"))
        runCurrent()

        assertEquals(1, stream.subscriptions)
        assertEquals(0, notifier.calls.size)
    }

    @Test
    fun `token refresh does not restart the stream`() = runTest {
        val store = FakeSessionStore(signedIn())
        val stream = FakeStream()
        val service = service(store, stream = stream)

        service.start(backgroundScope)
        runCurrent()
        val session = (store.mutable.value as SessionState.SignedIn).session
        store.mutable.value = SessionState.SignedIn(session.copy(accessToken = "new-access"))
        runCurrent()

        assertEquals(1, stream.subscriptions)
    }

    @Test
    fun `sign out and back in resubscribes`() = runTest {
        val store = FakeSessionStore(signedIn())
        val stream = FakeStream()
        val service = service(store, stream = stream)

        service.start(backgroundScope)
        runCurrent()
        val session = (store.mutable.value as SessionState.SignedIn).session
        store.mutable.value = SessionState.SignedOut
        runCurrent()
        store.mutable.value = SessionState.SignedIn(session)
        runCurrent()

        assertEquals(2, stream.subscriptions)
    }

    @Test
    fun `start is idempotent`() = runTest {
        val stream = FakeStream()
        val service = service(FakeSessionStore(signedIn()), stream = stream)

        service.start(backgroundScope)
        service.start(backgroundScope)
        runCurrent()

        assertEquals(1, stream.subscriptions)
    }

    @Test
    fun `disabled setting suppresses notification`() = runTest {
        val stream = FakeStream()
        val notifier = RecordingNotifier()
        val settings = FakeSettings(
            AppSettings(notifications = NotificationSettings(newDevice = false)),
        )
        val service = service(
            FakeSessionStore(signedIn()),
            settings = settings,
            stream = stream,
            notifier = notifier,
        )

        service.start(backgroundScope)
        runCurrent()
        stream.events.emit(NotificationStreamEvent("new_device", "SyncClip", "Новое устройство"))
        runCurrent()

        assertEquals(0, notifier.calls.size)
    }

    private fun service(
        store: SessionStore,
        settings: AppSettingsStore = FakeSettings(),
        stream: NotificationStream,
        notifier: SecurityNotifier = RecordingNotifier(),
    ): DesktopNotificationService =
        DesktopNotificationService(
            sessionStore = store,
            settings = settings,
            stream = stream,
            notifier = notifier,
        )

    private fun signedIn(isGuest: Boolean = false): SessionState =
        SessionState.SignedIn(
            SessionSnapshot(
                userId = "user-1",
                accessToken = "access",
                refreshToken = "refresh",
                isGuest = isGuest,
                deviceId = "device-1",
            ),
        )
}

private class FakeSessionStore(initial: SessionState) : SessionStore {
    val mutable = MutableStateFlow(initial)
    override val state: StateFlow<SessionState> = mutable

    override suspend fun refresh() = Unit
    override suspend fun save(session: SessionSnapshot) = Unit
    override suspend fun updateTokens(accessToken: String, refreshToken: String) = Unit
    override suspend fun clear() = Unit
    override fun accessToken(): String? = null
}

private class FakeSettings(
    private var settings: AppSettings = AppSettings(),
) : AppSettingsStore {

    override val state: Flow<AppSettings> = flowOf(settings)

    override suspend fun current(): AppSettings = settings
    override suspend fun setTheme(mode: String, preset: String): Boolean = true
    override suspend fun setRandomThemeSeed(seed: Long) = Unit
    override suspend fun setFontScale(scale: Float): Boolean = true
    override suspend fun setNotifications(settings: NotificationSettings) {
        this.settings = this.settings.copy(notifications = settings)
    }

    override suspend fun setAutoClearSensitive(enabled: Boolean) = Unit
    override suspend fun setBiometricLock(enabled: Boolean, timeoutMinutes: Int): Boolean = true
    override suspend fun setPrivacyMode(enabled: Boolean) = Unit
    override suspend fun setSessionTimeoutMinutes(minutes: Int): Boolean = true
    override suspend fun setLogLevel(level: LogLevel) = Unit
    override suspend fun setLogSharingEnabled(enabled: Boolean) = Unit
}

private class FakeStream : NotificationStream {
    val events = MutableSharedFlow<NotificationStreamEvent>(extraBufferCapacity = 8)
    var subscriptions = 0

    override fun events(): Flow<NotificationStreamEvent> {
        subscriptions++
        return events
    }
}

private class RecordingNotifier : SecurityNotifier {
    data class Call(val title: String, val body: String, val sound: Boolean)

    val calls = mutableListOf<Call>()

    override fun notify(title: String, body: String, sound: Boolean, vibrate: Boolean) {
        calls += Call(title = title, body = body, sound = sound)
    }
}
