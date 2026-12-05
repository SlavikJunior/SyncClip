package io.github.slavikjunior.syncclip.app.desktop

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import io.github.slavikjunior.syncclip.app.common.di.appModules
import io.github.slavikjunior.syncclip.app.common.runtime.AppSectionRequests
import io.github.slavikjunior.syncclip.app.common.runtime.SyncRuntime
import io.github.slavikjunior.syncclip.app.common.ui.SyncClipApp
import io.github.slavikjunior.syncclip.app.common.ui.windowTitle
import io.github.slavikjunior.syncclip.core.datastore.ClipboardSettings
import io.github.slavikjunior.syncclip.core.datastore.ClipboardSettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.awt.Dimension
import io.github.slavikjunior.syncclip.app.common.ui.TrayLabels
import io.github.slavikjunior.syncclip.app.desktop.documents.DesktopDocumentGateway
import io.github.slavikjunior.syncclip.app.desktop.theme.SyncClipTrayIcon
import io.github.slavikjunior.syncclip.core.platform.AppLog
import io.github.slavikjunior.syncclip.core.platform.DocumentGateway
import io.github.slavikjunior.syncclip.core.platform.JvmLogSink
import io.github.slavikjunior.syncclip.core.platform.LogLevel
import io.github.slavikjunior.syncclip.core.platform.SecurityNotifier
import io.github.slavikjunior.syncclip.core.platform.ignoreFailure
import io.github.slavikjunior.syncclip.shared.network.NotificationStream
import io.github.slavikjunior.syncclip.shared.network.NotificationStreamClient
import org.koin.core.context.loadKoinModules
import org.koin.core.context.startKoin
import org.koin.dsl.module

/**
 * Точка входа Desktop: окно + системный трей + глобальный хоткей.
 *
 * Конвейер запускается в области жизни процесса, а не композиции: закрытие окна
 * сворачивает приложение в трей, захват и синхронизация продолжают работать.
 */
fun main() {
    // Журнал ставится первым: Koin, DataStore и конвейер пишут уже в файл.
    AppLog.install(sink = JvmLogSink(), minLevel = LogLevel.DEBUG)
    installCrashLogger()
    AppLog.i(
        "App",
        "process start",
        "os" to System.getProperty("os.name"),
        "java" to System.getProperty("java.version"),
        "logDir" to JvmLogSink.logDirectory().path,
    )
    val koin = startKoin {
        modules(appModules())
    }.koin
    // US-018: на Desktop системный диалог — Swing JFileChooser.
    loadKoinModules(
        module {
            single<DocumentGateway> { DesktopDocumentGateway() }
            single<SecurityNotifier> { DesktopSecurityNotifier() }
            single { NotificationStreamClient(http = get()) }
            single<NotificationStream> { get<NotificationStreamClient>() }
            single {
                DesktopNotificationService(
                    sessionStore = get(),
                    settings = get(),
                    stream = get(),
                    notifier = get(),
                )
            }
        },
    )

    val runtime: SyncRuntime = koin.get()
    val sectionRequests: AppSectionRequests = koin.get()
    val settings: ClipboardSettingsStore = koin.get()
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    AppLog.i("Desktop", "runtime start from main")
    runtime.start(appScope)
    koin.get<DesktopNotificationService>().start(appScope)

    val windowVisible = mutableStateOf(true)
    val openHistory: () -> Unit = {
        sectionRequests.openHistory()
        windowVisible.value = true
    }

    val hotkey = GlobalHotkey(onTrigger = openHistory)
    AppLog.i("Desktop", "hotkey registration result", "registered" to hotkey.start())

    application {
        val visible by windowVisible
        var clipboardSettings by remember { mutableStateOf(ClipboardSettings()) }
        val scope = rememberCoroutineScope()
        val labels = TrayLabels()

        LaunchedEffect(settings) {
            settings.state.collect { next ->
                clipboardSettings = next
                AppLog.state(
                    "Desktop",
                    "clipboardSettings",
                    "online" to next.isOnline,
                    "autoInsert" to next.autoInsert,
                    "maxEntries" to next.maxEntries,
                    "ttlHours" to next.ttlHours,
                    "pauseUntil" to next.pauseUntilMillis,
                )
            }
        }

        Tray(
            icon = SyncClipTrayIcon,
            tooltip = if (clipboardSettings.isOnline) {
                labels.statusOnline
            } else {
                labels.statusOffline
            },
            onAction = openHistory,
        ) {
            Item(labels.openHistory, onClick = openHistory)
            Item(
                if (clipboardSettings.isOnline) labels.pause else labels.resume,
                onClick = {
                    // Сбой записи в DataStore не должен ронять трей-меню:
                    // пункт просто останется в прежнем состоянии.
                    scope.launch {
                        ignoreFailure("Desktop.tray") {
                            settings.setOnline(!clipboardSettings.isOnline)
                        }
                    }
                },
            )
            Separator()
            Item(
                labels.exit,
                onClick = {
                    AppLog.i("Desktop", "exit requested")
                    hotkey.stop()
                    appScope.cancel()
                    koin.close()
                    exitApplication()
                },
            )
        }

        val windowState = rememberWindowState(size = DpSize(1200.dp, 800.dp))
        Window(
            visible = visible,
            onCloseRequest = {
                AppLog.i("Desktop", "window close requested: hiding to tray")
                windowVisible.value = false
            },
            state = windowState,
            title = windowTitle(paused = !clipboardSettings.isOnline),
        ) {
            // US-003: минимальный размер окна 800×600 — ниже него ломается
            // адаптивная раскладка (rail + контент).
            LaunchedEffect(window) {
                window.minimumSize = Dimension(MIN_WINDOW_WIDTH_PX, MIN_WINDOW_HEIGHT_PX)
            }
            SyncClipApp()
        }
    }
}

private fun installCrashLogger() {
    val previous = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { thread, error ->
        AppLog.e("Crash", "uncaught", error, "thread" to thread.name)
        error.stackTrace.take(MAX_CRASH_FRAMES).forEach { frame ->
            AppLog.e("Crash", "frame", error = null, "at" to frame)
        }
        previous?.uncaughtException(thread, error)
    }
}

/** Минимальный размер окна Desktop (US-003): 800×600 dp при плотности 1.0. */
private const val MIN_WINDOW_WIDTH_PX = 800
private const val MIN_WINDOW_HEIGHT_PX = 600
private const val MAX_CRASH_FRAMES = 16
