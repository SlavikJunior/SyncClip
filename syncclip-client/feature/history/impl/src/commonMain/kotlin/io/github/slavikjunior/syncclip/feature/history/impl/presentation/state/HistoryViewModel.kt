package io.github.slavikjunior.syncclip.feature.history.impl.presentation.state

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.slavikjunior.syncclip.core.clipboard.ClipboardGateway
import io.github.slavikjunior.syncclip.core.clipboard.TargetedClipboardSender
import io.github.slavikjunior.syncclip.core.clipboard.TargetedSendResult
import io.github.slavikjunior.syncclip.core.datastore.AppSettings
import io.github.slavikjunior.syncclip.core.datastore.AppSettingsStore
import io.github.slavikjunior.syncclip.core.datastore.ClipboardSettings
import io.github.slavikjunior.syncclip.core.datastore.ClipboardSettingsStore
import io.github.slavikjunior.syncclip.core.platform.AppLog
import io.github.slavikjunior.syncclip.core.platform.ignoreFailure
import io.github.slavikjunior.syncclip.feature.history.impl.domain.model.HistoryEntry
import io.github.slavikjunior.syncclip.feature.history.impl.domain.model.HistoryEntryType
import io.github.slavikjunior.syncclip.feature.history.impl.domain.repository.HistoryRepository
import io.github.slavikjunior.syncclip.shared.model.Device
import io.github.slavikjunior.syncclip.shared.model.DeviceDirectory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Clock
import syncclip.feature.history.impl.generated.resources.Res
import syncclip.feature.history.impl.generated.resources.history_copied
import syncclip.feature.history.impl.generated.resources.history_copy_failed
import syncclip.feature.history.impl.generated.resources.history_load_failed
import syncclip.feature.history.impl.generated.resources.history_send_empty
import syncclip.feature.history.impl.generated.resources.history_send_no_devices
import syncclip.feature.history.impl.generated.resources.history_send_offline
import syncclip.feature.history.impl.generated.resources.history_unpin_first
import syncclip.feature.history.impl.generated.resources.history_sent

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
internal class HistoryViewModel(
    private val repository: HistoryRepository,
    private val deviceDirectory: DeviceDirectory? = null,
    private val settings: ClipboardSettingsStore? = null,
    private val gateway: ClipboardGateway? = null,
    private val sender: TargetedClipboardSender? = null,
    private val appSettings: AppSettingsStore? = null,
) : ViewModel() {

    private val _state = MutableStateFlow(HistoryUiState(isLoading = true))
    val state: StateFlow<HistoryUiState> = _state.asStateFlow()

    private val _effect = Channel<HistoryEffect>(Channel.BUFFERED)
    val effect: Flow<HistoryEffect> =
        _effect.receiveAsFlow().onEach {
            AppLog.d(SECTION, "effect", "type" to it::class.simpleName)
        }

    private val _query = MutableStateFlow("")
    private val _filter = MutableStateFlow(HistoryFilter.ALL)
    private val _categoryId = MutableStateFlow<String?>(null)

    /**
     * Сколько строк БД уже прочитано. Пагинация идёт по строкам, а не по
     * видимым записям: фильтр по типу скрывает часть строк, и offset по
     * `entries.size` возвращал бы те же страницы снова и снова.
     */
    private var consumedRows: Int = 0
    private var hasMoreRows: Boolean = true

    /**
     * Номер набора фильтров. `LoadNextPage` читает страницу асинхронно; если за
     * это время пользователь сменил запрос/фильтр/категорию, страница чужого
     * запроса не должна дописаться в список.
     */
    private var requestGeneration: Int = 0

    init {
        AppLog.d(SECTION, "created")
        state.onEach { snapshot ->
            // Текст записей и поиска не логируем: только размеры и счётчики.
            val dialog = snapshot.sendDialog
            AppLog.state(
                SECTION,
                "ui",
                "entries" to snapshot.entries.size,
                "query" to AppLog.length(snapshot.query),
                "filter" to snapshot.filter,
                "categories" to snapshot.categories.size,
                "category" to snapshot.selectedCategoryId,
                "privacy" to snapshot.privacyMode,
                "selected" to snapshot.selectedEntryId,
                "total" to snapshot.totalCount,
                "loading" to snapshot.isLoading,
                "loadingMore" to snapshot.isLoadingMore,
                "hasMore" to snapshot.hasMore,
                "error" to (snapshot.error != null),
                "sendTargets" to (dialog?.targets?.size ?: 0),
                "sendSelected" to (dialog?.selectedIds?.size ?: 0),
                "sendLoading" to (dialog?.isLoading ?: false),
                "sendSending" to (dialog?.isSending ?: false),
                "sendText" to AppLog.length(dialog?.text),
            )
        }.launchIn(viewModelScope)
        // Сначала показываем прошлый снимок первого экрана из ОЗУ (NFR < 50 мс),
        // затем Room присылает актуальную страницу и заменяет его.
        viewModelScope.launch { showCachedPage() }

        viewModelScope.launch {
            _query
                .debounce(SEARCH_DEBOUNCE_MS)
                .distinctUntilChanged()
                .combine(_filter) { query, filter -> query to filter }
                .combine(_categoryId) { (query, filter), categoryId ->
                    Triple(query, filter, categoryId)
                }
                .distinctUntilChanged()
                .flatMapLatest { (query, filter, categoryId) ->
                    repository.observePage(query, categoryId, PAGE_SIZE, 0)
                        // Сбой чтения (повреждённая БД, нет места) не должен
                        // ни ронять коллектор, ни оставлять скелет на экране.
                        // `page = null` — сигнал ошибки, а не «история пуста».
                        .map<List<HistoryEntry>, List<HistoryEntry>?> { it }
                        .catch { emit(null) }
                        .map { page -> PageResult(query, filter, categoryId, page) }
                }
                .collect { result ->
                    val page = result.page
                    if (page == null) {
                        AppLog.w(
                            SECTION,
                            "page load failed",
                            "filter" to result.filter,
                            "category" to result.categoryId,
                            "query" to AppLog.length(result.query),
                        )
                        _state.update {
                            it.copy(
                                isLoading = false,
                                isLoadingMore = false,
                                error = Res.string.history_load_failed,
                            )
                        }
                        return@collect
                    }
                    val devices = loadDevices()
                    val entries = page
                        .map { entry -> entry.toUi(devices[entry.sourceDeviceId]) }
                        .filter { entry -> result.filter.matches(entry) }
                    // Запрос выполняется до update: `update` перезапускает лямбду
                    // при конкурентной записи, и suspend-вызов внутри неё
                    // выполнялся бы несколько раз. Сбой подсчёта не критичен:
                    // показываем 0 вместо падения экрана.
                    val totalCount = runCatching {
                        if (result.categoryId == null) {
                            repository.count(result.query)
                        } else {
                            repository.countInCategory(result.categoryId)
                        }
                    }.getOrDefault(0)
                    // Первая страница всегда читается с offset = 0: следующая
                    // начинается ровно за ней.
                    consumedRows = page.size
                    hasMoreRows = page.size == PAGE_SIZE
                    val more = hasMoreRows && consumedRows < totalCount
                    AppLog.d(
                        SECTION,
                        "page loaded",
                        "rows" to page.size,
                        "visible" to entries.size,
                        "total" to totalCount,
                        "hasMore" to more,
                        "filter" to result.filter,
                        "category" to result.categoryId,
                        "query" to AppLog.length(result.query),
                    )
                    _state.update { current ->
                        current.copy(
                            entries = entries,
                            totalCount = totalCount,
                            hasMore = more,
                            isLoading = false,
                            error = null,
                        )
                    }
                }
        }

        // US-023: категории и US-027: режим конфиденциальности живут в
        // настройках; сбой чтения не должен ломать историю.
        viewModelScope.launch {
            repository.observeCategories()
                .catch { emit(emptyList()) }
                .collect { categories ->
                    AppLog.d(SECTION, "categories changed", "count" to categories.size)
                    _state.update { it.copy(categories = categories) }
                }
        }
        viewModelScope.launch {
            val store = appSettings ?: return@launch
            store.state
                .catch { emit(AppSettings()) }
                .collect { settings ->
                    _state.update { it.copy(privacyMode = settings.privacyMode) }
                }
        }
    }

    /**
     * Заполняет экран из кэша, только если Room ещё ничего не прислал: иначе
     * устаревший снимок перезаписал бы актуальные данные и остался бы на экране
     * до следующего изменения в БД.
     */
    private suspend fun showCachedPage() {
        if (!_state.value.isLoading) {
            AppLog.v(SECTION, "cached page skipped: not loading")
            return
        }
        val cached = repository.cachedFirstPage(PAGE_SIZE)
        if (cached == null) {
            AppLog.v(SECTION, "cached page empty")
            return
        }
        AppLog.d(SECTION, "cached page shown", "rows" to cached.size)
        val devices = loadDevices()
        val entries = cached.map { entry -> entry.toUi(devices[entry.sourceDeviceId]) }
        _state.update { current ->
            if (current.isLoading && current.entries.isEmpty()) {
                current.copy(
                    entries = entries.filter { entry -> current.filter.matches(entry) },
                    // totalCount ещё неизвестен: не показываем «N из 0», пока Room не ответит.
                    totalCount = current.totalCount.coerceAtLeast(entries.size),
                )
            } else {
                current
            }
        }
    }

    fun handleIntent(intent: HistoryIntent) {
        AppLog.d(SECTION, "intent", "type" to intent::class.simpleName)
        when (intent) {
            HistoryIntent.Load -> onLoad()
            is HistoryIntent.QueryChanged -> onQueryChanged(intent.query)
            is HistoryIntent.SetFilter -> onFilterChanged(intent.filter)
            is HistoryIntent.SetCategory -> onCategoryChanged(intent.categoryId)
            HistoryIntent.ClearQuery -> onQueryChanged("")
            HistoryIntent.LoadNextPage -> onLoadNextPage()
            is HistoryIntent.Select -> onSelect(intent.id, intent.navigate)
            is HistoryIntent.TogglePin -> onTogglePin(intent.id)
            is HistoryIntent.ToggleFavorite -> onToggleFavorite(intent.id)
            is HistoryIntent.CopyToClipboard -> onCopy(intent.id)
            is HistoryIntent.Delete -> onDelete(intent.id)
            is HistoryIntent.Restore -> onRestore(intent.entry)
            HistoryIntent.DismissError -> _state.update { it.copy(error = null) }
            is HistoryIntent.OpenSendTargets -> openSendTargets(intent.entryId)
            HistoryIntent.DismissSendTargets -> _state.update { it.copy(sendDialog = null) }
            is HistoryIntent.ToggleSendTarget -> toggleSendTarget(intent.deviceId)
            HistoryIntent.ConfirmSend -> confirmSend()
        }
    }

    private fun onLoad() {
        viewModelScope.launch {
            val nowMillis = Clock.System.now().toEpochMilliseconds()
            // US-021: просроченные чувствительные записи удаляются при открытии
            // экрана — отдельного планировщика нет, а данные не копятся.
            ignoreFailure("HistoryViewModel.clearExpiredSensitive") {
                repository.clearExpiredSensitive(nowMillis)
            }
            // FR-4.3: лимиты берутся из настроек; без них — значения паспорта.
            val limits = settings?.current() ?: ClipboardSettings()
            val cutoff = nowMillis - limits.ttlHours * 60L * 60L * 1000L
            AppLog.d(
                SECTION,
                "maintenance",
                "maxEntries" to limits.maxEntries,
                "ttlHours" to limits.ttlHours,
                "now" to nowMillis,
            )
            // Вытеснение — обслуживание истории: его сбой не должен ронять экран.
            ignoreFailure("HistoryViewModel.evictExpired") {
                repository.evictExpired(cutoff, limits.maxEntries)
            }
        }
    }

    private fun onQueryChanged(value: String) {
        requestGeneration++
        consumedRows = 0
        hasMoreRows = true
        AppLog.d(SECTION, "query changed", "query" to AppLog.length(value), "generation" to requestGeneration)
        _state.update {
            it.copy(query = value, isLoading = true, entries = emptyList(), hasMore = false)
        }
        _query.update { value }
    }

    private fun onFilterChanged(filter: HistoryFilter) {
        requestGeneration++
        consumedRows = 0
        hasMoreRows = true
        AppLog.d(SECTION, "filter changed", "filter" to filter, "generation" to requestGeneration)
        _state.update { it.copy(filter = filter, isLoading = true, hasMore = false) }
        _filter.update { filter }
    }

    private fun onCategoryChanged(categoryId: String?) {
        requestGeneration++
        consumedRows = 0
        hasMoreRows = true
        AppLog.d(SECTION, "category changed", "category" to categoryId, "generation" to requestGeneration)
        _state.update {
            it.copy(selectedCategoryId = categoryId, isLoading = true, hasMore = false)
        }
        _categoryId.update { categoryId }
    }

    private fun onLoadNextPage() {
        viewModelScope.launch {
            val current = _state.value
            // Конец списка определяется прочитанными строками, а не числом
            // видимых записей: фильтр по типу прячет часть страницы.
            if (current.isLoadingMore || !hasMoreRows) {
                AppLog.v(SECTION, "next page skipped", "loadingMore" to current.isLoadingMore, "hasMoreRows" to hasMoreRows)
                return@launch
            }
            if (consumedRows >= current.totalCount) {
                AppLog.v(SECTION, "next page skipped: no more rows", "consumed" to consumedRows, "total" to current.totalCount)
                return@launch
            }
            val generation = requestGeneration
            _state.update { it.copy(isLoadingMore = true) }
            val offset = consumedRows
            // Ошибка чтения не должна ни ронять экран, ни оставлять его в
            // состоянии «грузится»: иначе кнопка «загрузить ещё» мертва до
            // перезапуска, а исключение уходит в viewModelScope.
            val next = runCatching {
                repository.observePage(
                    current.query,
                    current.selectedCategoryId,
                    PAGE_SIZE,
                    offset,
                ).first()
            }.getOrNull()
            if (next == null || generation != requestGeneration) {
                AppLog.w(
                    SECTION,
                    "next page discarded",
                    "failed" to (next == null),
                    "staleGeneration" to (generation != requestGeneration),
                    "offset" to offset,
                )
                _state.update { it.copy(isLoadingMore = false) }
                return@launch
            }
            consumedRows = offset + next.size
            hasMoreRows = next.size == PAGE_SIZE
            val more = hasMoreRows && consumedRows < current.totalCount
            val devices = loadDevices()
            val entries = next
                .map { entry -> entry.toUi(devices[entry.sourceDeviceId]) }
                .filter { entry -> current.filter.matches(entry) }
            AppLog.d(
                SECTION,
                "next page loaded",
                "rows" to next.size,
                "visible" to entries.size,
                "offset" to offset,
                "consumed" to consumedRows,
                "hasMore" to more,
            )
            _state.update { state ->
                state.copy(
                    entries = (state.entries + entries).distinctBy { it.id },
                    isLoadingMore = false,
                    hasMore = more,
                )
            }
        }
    }

    private fun onSelect(id: String, navigate: Boolean) {
        AppLog.d(SECTION, "select", "entry" to id, "navigate" to navigate)
        _state.update { it.copy(selectedEntryId = id) }
        if (navigate) {
            viewModelScope.launch { _effect.send(HistoryEffect.NavigateToDetail(id)) }
        }
    }

    private fun onTogglePin(id: String) {
        viewModelScope.launch {
            val entry = _state.value.entries.firstOrNull { it.id == id }
            if (entry == null) {
                AppLog.w(SECTION, "togglePin ignored: entry not in list", "entry" to id)
                return@launch
            }
            val pinned = !entry.isPinned
            // Сбой записи — состояние не меняем: список остаётся правдой БД.
            if (runCatching { repository.setPinned(id, pinned) }.isFailure) {
                AppLog.w(SECTION, "togglePin failed", "entry" to id, "pinned" to pinned)
                return@launch
            }
            AppLog.i(SECTION, "togglePin", "entry" to id, "pinned" to pinned)
            _state.update { state ->
                val updated = state.entries.map {
                    if (it.id == id) it.copy(isPinned = pinned) else it
                }
                state.copy(entries = updated.filter { state.filter.matches(it) })
            }
        }
    }

    private fun onToggleFavorite(id: String) {
        viewModelScope.launch {
            val entry = _state.value.entries.firstOrNull { it.id == id }
            if (entry == null) {
                AppLog.w(SECTION, "toggleFavorite ignored: entry not in list", "entry" to id)
                return@launch
            }
            val favorite = !entry.isFavorite
            if (runCatching { repository.setFavorite(id, favorite) }.isFailure) {
                AppLog.w(SECTION, "toggleFavorite failed", "entry" to id, "favorite" to favorite)
                return@launch
            }
            AppLog.i(SECTION, "toggleFavorite", "entry" to id, "favorite" to favorite)
            _state.update { state ->
                val updated = state.entries.map {
                    if (it.id == id) it.copy(isFavorite = favorite) else it
                }
                state.copy(entries = updated.filter { state.filter.matches(it) })
            }
        }
    }

    private fun onCopy(id: String) {
        viewModelScope.launch {
            val entry = _state.value.entries.firstOrNull { it.id == id }
            if (entry == null) {
                AppLog.w(SECTION, "copy ignored: entry not in list", "entry" to id)
                return@launch
            }
            val target = gateway
            if (target == null) {
                AppLog.w(SECTION, "copy ignored: clipboard gateway missing")
                return@launch
            }
            val copied = runCatching { target.insert(entry.text) }.isSuccess
            AppLog.i(SECTION, "copy", "entry" to id, "text" to AppLog.fingerprint(entry.text), "copied" to copied)
            _effect.send(
                HistoryEffect.ShowMessage(
                    if (copied) Res.string.history_copied else Res.string.history_copy_failed,
                ),
            )
        }
    }

    private fun openSendTargets(entryId: String? = null) {
        viewModelScope.launch {
            // Снимок текста: выбранная запись или текущий буфер в момент
            // подтверждения (буфер читаем позже, при отправке).
            val entryText = entryId
                ?.let { id -> _state.value.entries.firstOrNull { entry -> entry.id == id } }
                ?.text
            AppLog.d(SECTION, "openSendTargets", "entry" to entryId, "text" to AppLog.fingerprint(entryText))
            _state.update {
                it.copy(sendDialog = SendDialogUiState(isLoading = true, text = entryText))
            }
            val devices = runCatching { deviceDirectory?.devices() }.getOrNull().orEmpty()
            // Себе отправлять нечего: пакет вернётся эхом и будет отброшен.
            val targets = devices
                .filterNot { device -> device.isCurrent }
                .map { device -> SendTargetUi(device.id, device.name, device.icon) }
            if (targets.isEmpty()) {
                AppLog.w(SECTION, "openSendTargets: no other devices", "devices" to devices.size)
                _state.update { it.copy(sendDialog = null) }
                _effect.send(HistoryEffect.ShowMessage(Res.string.history_send_no_devices))
                return@launch
            }
            AppLog.d(SECTION, "openSendTargets ready", "targets" to targets.size)
            _state.update {
                it.copy(
                    sendDialog = SendDialogUiState(
                        targets = targets,
                        // По умолчанию выбраны все устройства (US-016).
                        selectedIds = targets.map { target -> target.id }.toSet(),
                        text = entryText,
                    ),
                )
            }
        }
    }

    private fun toggleSendTarget(deviceId: String) {
        _state.update { current ->
            val dialog = current.sendDialog ?: return@update current
            if (dialog.targets.none { target -> target.id == deviceId }) return@update current
            val selected = if (deviceId in dialog.selectedIds) {
                dialog.selectedIds - deviceId
            } else {
                dialog.selectedIds + deviceId
            }
            AppLog.d(SECTION, "toggleSendTarget", "device" to deviceId, "selected" to (deviceId in selected), "total" to selected.size)
            current.copy(sendDialog = dialog.copy(selectedIds = selected))
        }
    }

    private fun confirmSend() {
        viewModelScope.launch {
            val dialog = _state.value.sendDialog
            if (dialog == null) {
                AppLog.w(SECTION, "confirmSend ignored: dialog closed")
                return@launch
            }
            if (!dialog.canSend) {
                AppLog.w(SECTION, "confirmSend ignored: cannot send", "selected" to dialog.selectedIds.size)
                return@launch
            }
            _state.update { it.copy(sendDialog = dialog.copy(isSending = true)) }
            val text = dialog.text
                ?: runCatching { gateway?.currentText() }.getOrNull()
            if (text.isNullOrBlank()) {
                AppLog.w(SECTION, "confirmSend: empty text")
                closeSendDialog(Res.string.history_send_empty)
                return@launch
            }
            val result = sender?.send(text, dialog.selectedIds.toList())
                ?: TargetedSendResult.Offline
            AppLog.i(
                SECTION,
                "confirmSend result",
                "result" to result,
                "targets" to dialog.selectedIds.size,
                "text" to AppLog.fingerprint(text),
            )
            when (result) {
                TargetedSendResult.Queued -> closeSendDialog(Res.string.history_sent)
                TargetedSendResult.Offline -> closeSendDialog(Res.string.history_send_offline)
                TargetedSendResult.Empty -> closeSendDialog(Res.string.history_send_empty)
            }
        }
    }

    private suspend fun closeSendDialog(message: org.jetbrains.compose.resources.StringResource) {
        _state.update { it.copy(sendDialog = null) }
        _effect.send(HistoryEffect.ShowMessage(message))
    }

    private fun onDelete(id: String) {
        viewModelScope.launch {
            val entry = _state.value.entries.firstOrNull { it.id == id }
            if (entry == null) {
                AppLog.w(SECTION, "delete ignored: entry not in list", "entry" to id)
                return@launch
            }
            // Закреплённую запись удалять нельзя: вместо тихого «ничего не
            // произошло» объясняем, что делать.
            if (entry.isPinned) {
                AppLog.i(SECTION, "delete ignored: entry pinned", "entry" to id)
                _effect.send(HistoryEffect.ShowMessage(Res.string.history_unpin_first))
                return@launch
            }
            if (runCatching { repository.delete(id) }.isFailure) {
                AppLog.w(SECTION, "delete failed", "entry" to id)
                return@launch
            }
            AppLog.i(SECTION, "delete", "entry" to id, "text" to AppLog.fingerprint(entry.text))
            _state.update { state ->
                state.copy(
                    entries = state.entries.filterNot { it.id == id },
                    selectedEntryId = if (state.selectedEntryId == id) null else state.selectedEntryId,
                )
            }
            _effect.send(HistoryEffect.ShowUndo(entry))
        }
    }

    private fun onRestore(entry: HistoryEntryUi) {
        viewModelScope.launch {
            if (runCatching { repository.restore(entry.toDomain()) }.isFailure) {
                AppLog.w(SECTION, "restore failed", "entry" to entry.id)
                return@launch
            }
            AppLog.i(SECTION, "restore", "entry" to entry.id)
            _state.update { state ->
                state.copy(
                    entries = (listOf(entry) + state.entries)
                        .distinctBy { it.id }
                        .filter { state.filter.matches(it) },
                )
            }
        }
    }

    private suspend fun loadDevices(): Map<String, Device> {
        val directory = deviceDirectory ?: return emptyMap()
        return directory.devices().associateBy { device -> device.id }
    }

    private fun HistoryEntry.toUi(device: Device?): HistoryEntryUi = HistoryEntryUi(
        id = id,
        text = text,
        timestampMillis = timestampMillis,
        sourceDeviceId = sourceDeviceId,
        isPinned = isPinned,
        sourceDeviceName = device?.name,
        sourceIcon = device?.icon,
        type = HistoryEntryType.fromText(text),
        isFavorite = isFavorite,
        expiresAtMillis = expiresAtMillis,
    )

    private fun HistoryEntryUi.toDomain(): HistoryEntry = HistoryEntry(
        id = id,
        text = text,
        timestampMillis = timestampMillis,
        sourceDeviceId = sourceDeviceId,
        isPinned = isPinned,
        isFavorite = isFavorite,
        expiresAtMillis = expiresAtMillis,
    )

    private companion object {
        const val SECTION = "HistoryVM"
        const val SEARCH_DEBOUNCE_MS = 300L
        const val PAGE_SIZE = 50
    }
}

/** Снимок первой страницы вместе с фильтрами, которые его запросили. */
private data class PageResult(
    val query: String,
    val filter: HistoryFilter,
    val categoryId: String?,
    /** `null` — чтение из БД упало; это ошибка, а не пустая история. */
    val page: List<HistoryEntry>?,
)
