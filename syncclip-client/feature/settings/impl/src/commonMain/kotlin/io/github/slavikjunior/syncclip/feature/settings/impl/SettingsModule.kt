package io.github.slavikjunior.syncclip.feature.settings.impl

import io.github.slavikjunior.syncclip.core.cache.KacheWrapper
import io.github.slavikjunior.syncclip.core.cache.KeyValueCache
import io.github.slavikjunior.syncclip.core.database.PendingDeviceUpdateDao
import io.github.slavikjunior.syncclip.core.datastore.AutoStart
import io.github.slavikjunior.syncclip.core.datastore.ClipboardSettingsStore
import io.github.slavikjunior.syncclip.feature.settings.impl.data.archive.DocumentHistoryArchiveService
import io.github.slavikjunior.syncclip.feature.settings.impl.data.remote.GuestApi
import io.github.slavikjunior.syncclip.feature.settings.impl.data.remote.KtorGuestApi
import io.github.slavikjunior.syncclip.feature.settings.impl.data.repository.RoomCategoryRepository
import io.github.slavikjunior.syncclip.feature.settings.impl.data.repository.RoomGuestInviteRepository
import io.github.slavikjunior.syncclip.feature.settings.impl.data.repository.RoomHistoryInsightsRepository
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.repository.CategoryRepository
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.repository.GuestInviteRepository
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.repository.HistoryInsightsRepository
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.repository.HistoryArchiveService
import io.github.slavikjunior.syncclip.feature.settings.impl.presentation.state.StatisticsViewModel
import io.github.slavikjunior.syncclip.feature.settings.impl.data.cache.DeviceCache
import io.github.slavikjunior.syncclip.feature.settings.impl.data.remote.DeviceApi
import io.github.slavikjunior.syncclip.feature.settings.impl.data.remote.KtorDeviceApi
import io.github.slavikjunior.syncclip.feature.settings.impl.data.repository.OfflineDeviceRepository
import io.github.slavikjunior.syncclip.feature.settings.impl.data.repository.RepositoryDeviceDirectory
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.repository.DeviceRepository
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.usecase.ValidateDeviceNameUseCase
import io.github.slavikjunior.syncclip.feature.settings.impl.presentation.state.DeviceManagementViewModel
import io.github.slavikjunior.syncclip.shared.model.Device
import io.github.slavikjunior.syncclip.shared.model.DeviceDirectory
import org.koin.core.qualifier.named
import org.koin.dsl.module
import kotlin.time.Duration.Companion.minutes

/** Каталог устройств меняется редко, но должен подхватывать переименование. */
private val DEVICE_DIRECTORY_TTL = 5.minutes

private const val DEVICE_DIRECTORY_CACHE = "device-directory-cache"

/** Публичный DI-контракт фичи. */
val settingsModule = module {
    single<DeviceApi> { KtorDeviceApi(get()) }
    single<HistoryArchiveService> {
        DocumentHistoryArchiveService(archive = get(), documents = get())
    }
    // Каталог устройств нужен каждому экрану истории и синхронизации, поэтому
    // кэш живёт в application-scope, а не в ViewModel.
    single<KeyValueCache<String, List<Device>>>(named(DEVICE_DIRECTORY_CACHE)) {
        KacheWrapper(maxSize = 1, defaultTtl = DEVICE_DIRECTORY_TTL)
    }
    single { DeviceCache(get(named(DEVICE_DIRECTORY_CACHE))) }
    single<DeviceRepository> { OfflineDeviceRepository(get(), get<PendingDeviceUpdateDao>(), get(), get()) }
    single<DeviceDirectory> { RepositoryDeviceDirectory(get(), get()) }
    single<ValidateDeviceNameUseCase> { ValidateDeviceNameUseCase() }
    single<CategoryRepository> { RoomCategoryRepository(get()) }
    single<HistoryInsightsRepository> { RoomHistoryInsightsRepository(get(), getOrNull()) }
    single<GuestApi> { KtorGuestApi(get()) }
    single<GuestInviteRepository> { RoomGuestInviteRepository(get()) }
    // ViewModel и его зависимости собирает контейнер (INV-08, INV-22).
    factory {
        DeviceManagementViewModel(
            repository = get(),
            validateName = get(),
            autoStart = getOrNull<AutoStart>(),
            settings = getOrNull<ClipboardSettingsStore>(),
            // Phase 2: уведомления, приватность, биометрия и архив — из core
            // и собственного data-слоя (INV-01, INV-22).
            appSettings = getOrNull(),
            biometrics = getOrNull(),
            documents = getOrNull(),
            archive = getOrNull(),
            // Phase 3: категории (US-023) и гостевой доступ (US-025).
            categories = getOrNull(),
            guestInvites = getOrNull(),
        )
    }
    factory { StatisticsViewModel(repository = get()) }
}
