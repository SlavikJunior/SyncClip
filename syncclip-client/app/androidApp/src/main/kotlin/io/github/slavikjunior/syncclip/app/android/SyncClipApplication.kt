package io.github.slavikjunior.syncclip.app.android

import android.app.Application
import android.os.Build
import io.github.slavikjunior.syncclip.app.android.documents.ActivityDocumentGatewayProvider
import io.github.slavikjunior.syncclip.app.android.push.AndroidIncomingClipNotifier
import io.github.slavikjunior.syncclip.app.android.push.SyncClipNotifications
import io.github.slavikjunior.syncclip.app.common.di.appModules
import io.github.slavikjunior.syncclip.core.platform.AndroidLogSink
import io.github.slavikjunior.syncclip.core.platform.AppLog
import io.github.slavikjunior.syncclip.core.platform.DocumentGateway
import io.github.slavikjunior.syncclip.core.platform.IncomingClipNotifier
import io.github.slavikjunior.syncclip.core.platform.LogLevel
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.qualifier.named
import org.koin.dsl.module

/**
 * Composition root Android-приложения: Koin поднимается до первого экрана,
 * `Context` передаётся в фабрики Room и DataStore.
 *
 * Firebase инициализируется сам (`FirebaseInitProvider` из google-services.json);
 * здесь создаётся только канал уведомлений — FCM требует его до первого push.
 */
class SyncClipApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        // Журнал ставится до Koin и до первого экрана: ранние события (чтение
        // сессии, подъём конвейера) тоже должны попасть в файл.
        AppLog.install(
            sink = AndroidLogSink(this),
            minLevel = if (BuildConfig.DEBUG) LogLevel.DEBUG else LogLevel.INFO,
        )
        installCrashLogger()
        AppLog.i(
            "App",
            "process start",
            "package" to packageName,
            "version" to "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            "debug" to BuildConfig.DEBUG,
            "apiUrl" to BuildConfig.API_BASE_URL,
            "sdk" to Build.VERSION.SDK_INT,
            "device" to "${Build.MANUFACTURER} ${Build.MODEL}",
            "logDir" to (AndroidLogSink.logDirectory(this)?.path ?: "none"),
        )
        SyncClipNotifications.ensureChannel(this)
        startKoin {
            androidContext(this@SyncClipApplication)
            modules(
                appModules(platformContext = this@SyncClipApplication) + module {
                    // Ручной стенд на реальном устройстве: адрес приходит из
                    // -Psyncclip.apiBaseUrl. Без флага binding нет — networkModule
                    // возьмёт платформенный дефолт (10.0.2.2:8080).
                    if (BuildConfig.API_BASE_URL.isNotBlank()) {
                        single<String>(named("apiBaseUrl")) { BuildConfig.API_BASE_URL }
                    }
                    // US-009: уведомление о входящей копии показывает платформа.
                    single<IncomingClipNotifier> {
                        AndroidIncomingClipNotifier(get(), get())
                    }
                    // US-018/US-024: фасад файлового диалога. Конкретный gateway
                    // подставляет MainActivity — он привязан к активности.
                    single<DocumentGateway> { ActivityDocumentGatewayProvider }
                },
            )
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
}

private const val MAX_CRASH_FRAMES = 16
