package io.github.slavikjunior.syncclip.feature.settings.impl.presentation.state

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.slavikjunior.syncclip.core.datastore.AppSettings
import io.github.slavikjunior.syncclip.core.datastore.AppSettingsStore
import io.github.slavikjunior.syncclip.core.datastore.AutoStart
import io.github.slavikjunior.syncclip.core.datastore.ClipboardSettingsStore
import io.github.slavikjunior.syncclip.core.datastore.HistoryLimitsRules
import io.github.slavikjunior.syncclip.core.datastore.NotificationSettings
import io.github.slavikjunior.syncclip.core.platform.AppLog
import io.github.slavikjunior.syncclip.core.platform.BiometricAuthenticator
import io.github.slavikjunior.syncclip.core.platform.DocumentGateway
import io.github.slavikjunior.syncclip.core.platform.FailureLog
import io.github.slavikjunior.syncclip.core.platform.FileSaveResult
import io.github.slavikjunior.syncclip.core.platform.LogLevel
import io.github.slavikjunior.syncclip.core.platform.ignoreFailure
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.ArchiveExportOutcome
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.ArchiveFormat
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.ArchiveImportOutcome
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.DeviceKind
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.DeviceNameError
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.repository.CategoryRepository
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.repository.DeviceRepository
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.repository.GuestInviteRepository
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.repository.HistoryArchiveService
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.usecase.ValidateDeviceNameUseCase
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Clock
import syncclip.feature.settings.impl.generated.resources.Res
import syncclip.feature.settings.impl.generated.resources.settings_device_remove_failed
import syncclip.feature.settings.impl.generated.resources.settings_device_removed
import syncclip.feature.settings.impl.generated.resources.settings_archive_empty
import syncclip.feature.settings.impl.generated.resources.settings_archive_exported
import syncclip.feature.settings.impl.generated.resources.settings_archive_exported_generic
import syncclip.feature.settings.impl.generated.resources.settings_archive_failed
import syncclip.feature.settings.impl.generated.resources.settings_archive_imported
import syncclip.feature.settings.impl.generated.resources.settings_archive_invalid
import syncclip.feature.settings.impl.generated.resources.settings_biometric_unavailable
import syncclip.feature.settings.impl.generated.resources.settings_category_created
import syncclip.feature.settings.impl.generated.resources.settings_category_error
import syncclip.feature.settings.impl.generated.resources.settings_error_invalid_name
import syncclip.feature.settings.impl.generated.resources.settings_error_load
import syncclip.feature.settings.impl.generated.resources.settings_guest_error
import syncclip.feature.settings.impl.generated.resources.settings_limits_error
import syncclip.feature.settings.impl.generated.resources.settings_limits_saved
import syncclip.feature.settings.impl.generated.resources.settings_log_export_failed
import syncclip.feature.settings.impl.generated.resources.settings_log_exported
import syncclip.feature.settings.impl.generated.resources.settings_pause_started
import syncclip.feature.settings.impl.generated.resources.settings_update_queued
import syncclip.feature.settings.impl.generated.resources.settings_update_saved

internal class DeviceManagementViewModel(
    private val repository: DeviceRepository,
    private val validateName: ValidateDeviceNameUseCase,
    private val autoStart: AutoStart? = null,
    private val settings: ClipboardSettingsStore? = null,
    private val appSettings: AppSettingsStore? = null,
    private val biometrics: BiometricAuthenticator? = null,
    private val documents: DocumentGateway? = null,
    private val archive: HistoryArchiveService? = null,
    private val categories: CategoryRepository? = null,
    private val guestInvites: GuestInviteRepository? = null,
    private val nowMillis: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) : ViewModel() {

    private val _state = MutableStateFlow(DeviceManagementUiState())
    val state: StateFlow<DeviceManagementUiState> = _state.asStateFlow()

    private val _effect = Channel<DeviceEffect>(Channel.BUFFERED)
    val effect: Flow<DeviceEffect> =
        _effect.receiveAsFlow().onEach {
            AppLog.d(SECTION, "effect", "type" to it::class.simpleName)
        }

    /** Один коллектор счётчика отложенных изменений на экран. */
    private var pendingObserved = false

    /** US-023 и FR-11.1: подписки на категории и паузу — тоже по одной. */
    private var categoriesObserved = false
    private var pauseObserved = false

    init {
        state.onEach { snapshot ->
            // Токены приглашения и тексты категорий не логируем.
            AppLog.state(
                SECTION,
                "ui",
                "devices" to snapshot.devices.size,
                "loading" to snapshot.isLoading,
                "pending" to snapshot.pendingCount,
                "editing" to snapshot.editingDeviceId,
                "draftName" to AppLog.fingerprint(snapshot.draftName),
                "draftIcon" to snapshot.draftIcon,
                "error" to (snapshot.error != null),
                "remove" to snapshot.removeDevice?.id,
                "removing" to snapshot.isRemoving,
                "autoStartSupported" to snapshot.autoStartSupported,
                "autoStart" to snapshot.autoStartEnabled,
                "autoStartBusy" to snapshot.isAutoStartBusy,
                "maxEntries" to snapshot.maxEntriesInput,
                "ttlHours" to snapshot.ttlHoursInput,
                "maxBytesMb" to snapshot.maxBytesMbInput,
                "limitsError" to (snapshot.limitsError != null),
                "limitsSaving" to snapshot.isLimitsSaving,
                "notifications" to snapshot.notifications,
                "autoClear" to snapshot.autoClearSensitive,
                "biometricAvailable" to snapshot.biometricAvailable,
                "biometricLock" to snapshot.biometricLock,
                "biometricTimeout" to snapshot.biometricTimeoutMinutes,
                "documents" to snapshot.documentsSupported,
                "archiveBusy" to snapshot.isArchiveBusy,
                "exportDialog" to snapshot.exportDialogVisible,
                "privacy" to snapshot.privacyMode,
                "sessionTimeout" to snapshot.sessionTimeoutMinutes,
                "pauseUntil" to snapshot.pauseUntilMillis,
                "paused" to snapshot.isPaused,
                "categories" to snapshot.categories.size,
                "categoryDraft" to AppLog.length(snapshot.categoryDraft),
                "categoryError" to (snapshot.categoryError != null),
                "categoryBusy" to snapshot.isCategoryBusy,
                "guestInvite" to (snapshot.guestInvite != null),
                "guestBusy" to snapshot.isGuestBusy,
                "guestError" to (snapshot.guestError != null),
                "logLevel" to snapshot.logLevel,
                "logSharing" to snapshot.logSharingEnabled,
                "logExporting" to snapshot.isLogExporting,
            )
        }.launchIn(viewModelScope)
    }

    fun handleIntent(intent: DeviceIntent) {
        AppLog.d(SECTION, "intent", "type" to intent::class.simpleName)
        when (intent) {
            DeviceIntent.Load -> load()
            DeviceIntent.RetryPending -> retryPending()
            is DeviceIntent.OpenRename -> openRename(intent.deviceId)
            is DeviceIntent.NameChanged -> _state.update { it.copy(draftName = intent.name) }
            is DeviceIntent.IconSelected -> _state.update { it.copy(draftIcon = intent.icon) }
            DeviceIntent.Save -> save()
            is DeviceIntent.OpenRemoveDevice -> openRemoveDevice(intent.deviceId)
            DeviceIntent.ConfirmRemoveDevice -> confirmRemoveDevice()
            DeviceIntent.DismissRemoveDevice -> _state.update {
                it.copy(removeDevice = null, isRemoving = false)
            }
            DeviceIntent.DismissDialog -> _state.update { it.copy(editingDeviceId = null) }
            DeviceIntent.DismissError -> _state.update { it.copy(error = null) }
            DeviceIntent.ToggleAutoStart -> toggleAutoStart()
            is DeviceIntent.EntriesChanged -> _state.update {
                it.copy(maxEntriesInput = intent.value, limitsError = null)
            }

            is DeviceIntent.TtlHoursChanged -> _state.update {
                it.copy(ttlHoursInput = intent.value, limitsError = null)
            }

            is DeviceIntent.MaxBytesMbChanged -> _state.update {
                it.copy(maxBytesMbInput = intent.value, limitsError = null)
            }

            DeviceIntent.SaveHistoryLimits -> saveHistoryLimits()
            is DeviceIntent.ToggleNotification -> toggleNotification(intent.kind)
            DeviceIntent.ToggleAutoClearSensitive -> toggleAutoClearSensitive()
            DeviceIntent.ToggleBiometricLock -> toggleBiometricLock()
            is DeviceIntent.SetBiometricTimeout -> setBiometricTimeout(intent.minutes)
            DeviceIntent.OpenExportDialog -> _state.update { it.copy(exportDialogVisible = true) }
            DeviceIntent.DismissExportDialog -> _state.update { it.copy(exportDialogVisible = false) }
            is DeviceIntent.ExportHistory -> exportHistory(intent.format)
            DeviceIntent.ImportHistory -> importHistory()
            DeviceIntent.TogglePrivacyMode -> togglePrivacyMode()
            is DeviceIntent.SetSessionTimeout -> setSessionTimeout(intent.minutes)
            is DeviceIntent.PauseSync -> pauseSync(intent.minutes)
            DeviceIntent.ResumeSync -> resumeSync()
            is DeviceIntent.CategoryDraftChanged -> _state.update {
                it.copy(categoryDraft = intent.value, categoryError = null)
            }

            DeviceIntent.CreateCategory -> createCategory()
            is DeviceIntent.DeleteCategory -> deleteCategory(intent.id)
            DeviceIntent.OpenGuestDialog -> openGuestDialog()
            DeviceIntent.DismissGuestDialog -> _state.update { it.copy(guestInvite = null) }
            is DeviceIntent.SetLogLevel -> setLogLevel(intent.level)
            DeviceIntent.ToggleLogSharing -> setLogSharing(!_state.value.logSharingEnabled)
            DeviceIntent.ExportLogs -> exportLogs()
        }
    }

    private fun saveHistoryLimits() {
        val store = settings
        if (store == null) {
            AppLog.w(SECTION, "saveHistoryLimits ignored: settings store missing")
            return
        }
        val current = _state.value
        val entries = current.maxEntriesInput.trim().toIntOrNull()
        val ttlHours = current.ttlHoursInput.trim().toIntOrNull()
        // Мегабайты проверяем до умножения: `Long` переполняется, и абсурдное
        // значение (2^44 + 1 МБ) после переполнения могло бы попасть в
        // допустимый диапазон — пользователь получил бы случайный лимит.
        val maxBytesMb = current.maxBytesMbInput.trim().toLongOrNull()
            ?.takeIf { it in 1..MAX_MEGABYTES }
        val maxBytes = maxBytesMb?.times(MEBIBYTE)
        if (
            entries == null || ttlHours == null || maxBytes == null ||
            !HistoryLimitsRules.validate(entries, ttlHours, maxBytes)
        ) {
            AppLog.w(
                SECTION,
                "saveHistoryLimits rejected",
                "entries" to entries,
                "ttlHours" to ttlHours,
                "maxBytesMb" to maxBytesMb,
            )
            _state.update { it.copy(limitsError = Res.string.settings_limits_error) }
            return
        }

        viewModelScope.launch {
            AppLog.i(
                SECTION,
                "saveHistoryLimits start",
                "entries" to entries,
                "ttlHours" to ttlHours,
                "maxBytes" to maxBytes,
            )
            _state.update { it.copy(isLimitsSaving = true) }
            // Сбой записи DataStore (диск заполнен, файл повреждён) — это
            // «не сохранилось», а не падение приложения: исключение из
            // viewModelScope уронило бы экран.
            val applied = runCatching { store.setHistoryLimits(entries, ttlHours, maxBytes) }
                .getOrDefault(false)
            if (applied) {
                AppLog.i(SECTION, "saveHistoryLimits applied")
            } else {
                AppLog.w(SECTION, "saveHistoryLimits not applied")
            }
            _state.update {
                it.copy(
                    isLimitsSaving = false,
                    limitsError = if (applied) null else Res.string.settings_limits_error,
                )
            }
            if (applied) {
                _effect.send(DeviceEffect.ShowMessage(Res.string.settings_limits_saved))
            }
        }
    }

    private suspend fun loadHistoryLimits() {
        val store = settings ?: return
        val limits = store.current()
        AppLog.d(
            SECTION,
            "history limits loaded",
            "entries" to limits.maxEntries,
            "ttlHours" to limits.ttlHours,
            "maxBytes" to limits.maxBytes,
        )
        _state.update {
            it.copy(
                maxEntriesInput = limits.maxEntries.toString(),
                ttlHoursInput = limits.ttlHours.toString(),
                maxBytesMbInput = (limits.maxBytes / MEBIBYTE).toString(),
            )
        }
    }

    private fun toggleAutoStart() {
        val controller = autoStart
        if (controller == null) {
            AppLog.w(SECTION, "toggleAutoStart ignored: controller missing")
            return
        }
        val target = !_state.value.autoStartEnabled
        AppLog.i(SECTION, "toggleAutoStart start", "target" to target)
        viewModelScope.launch {
            _state.update { it.copy(isAutoStartBusy = true) }
            val applied = controller.setEnabled(target)
            AppLog.i(SECTION, "toggleAutoStart result", "target" to target, "applied" to applied)
            _state.update {
                it.copy(
                    autoStartEnabled = if (applied) target else it.autoStartEnabled,
                    isAutoStartBusy = false,
                )
            }
        }
    }

    private fun load() {
        viewModelScope.launch {
            AppLog.i(SECTION, "load start")
            _state.update { it.copy(isLoading = true) }
            // Сбой фоновой отправки отложенных изменений не должен мешать
            // показать экран: загрузка каталога и лимитов важнее.
            ignoreFailure("DeviceManagementViewModel.flushPending") { repository.flushPending() }
            loadAutoStart()
            loadHistoryLimits()
            loadAppPreferences()
            observeCategories()
            observePause()
            val result = repository.loadDevices()
            result.onSuccess { devices ->
                AppLog.i(SECTION, "load done", "devices" to devices.size)
                // Ошибка прошлой попытки больше не актуальна: баннер
                // оставался на экране и после успешной перезагрузки.
                _state.update { it.copy(devices = devices, isLoading = false, error = null) }
            }.onFailure {
                AppLog.w(SECTION, "load failed", "type" to it::class.simpleName, "message" to it.message)
                _state.update {
                    it.copy(
                        isLoading = false,
                        error = Res.string.settings_error_load,
                    )
                }
            }
            observePending()
        }
    }

    /**
     * Подписка на счётчик отложенных изменений — одна на экран.
     *
     * `load()` вызывается и из «повторить»: без флага каждый вызов добавлял бы
     * ещё один коллектор Room-флоу, и они копились бы до закрытия экрана.
     */
    private fun observePending() {
        if (pendingObserved) return
        pendingObserved = true
        viewModelScope.launch {
            repository.observePendingCount()
                // Ошибка чтения счётчика — не повод падать: показываем прежнее.
                .catch { error -> FailureLog.report("DeviceManagementViewModel.pendingCount", error) }
                .collect { count ->
                    AppLog.d(SECTION, "pending count changed", "count" to count)
                    _state.update { it.copy(pendingCount = count) }
                }
        }
    }

    private suspend fun loadAutoStart() {
        val controller = autoStart ?: return
        if (!controller.isSupported) {
            AppLog.d(SECTION, "autoStart unsupported")
            return
        }
        val enabled = controller.isEnabled()
        AppLog.d(SECTION, "autoStart loaded", "enabled" to enabled)
        _state.update {
            it.copy(autoStartSupported = true, autoStartEnabled = enabled)
        }
    }

    private fun retryPending() {
        viewModelScope.launch {
            AppLog.i(SECTION, "retryPending start")
            // Сбой отправки — не повод падать по кнопке «Повторить»:
            // очередь остаётся, пользователь может попробовать ещё раз.
            ignoreFailure("DeviceManagementViewModel.retryPending") { repository.flushPending() }
            load()
        }
    }

    private fun openRename(deviceId: String) {
        val device = _state.value.devices.firstOrNull { it.id == deviceId }
        if (device == null) {
            AppLog.w(SECTION, "openRename ignored: device not found", "device" to deviceId)
            return
        }
        AppLog.d(SECTION, "openRename", "device" to deviceId)
        _state.update {
            it.copy(
                editingDeviceId = deviceId,
                draftName = device.name,
                draftIcon = device.icon,
            )
        }
    }

    private fun save() {
        viewModelScope.launch {
            val current = _state.value
            val id = current.editingDeviceId
            if (id == null) {
                AppLog.w(SECTION, "save ignored: no editing device")
                return@launch
            }
            val name = validateName(current.draftName)
            if (name.isFailure) {
                AppLog.w(SECTION, "save rejected: invalid name", "device" to id, "name" to AppLog.length(current.draftName))
                val message = when (name.exceptionOrNull()) {
                    is DeviceNameError -> Res.string.settings_error_invalid_name
                    else -> Res.string.settings_error_invalid_name
                }
                _state.update { it.copy(error = message) }
                return@launch
            }

            AppLog.i(SECTION, "save start", "device" to id)
            val result = repository.updateDevice(id, name.getOrNull(), current.draftIcon)
            result.onSuccess { updated ->
                AppLog.i(SECTION, "save applied", "device" to id)
                _state.update { state ->
                    state.copy(
                        devices = state.devices.map { if (it.id == id) updated else it },
                        editingDeviceId = null,
                    )
                }
                _effect.send(DeviceEffect.ShowMessage(Res.string.settings_update_saved))
            }.onFailure {
                AppLog.w(SECTION, "save queued after failure", "device" to id, "type" to it::class.simpleName, "message" to it.message)
                _state.update { it.copy(editingDeviceId = null) }
                _effect.send(DeviceEffect.ShowMessage(Res.string.settings_update_queued))
            }
        }
    }

    /**
     * FR-5.4: подтверждение удаления устройства.
     *
     * Текущее устройство удалить нельзя: сервер отозвал бы сессию, в которой
     * пользователь сейчас работает. Для остальных после успеха строка исчезает
     * из списка — каталог больше не показывает «фантомные» устройства.
     */
    private fun openRemoveDevice(deviceId: String) {
        val device = _state.value.devices.firstOrNull { it.id == deviceId }
        if (device == null) {
            AppLog.w(SECTION, "openRemoveDevice ignored: device not found", "device" to deviceId)
            return
        }
        if (device.isCurrent) {
            AppLog.i(SECTION, "openRemoveDevice ignored: current device", "device" to deviceId)
            return
        }
        AppLog.d(SECTION, "openRemoveDevice", "device" to deviceId)
        _state.update { it.copy(removeDevice = device) }
    }

    private fun confirmRemoveDevice() {
        viewModelScope.launch {
            val device = _state.value.removeDevice
            if (device == null) {
                AppLog.w(SECTION, "confirmRemoveDevice ignored: no dialog")
                return@launch
            }
            AppLog.i(SECTION, "confirmRemoveDevice start", "device" to device.id)
            _state.update { it.copy(isRemoving = true) }
            val result = repository.deleteDevice(device.id)
            if (result.isSuccess) {
                AppLog.i(SECTION, "confirmRemoveDevice removed", "device" to device.id)
                _state.update { state ->
                    state.copy(
                        devices = state.devices.filterNot { it.id == device.id },
                        removeDevice = null,
                        isRemoving = false,
                    )
                }
                _effect.send(DeviceEffect.ShowMessage(Res.string.settings_device_removed))
            } else {
                AppLog.w(
                    SECTION,
                    "confirmRemoveDevice failed",
                    "device" to device.id,
                    "type" to result.exceptionOrNull()?.let { it::class.simpleName },
                    "message" to result.exceptionOrNull()?.message,
                )
                _state.update { it.copy(removeDevice = null, isRemoving = false) }
                _effect.send(DeviceEffect.ShowMessage(Res.string.settings_device_remove_failed))
            }
        }
    }

    // ---- Phase 2: настройки Phase 2 (US-009, US-021, US-022, US-018, US-024) ----

    /**
     * Читает настройки интерфейса и приватности.
     *
     * Биометрия настраивается сразу при загрузке: после убийства процесса
     * платформенный наблюдатель не помнит, была ли блокировка включена.
     */
    private suspend fun loadAppPreferences() {
        val store = appSettings ?: return
        val current = runCatching { store.current() }.getOrElse {
            AppLog.w(SECTION, "app preferences read failed, using defaults", "type" to it::class.simpleName)
            AppSettings()
        }
        val authenticator = biometrics
        AppLog.d(
            SECTION,
            "app preferences loaded",
            "autoClearSensitive" to current.autoClearSensitive,
            "biometricLock" to current.security.biometricLock,
            "biometricTimeout" to current.security.timeoutMinutes,
            "privacyMode" to current.privacyMode,
            "sessionTimeoutMinutes" to current.sessionTimeoutMinutes,
            "logLevel" to current.logLevel,
            "logSharing" to current.logSharingEnabled,
            "biometricAvailable" to (authenticator?.isAvailable == true),
        )
        _state.update {
            it.copy(
                notifications = current.notifications,
                autoClearSensitive = current.autoClearSensitive,
                biometricAvailable = authenticator?.isAvailable == true,
                biometricLock = current.security.biometricLock,
                biometricTimeoutMinutes = current.security.timeoutMinutes,
                documentsSupported = documents?.isSupported == true,
                privacyMode = current.privacyMode,
                sessionTimeoutMinutes = current.sessionTimeoutMinutes,
                logLevel = current.logLevel,
                logSharingEnabled = current.logSharingEnabled,
            )
        }
        ignoreFailure("DeviceManagementViewModel.biometrics") {
            authenticator?.configure(
                enabled = current.security.biometricLock,
                timeoutMinutes = current.security.timeoutMinutes,
            )
        }
    }

    private fun toggleNotification(kind: NotificationKind) {
        val store = appSettings
        if (store == null) {
            AppLog.w(SECTION, "toggleNotification ignored: settings store missing")
            return
        }
        val current = _state.value.notifications
        val updated = when (kind) {
            NotificationKind.NEW_COPIES -> current.copy(newCopies = !current.newCopies)
            NotificationKind.NEW_DEVICE -> current.copy(newDevice = !current.newDevice)
            NotificationKind.FAILED_SIGN_IN -> current.copy(failedSignIn = !current.failedSignIn)
            NotificationKind.SOUND -> current.copy(sound = !current.sound)
            NotificationKind.VIBRATION -> current.copy(vibration = !current.vibration)
        }
        AppLog.i(SECTION, "toggleNotification start", "kind" to kind, "updated" to updated)
        viewModelScope.launch {
            val applied = runCatching { store.setNotifications(updated) }.isSuccess
            if (applied) {
                _state.update { it.copy(notifications = updated) }
            } else {
                AppLog.w(SECTION, "toggleNotification not applied", "kind" to kind)
            }
        }
    }

    private fun toggleAutoClearSensitive() {
        val store = appSettings
        if (store == null) {
            AppLog.w(SECTION, "toggleAutoClearSensitive ignored: settings store missing")
            return
        }
        val target = !_state.value.autoClearSensitive
        AppLog.i(SECTION, "toggleAutoClearSensitive start", "target" to target)
        viewModelScope.launch {
            val applied = runCatching { store.setAutoClearSensitive(target) }.isSuccess
            if (applied) {
                _state.update { it.copy(autoClearSensitive = target) }
            } else {
                AppLog.w(SECTION, "toggleAutoClearSensitive not applied", "target" to target)
            }
        }
    }

    private fun toggleBiometricLock() {
        val store = appSettings
        if (store == null) {
            AppLog.w(SECTION, "toggleBiometricLock ignored: settings store missing")
            return
        }
        val authenticator = biometrics
        if (authenticator?.isAvailable != true) {
            AppLog.w(SECTION, "toggleBiometricLock ignored: biometrics unavailable")
            viewModelScope.launch {
                _effect.send(
                    DeviceEffect.ShowMessage(Res.string.settings_biometric_unavailable),
                )
            }
            return
        }
        val target = !_state.value.biometricLock
        val timeout = _state.value.biometricTimeoutMinutes
        AppLog.i(SECTION, "toggleBiometricLock start", "target" to target, "timeout" to timeout)
        viewModelScope.launch {
            val applied = runCatching { store.setBiometricLock(target, timeout) }
                .getOrDefault(false)
            if (!applied) {
                AppLog.w(SECTION, "toggleBiometricLock not applied", "target" to target)
                return@launch
            }
            ignoreFailure("DeviceManagementViewModel.enableBiometrics") {
                authenticator.configure(target, timeout)
            }
            _state.update { it.copy(biometricLock = target) }
        }
    }

    private fun setBiometricTimeout(minutes: Int) {
        val store = appSettings
        if (store == null) {
            AppLog.w(SECTION, "setBiometricTimeout ignored: settings store missing")
            return
        }
        val enabled = _state.value.biometricLock
        AppLog.i(SECTION, "setBiometricTimeout start", "minutes" to minutes, "enabled" to enabled)
        viewModelScope.launch {
            val applied = runCatching { store.setBiometricLock(enabled, minutes) }
                .getOrDefault(false)
            if (!applied) {
                AppLog.w(SECTION, "setBiometricTimeout not applied", "minutes" to minutes)
                return@launch
            }
            ignoreFailure("DeviceManagementViewModel.biometricTimeout") {
                biometrics?.configure(enabled, minutes)
            }
            _state.update { it.copy(biometricTimeoutMinutes = minutes) }
        }
    }

    private fun exportHistory(format: ArchiveFormat) {
        val service = archive
        if (service == null) {
            AppLog.w(SECTION, "exportHistory ignored: archive service missing")
            return
        }
        AppLog.i(SECTION, "exportHistory start", "format" to format)
        viewModelScope.launch {
            _state.update { it.copy(exportDialogVisible = false, isArchiveBusy = true) }
            val outcome = runCatching { service.export(format) }
                .getOrElse {
                    AppLog.w(SECTION, "exportHistory crashed", "type" to it::class.simpleName, "message" to it.message)
                    ArchiveExportOutcome.Failed
                }
            AppLog.i(SECTION, "exportHistory outcome", "outcome" to outcome::class.simpleName)
            _state.update { it.copy(isArchiveBusy = false) }
            when (outcome) {
                is ArchiveExportOutcome.Saved -> {
                    val location = outcome.location
                    val effect = if (location.isNullOrBlank()) {
                        DeviceEffect.ShowMessage(Res.string.settings_archive_exported_generic)
                    } else {
                        DeviceEffect.ShowMessage(
                            Res.string.settings_archive_exported,
                            listOf(location),
                        )
                    }
                    _effect.send(effect)
                }

                ArchiveExportOutcome.Cancelled -> Unit
                ArchiveExportOutcome.Failed -> _effect.send(
                    DeviceEffect.ShowMessage(Res.string.settings_archive_failed),
                )
            }
        }
    }

    private fun importHistory() {
        val service = archive
        if (service == null) {
            AppLog.w(SECTION, "importHistory ignored: archive service missing")
            return
        }
        AppLog.i(SECTION, "importHistory start")
        viewModelScope.launch {
            _state.update { it.copy(isArchiveBusy = true) }
            val outcome = runCatching { service.import() }
                .getOrElse {
                    AppLog.w(SECTION, "importHistory crashed", "type" to it::class.simpleName, "message" to it.message)
                    ArchiveImportOutcome.Failed
                }
            AppLog.i(SECTION, "importHistory outcome", "outcome" to outcome::class.simpleName)
            _state.update { it.copy(isArchiveBusy = false) }
            when (outcome) {
                is ArchiveImportOutcome.Imported -> _effect.send(
                    DeviceEffect.ShowMessage(
                        Res.string.settings_archive_imported,
                        listOf(outcome.imported, outcome.skipped),
                    ),
                )

                ArchiveImportOutcome.Cancelled -> Unit
                ArchiveImportOutcome.InvalidFormat -> _effect.send(
                    DeviceEffect.ShowMessage(Res.string.settings_archive_invalid),
                )

                ArchiveImportOutcome.Empty -> _effect.send(
                    DeviceEffect.ShowMessage(Res.string.settings_archive_empty),
                )

                ArchiveImportOutcome.Failed -> _effect.send(
                    DeviceEffect.ShowMessage(Res.string.settings_archive_failed),
                )
            }
        }
    }

    // ---- Phase 3: приватность, сессия, пауза, категории, гостевой доступ ----

    private fun togglePrivacyMode() {
        val store = appSettings
        if (store == null) {
            AppLog.w(SECTION, "togglePrivacyMode ignored: settings store missing")
            return
        }
        val target = !_state.value.privacyMode
        AppLog.i(SECTION, "togglePrivacyMode start", "target" to target)
        viewModelScope.launch {
            val applied = runCatching { store.setPrivacyMode(target) }.isSuccess
            if (applied) {
                _state.update { it.copy(privacyMode = target) }
            } else {
                AppLog.w(SECTION, "togglePrivacyMode not applied", "target" to target)
            }
        }
    }

    private fun setSessionTimeout(minutes: Int) {
        val store = appSettings
        if (store == null) {
            AppLog.w(SECTION, "setSessionTimeout ignored: settings store missing")
            return
        }
        AppLog.i(SECTION, "setSessionTimeout start", "minutes" to minutes)
        viewModelScope.launch {
            val applied = runCatching { store.setSessionTimeoutMinutes(minutes) }
                .getOrDefault(false)
            if (applied) {
                _state.update { it.copy(sessionTimeoutMinutes = minutes) }
            } else {
                AppLog.w(SECTION, "setSessionTimeout not applied", "minutes" to minutes)
            }
        }
    }

    private fun setLogLevel(level: LogLevel) {
        val store = appSettings
        if (store == null) {
            AppLog.w(SECTION, "setLogLevel ignored: settings store missing")
            return
        }
        AppLog.i(SECTION, "setLogLevel start", "level" to level)
        viewModelScope.launch {
            val applied = runCatching { store.setLogLevel(level) }.isSuccess
            if (applied) {
                AppLog.minLevel = level
                _state.update { it.copy(logLevel = level) }
            } else {
                AppLog.w(SECTION, "setLogLevel not applied", "level" to level)
            }
        }
    }

    private fun setLogSharing(enabled: Boolean) {
        val store = appSettings
        if (store == null) {
            AppLog.w(SECTION, "setLogSharing ignored: settings store missing")
            return
        }
        AppLog.i(SECTION, "setLogSharing start", "enabled" to enabled)
        viewModelScope.launch {
            val applied = runCatching { store.setLogSharingEnabled(enabled) }.isSuccess
            if (applied) {
                _state.update { it.copy(logSharingEnabled = enabled) }
            } else {
                AppLog.w(SECTION, "setLogSharing not applied", "enabled" to enabled)
            }
        }
    }

    private fun exportLogs() {
        val gateway = documents
        if (gateway == null || !gateway.isSupported) {
            AppLog.w(SECTION, "exportLogs ignored: document picker unsupported")
            return
        }
        AppLog.i(SECTION, "exportLogs start", "level" to _state.value.logLevel)
        viewModelScope.launch {
            _state.update { it.copy(isLogExporting = true) }
            val fileName = "syncclip-logs-${nowMillis()}.txt"
            val result = runCatching {
                gateway.save(fileName, AppLog.exportText(), "text/plain")
            }.getOrElse {
                AppLog.w(SECTION, "exportLogs crashed", "type" to it::class.simpleName)
                FileSaveResult.Failed
            }
            _state.update { it.copy(isLogExporting = false) }
            AppLog.i(SECTION, "exportLogs outcome", "result" to result::class.simpleName)
            when (result) {
                is FileSaveResult.Saved -> _effect.send(
                    DeviceEffect.ShowMessage(
                        Res.string.settings_log_exported,
                        listOf(result.location ?: fileName),
                    ),
                )
                FileSaveResult.Cancelled -> Unit
                FileSaveResult.Failed -> _effect.send(
                    DeviceEffect.ShowMessage(Res.string.settings_log_export_failed),
                )
            }
        }
    }

    private fun pauseSync(minutes: Int) {
        val store = settings
        if (store == null) {
            AppLog.w(SECTION, "pauseSync ignored: settings store missing")
            return
        }
        viewModelScope.launch {
            val until = nowMillis() + minutes * 60_000L
            AppLog.i(SECTION, "pauseSync start", "minutes" to minutes, "until" to until)
            val applied = runCatching { store.setPauseUntil(until) }.isSuccess
            if (applied) {
                _state.update { it.copy(pauseUntilMillis = until, isPaused = true) }
                _effect.send(DeviceEffect.ShowMessage(Res.string.settings_pause_started))
            } else {
                AppLog.w(SECTION, "pauseSync not applied", "until" to until)
            }
        }
    }

    private fun resumeSync() {
        val store = settings
        if (store == null) {
            AppLog.w(SECTION, "resumeSync ignored: settings store missing")
            return
        }
        viewModelScope.launch {
            AppLog.i(SECTION, "resumeSync start")
            val applied = runCatching { store.clearPause() }.isSuccess
            if (applied) {
                _state.update { it.copy(pauseUntilMillis = null, isPaused = false) }
            } else {
                AppLog.w(SECTION, "resumeSync not applied")
            }
        }
    }

    private fun observePause() {
        val store = settings ?: return
        if (pauseObserved) return
        pauseObserved = true
        viewModelScope.launch {
            store.state
                .catch { error -> FailureLog.report("DeviceManagementViewModel.pause", error) }
                .collect { current ->
                    val until = current.pauseUntilMillis
                    val paused = until != null && until > nowMillis()
                    AppLog.d(SECTION, "pause state changed", "until" to until, "paused" to paused, "online" to current.isOnline)
                    _state.update {
                        it.copy(
                            pauseUntilMillis = until,
                            isPaused = paused,
                        )
                    }
                }
        }
    }

    private fun observeCategories() {
        val store = categories ?: return
        if (categoriesObserved) return
        categoriesObserved = true
        viewModelScope.launch {
            store.observe()
                .catch { error -> FailureLog.report("DeviceManagementViewModel.categories", error) }
                .collect { list ->
                    AppLog.d(SECTION, "categories changed", "count" to list.size)
                    _state.update { it.copy(categories = list) }
                }
        }
    }

    private fun createCategory() {
        val store = categories
        if (store == null) {
            AppLog.w(SECTION, "createCategory ignored: category repository missing")
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isCategoryBusy = true) }
            val created = runCatching { store.create(_state.value.categoryDraft) }.getOrNull()
            if (created == null) {
                AppLog.w(SECTION, "createCategory failed")
            } else {
                AppLog.i(SECTION, "createCategory done", "category" to created.id)
            }
            _state.update {
                it.copy(
                    isCategoryBusy = false,
                    categoryDraft = if (created != null) "" else it.categoryDraft,
                    categoryError = if (created == null) {
                        Res.string.settings_category_error
                    } else {
                        null
                    },
                )
            }
            if (created != null) {
                _effect.send(DeviceEffect.ShowMessage(Res.string.settings_category_created))
            }
        }
    }

    private fun deleteCategory(id: String) {
        val store = categories
        if (store == null) {
            AppLog.w(SECTION, "deleteCategory ignored: category repository missing")
            return
        }
        // Пресеты пересоздаются при подписке на каталог, поэтому удаление —
        // пустая трата связей с записями.
        if (_state.value.categories.firstOrNull { it.id == id }?.isPreset == true) {
            AppLog.i(SECTION, "deleteCategory ignored: preset", "category" to id)
            return
        }
        viewModelScope.launch {
            // Категория удаляется вместе со связями; записи истории остаются.
            // Список меняем только после успешного удаления: при сбое
            // оптимистичное скрытие выглядело как «удалилось» до перезапуска.
            if (runCatching { store.delete(id) }.isFailure) {
                AppLog.w(SECTION, "deleteCategory failed", "category" to id)
                return@launch
            }
            AppLog.i(SECTION, "deleteCategory done", "category" to id)
            _state.update { current ->
                current.copy(categories = current.categories.filterNot { it.id == id })
            }
        }
    }

    private fun openGuestDialog() {
        val invites = guestInvites
        if (invites == null) {
            AppLog.w(SECTION, "openGuestDialog ignored: guest invites missing")
            return
        }
        viewModelScope.launch {
            AppLog.i(SECTION, "openGuestDialog start")
            _state.update { it.copy(isGuestBusy = true, guestError = null) }
            val invite = runCatching { invites.createInvite() }.getOrNull()
            if (invite == null) {
                AppLog.w(SECTION, "openGuestDialog failed")
                _state.update {
                    it.copy(isGuestBusy = false, guestError = Res.string.settings_guest_error)
                }
                return@launch
            }
            AppLog.i(SECTION, "openGuestDialog done")
            _state.update {
                it.copy(isGuestBusy = false, guestInvite = invite)
            }
        }
    }

    private companion object {
        const val SECTION = "DeviceManagementVM"
    }
}

private const val MEBIBYTE = 1024L * 1024L

/** Верхняя граница ввода в мегабайтах — совпадает с [HistoryLimitsRules.MAX_BYTES]. */
private const val MAX_MEGABYTES = 100L
