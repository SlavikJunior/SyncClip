package io.github.slavikjunior.syncclip.app.common.di

import io.github.slavikjunior.syncclip.core.di.clipboardModule
import io.github.slavikjunior.syncclip.core.di.databaseModule
import io.github.slavikjunior.syncclip.core.di.datastoreModule
import io.github.slavikjunior.syncclip.core.di.firebaseModule
import io.github.slavikjunior.syncclip.core.di.lanModule
import io.github.slavikjunior.syncclip.app.common.runtime.AppSectionRequests
import io.github.slavikjunior.syncclip.app.common.runtime.ClientLogUploader
import io.github.slavikjunior.syncclip.app.common.runtime.HttpLogSender
import io.github.slavikjunior.syncclip.app.common.runtime.SyncRuntime
import io.github.slavikjunior.syncclip.core.di.networkModule
import io.github.slavikjunior.syncclip.core.di.platformServicesModule
import io.github.slavikjunior.syncclip.feature.auth.impl.authModule
import io.github.slavikjunior.syncclip.feature.history.impl.historyModule
import io.github.slavikjunior.syncclip.feature.settings.impl.settingsModule
import io.github.slavikjunior.syncclip.feature.sync.impl.syncModule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.core.module.Module
import org.koin.core.qualifier.Qualifier
import org.koin.core.qualifier.named
import org.koin.dsl.module

/**
 * Модули DI клиента — единая точка сборки composition root (INV-01).
 *
 * [platformContext] нужен Android-фабрикам Room и DataStore; на iOS и Desktop
 * передаётся `null`.
 */
public fun appModules(platformContext: Any? = null): List<Module> = listOf(
    clipboardModule(platformContext),
    lanModule(platformContext),
    databaseModule(platformContext),
    datastoreModule(platformContext),
    networkModule(),
    firebaseModule(),
    platformServicesModule(),
    authModule,
    historyModule,
    settingsModule,
    syncModule,
    runtimeModule,
)

/**
 * Область жизни процесса для фонового конвейера.
 *
 * Рантайм нельзя запускать на scope композиции: на Android уничтожение
 * Activity (Back, смена конфигурации с пересозданием) отменяло бы WS, LAN и
 * захват — синхронизация умирала бы вместе с экраном.
 */
public val AppScopeQualifier: Qualifier = named("appScope")

/** Состояние приложения вне Compose: фоновый runtime и запросы навигации. */
private val runtimeModule: Module = module {
    single { AppSectionRequests() }
    single { ClientLogUploader(sender = HttpLogSender(get()), session = get()) }
    single(AppScopeQualifier) { CoroutineScope(SupervisorJob() + Dispatchers.Default) }
    single { SyncRuntime(sessionStore = get(), capture = get(), lan = get(), transport = get()) }
}
