package io.github.slavikjunior.syncclip.feature.history.impl.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import io.github.slavikjunior.syncclip.core.designsystem.adaptive.isWideWindow
import io.github.slavikjunior.syncclip.core.designsystem.component.ClipboardCard
import io.github.slavikjunior.syncclip.core.designsystem.component.EmptyState
import io.github.slavikjunior.syncclip.core.designsystem.component.SearchField
import io.github.slavikjunior.syncclip.core.designsystem.component.SectionHeader
import io.github.slavikjunior.syncclip.core.designsystem.component.SyncClipIcon
import io.github.slavikjunior.syncclip.core.designsystem.component.SyncClipIconKind
import io.github.slavikjunior.syncclip.core.designsystem.preview.FormFactorPreviews
import io.github.slavikjunior.syncclip.core.designsystem.theme.LocalSyncClipColors
import io.github.slavikjunior.syncclip.core.designsystem.theme.SyncClipSpacing
import io.github.slavikjunior.syncclip.core.designsystem.theme.SyncClipTheme
import io.github.slavikjunior.syncclip.core.platform.FailureLog
import io.github.slavikjunior.syncclip.feature.history.impl.domain.model.HistoryCategory
import io.github.slavikjunior.syncclip.feature.history.impl.domain.model.HistoryEntryType
import io.github.slavikjunior.syncclip.feature.history.impl.presentation.state.HistoryEntryUi
import io.github.slavikjunior.syncclip.feature.history.impl.presentation.state.HistoryFilter
import io.github.slavikjunior.syncclip.feature.history.impl.presentation.state.HistoryIntent
import io.github.slavikjunior.syncclip.feature.history.impl.presentation.state.HistoryUiState
import io.github.slavikjunior.syncclip.shared.model.DeviceIcon
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import syncclip.feature.history.impl.generated.resources.Res
import syncclip.feature.history.impl.generated.resources.history_count
import syncclip.feature.history.impl.generated.resources.history_delete
import syncclip.feature.history.impl.generated.resources.history_empty
import syncclip.feature.history.impl.generated.resources.history_empty_title
import syncclip.feature.history.impl.generated.resources.history_favorites_empty
import syncclip.feature.history.impl.generated.resources.history_favorites_empty_title
import syncclip.feature.history.impl.generated.resources.history_favorite
import syncclip.feature.history.impl.generated.resources.history_filter_all
import syncclip.feature.history.impl.generated.resources.history_found
import syncclip.feature.history.impl.generated.resources.history_load_failed
import syncclip.feature.history.impl.generated.resources.history_load_more
import syncclip.feature.history.impl.generated.resources.history_pin
import syncclip.feature.history.impl.generated.resources.history_pin_swipe
import syncclip.feature.history.impl.generated.resources.history_recent
import syncclip.feature.history.impl.generated.resources.history_retry
import syncclip.feature.history.impl.generated.resources.history_send
import syncclip.feature.history.impl.generated.resources.history_unfavorite
import syncclip.feature.history.impl.generated.resources.history_search_clear
import syncclip.feature.history.impl.generated.resources.history_search_empty
import syncclip.feature.history.impl.generated.resources.history_search_empty_title
import syncclip.feature.history.impl.generated.resources.history_search_placeholder
import syncclip.feature.history.impl.generated.resources.history_search_shortcut
import syncclip.feature.history.impl.generated.resources.history_subtitle
import syncclip.feature.history.impl.generated.resources.history_title
import syncclip.feature.history.impl.generated.resources.history_unpin
import syncclip.feature.history.impl.generated.resources.history_unpin_swipe
import kotlin.time.Clock

/** Минимальная ширина карточки в адаптивной сетке истории (адаптивный шаг 4). */
private val HistoryCardMinWidth = 300.dp

/** Сколько skeleton-карточек показывать в первой загрузке. */
private const val SKELETON_CARD_COUNT = 3

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HistoryContent(
    state: HistoryUiState,
    onIntent: (HistoryIntent) -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState? = null,
    nowMillis: Long = Clock.System.now().toEpochMilliseconds(),
) {
    Scaffold(
        modifier = modifier,
        // Верхний инсет применяют панели (statusBarsPadding), нижний — каркас
        // навигации: systemBars из Scaffold удвоили бы статус-бар.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { snackbarHostState?.let { SnackbarHost(it) } },
        floatingActionButton = {
            // US-016: отправка текущего буфера на выбранные устройства.
            FloatingActionButton(
                onClick = { onIntent(HistoryIntent.OpenSendTargets(state.selectedEntryId)) },
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ) {
                SyncClipIcon(
                    kind = SyncClipIconKind.SEND,
                    contentDescription = stringResource(Res.string.history_send),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    size = 20.dp,
                )
            }
        },
    ) { padding ->
        Column(modifier = Modifier.padding(padding).fillMaxSize()) {
            val error = state.error
            if (error != null) {
                HistoryErrorBanner(
                    message = stringResource(error),
                    onRetry = { onIntent(HistoryIntent.Load) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            HistoryListPane(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                state = state,
                onIntent = onIntent,
                nowMillis = nowMillis,
            )
        }
    }
    if (state.sendDialog != null) {
        HistorySendDialog(state = state.sendDialog, onIntent = onIntent)
    }
}

/**
 * Ошибка чтения истории. Без явного баннера сбой БД выглядел как «история
 * пуста»: пользователь видел EmptyState и не знал, что можно повторить.
 */
@Composable
private fun HistoryErrorBanner(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onRetry) {
                Text(text = stringResource(Res.string.history_retry))
            }
        }
    }
}

@Composable
private fun HistoryListPane(
    modifier: Modifier,
    state: HistoryUiState,
    onIntent: (HistoryIntent) -> Unit,
    nowMillis: Long,
) {
    val rootFocus = remember { FocusRequester() }
    val searchFocus = remember { FocusRequester() }
    // Delete в поле поиска — это удаление символа, а не записи истории.
    var searchFocused by remember { mutableStateOf(false) }
    // US-026: клавиатурные шорткаты работают, когда фокус внутри экрана.
    // Корень забирает фокус при открытии, поиск — по Ctrl/⌘+F.
    LaunchedEffect(Unit) {
        runCatching { rootFocus.requestFocus() }
            .onFailure { error -> FailureLog.report("HistoryContent.focus", error) }
    }
    Column(
        modifier = modifier
            .statusBarsPadding()
            .focusRequester(rootFocus)
            .focusable()
            .onPreviewKeyEvent { event ->
                handleHistoryShortcut(
                    event = event,
                    state = state,
                    onIntent = onIntent,
                    searchFocused = searchFocused,
                    focusSearch = { searchFocus.requestFocus() },
                )
            }
            .padding(horizontal = SyncClipSpacing.screen),
    ) {
        Spacer(modifier = Modifier.height(SyncClipSpacing.xs))
        HistoryHeader()
        Spacer(modifier = Modifier.height(SyncClipSpacing.md))
        SearchField(
            value = state.query,
            onValueChange = { query -> onIntent(HistoryIntent.QueryChanged(query)) },
            placeholder = stringResource(Res.string.history_search_placeholder),
            onClear = { onIntent(HistoryIntent.ClearQuery) },
            clearContentDescription = stringResource(Res.string.history_search_clear),
            // Подсказка хоткея нужна на Desktop; на панели list-detail она
            // дублировалась бы, поэтому показываем только на широком окне.
            shortcutHint = if (currentWindowAdaptiveInfoV2().windowSizeClass.isWideWindow()) {
                stringResource(Res.string.history_search_shortcut)
            } else {
                null
            },
            focusRequester = searchFocus,
            onFocusChanged = { focused -> searchFocused = focused },
        )
        Spacer(modifier = Modifier.height(SyncClipSpacing.md))
        HistoryFilterChips(
            selected = state.filter,
            onSelect = { filter -> onIntent(HistoryIntent.SetFilter(filter)) },
        )
        if (state.categories.isNotEmpty()) {
            Spacer(modifier = Modifier.height(SyncClipSpacing.sm))
            HistoryCategoryChips(
                categories = state.categories,
                selectedId = state.selectedCategoryId,
                onSelect = { id -> onIntent(HistoryIntent.SetCategory(id)) },
            )
        }
        Spacer(modifier = Modifier.height(SyncClipSpacing.lg))
        val trailing = if (state.filter == HistoryFilter.ALL) {
            stringResource(Res.string.history_count, state.entries.size, state.totalCount)
        } else {
            stringResource(Res.string.history_found, state.entries.size)
        }
        SectionHeader(
            title = stringResource(Res.string.history_recent),
            trailing = trailing,
        )
        Spacer(modifier = Modifier.height(SyncClipSpacing.sm))
        HistoryList(
            modifier = Modifier.weight(1f),
            state = state,
            onIntent = onIntent,
            nowMillis = nowMillis,
        )
    }
}

@Composable
private fun HistoryHeader() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(Res.string.history_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = stringResource(Res.string.history_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        SyncBadge()
    }
}

@Composable
private fun SyncBadge() {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.size(40.dp),
        shape = MaterialTheme.shapes.medium,
        color = scheme.surface,
        border = BorderStroke(1.dp, scheme.outlineVariant),
    ) {
        Box(contentAlignment = Alignment.Center) {
            SyncClipIcon(
                kind = SyncClipIconKind.SYNC,
                contentDescription = null,
                tint = scheme.primary,
                size = 20.dp,
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(LocalSyncClipColors.current.online),
            )
        }
    }
}

@Composable
private fun HistoryFilterChips(
    selected: HistoryFilter,
    onSelect: (HistoryFilter) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        HistoryFilter.entries.forEach { filter ->
            FilterChip(
                selected = filter == selected,
                onClick = { onSelect(filter) },
                label = {
                    Text(
                        text = HistoryFilterLabel(filter),
                        style = MaterialTheme.typography.labelMedium,
                    )
                },
                leadingIcon = when (filter) {
                    HistoryFilter.PINNED -> {
                        {
                            SyncClipIcon(
                                kind = SyncClipIconKind.PIN,
                                contentDescription = null,
                                size = 13.dp,
                            )
                        }
                    }

                    HistoryFilter.FAVORITES -> {
                        {
                            SyncClipIcon(
                                kind = SyncClipIconKind.STAR,
                                contentDescription = null,
                                size = 13.dp,
                            )
                        }
                    }

                    else -> null
                },
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = scheme.surface,
                    labelColor = scheme.onSurfaceVariant,
                    selectedContainerColor = scheme.primaryContainer,
                    selectedLabelColor = scheme.onPrimaryContainer,
                    selectedLeadingIconColor = scheme.onPrimaryContainer,
                ),
            )
        }
    }
}

@Composable
private fun HistoryCategoryChips(
    categories: List<HistoryCategory>,
    selectedId: String?,
    onSelect: (String?) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        FilterChip(
            selected = selectedId == null,
            onClick = { onSelect(null) },
            label = {
                Text(
                    text = stringResource(Res.string.history_filter_all),
                    style = MaterialTheme.typography.labelMedium,
                )
            },
            colors = FilterChipDefaults.filterChipColors(
                containerColor = scheme.surface,
                labelColor = scheme.onSurfaceVariant,
                selectedContainerColor = scheme.primaryContainer,
                selectedLabelColor = scheme.onPrimaryContainer,
            ),
        )
        categories.forEach { category ->
            val selected = category.id == selectedId
            FilterChip(
                selected = selected,
                onClick = { onSelect(if (selected) null else category.id) },
                label = {
                    Text(
                        text = category.name,
                        style = MaterialTheme.typography.labelMedium,
                    )
                },
                leadingIcon = {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(Color(category.color)),
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = scheme.surface,
                    labelColor = scheme.onSurfaceVariant,
                    selectedContainerColor = scheme.primaryContainer,
                    selectedLabelColor = scheme.onPrimaryContainer,
                ),
            )
        }
    }
}

@Composable
private fun HistoryList(
    modifier: Modifier,
    state: HistoryUiState,
    onIntent: (HistoryIntent) -> Unit,
    nowMillis: Long,
) {
    when {
        state.isLoading && state.entries.isEmpty() -> {
            HistorySkeletonList(modifier = modifier)
        }

        state.entries.isEmpty() -> {
            Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                val isSearch = state.query.isNotBlank()
                val isFavorites = state.filter == HistoryFilter.FAVORITES
                EmptyState(
                    title = stringResource(
                        when {
                            isSearch -> Res.string.history_search_empty_title
                            isFavorites -> Res.string.history_favorites_empty_title
                            else -> Res.string.history_empty_title
                        },
                    ),
                    message = stringResource(
                        when {
                            isSearch -> Res.string.history_search_empty
                            isFavorites -> Res.string.history_favorites_empty
                            else -> Res.string.history_empty
                        },
                    ),
                    icon = when {
                        isSearch -> SyncClipIconKind.SEARCH
                        isFavorites -> SyncClipIconKind.STAR
                        else -> SyncClipIconKind.HISTORY
                    },
                )
            }
        }

        else -> {
            // Адаптивный шаг 4: на широких окнах карточки идут в несколько
            // колонок; в COMPACT и в узкой левой панели двухпанельного режима
            // остаётся одна колонка.
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = HistoryCardMinWidth),
                modifier = modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = SyncClipSpacing.lg),
                horizontalArrangement = Arrangement.spacedBy(SyncClipSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(SyncClipSpacing.sm),
            ) {
                items(
                    items = state.entries,
                    key = { entry -> entry.id },
                    contentType = { "history_entry" },
                ) { entry ->
                    HistoryEntryRow(
                        entry = entry,
                        query = state.query,
                        privacyMode = state.privacyMode,
                        // Выбранная запись — та, что сейчас открыта в детали.
                        isSelected = entry.id == state.selectedEntryId,
                        nowMillis = nowMillis,
                        onIntent = onIntent,
                    )
                }
                if (state.isLoadingMore) {
                    item(
                        key = "loading_more",
                        contentType = "progress",
                        span = { GridItemSpan(maxLineSpan) },
                    ) {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(SyncClipSpacing.md),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                }
                if (state.hasMore) {
                    item(
                        key = "load_more",
                        contentType = "action",
                        span = { GridItemSpan(maxLineSpan) },
                    ) {
                        TextButton(
                            onClick = { onIntent(HistoryIntent.LoadNextPage) },
                            enabled = !state.isLoadingMore,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(text = stringResource(Res.string.history_load_more))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HistoryEntryRow(
    entry: HistoryEntryUi,
    query: String,
    privacyMode: Boolean,
    isSelected: Boolean,
    nowMillis: Long,
    onIntent: (HistoryIntent) -> Unit,
) {
    // US-027: в режиме конфиденциальности текст скрыт, а клик показывает его
    // на 3 секунды. Навигация в деталь — только по уже раскрытой карточке,
    // иначе «показать» и «открыть» конкурировали бы за один тап.
    var revealed by remember(entry.id) { mutableStateOf(false) }
    val hidden = privacyMode && !revealed
    LaunchedEffect(revealed, entry.id) {
        if (revealed) {
            delay(PRIVACY_REVEAL_MS)
            revealed = false
        }
    }
    val deleteLabel = stringResource(Res.string.history_delete)
    val pinLabel = stringResource(
        if (entry.isPinned) Res.string.history_unpin_swipe else Res.string.history_pin_swipe,
    )
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            when {
                // US-019: полный свайп вправо — закрепление. Возврат `false`
                // оставляет карточку в списке: закрепление не удаляет запись.
                value == SwipeToDismissBoxValue.StartToEnd -> {
                    onIntent(HistoryIntent.TogglePin(entry.id))
                    false
                }

                value == SwipeToDismissBoxValue.EndToStart && !entry.isPinned -> {
                    onIntent(HistoryIntent.Delete(entry.id))
                    true
                }

                else -> false
            }
        },
    )
    val swipingToPin = dismissState.dismissDirection == SwipeToDismissBoxValue.StartToEnd
    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = true,
        enableDismissFromEndToStart = !entry.isPinned,
        backgroundContent = {
            val background = if (swipingToPin) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.errorContainer
            }
            val content = if (swipingToPin) {
                MaterialTheme.colorScheme.onSecondaryContainer
            } else {
                MaterialTheme.colorScheme.onErrorContainer
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(MaterialTheme.shapes.large)
                    .background(background)
                    .padding(SyncClipSpacing.lg),
                contentAlignment = if (swipingToPin) Alignment.CenterStart else Alignment.CenterEnd,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(SyncClipSpacing.sm),
                ) {
                    if (swipingToPin) {
                        SyncClipIcon(
                            kind = SyncClipIconKind.PIN,
                            contentDescription = null,
                            tint = content,
                            size = 16.dp,
                        )
                    }
                    Text(
                        text = if (swipingToPin) pinLabel else deleteLabel,
                        color = content,
                    )
                }
            }
        },
        content = {
            val highlightColor = MaterialTheme.colorScheme.tertiaryContainer
            // Подсветка строится на каждый рекомпоз карточки (скролл, тема):
            // remember по входным данным убирает лишние аллокации AnnotatedString.
            val displayedText = remember(entry.text, query, hidden, highlightColor) {
                if (hidden) {
                    AnnotatedString(PrivacyMask.mask(entry.text))
                } else {
                    HighlightText(text = entry.text, query = query, color = highlightColor)
                }
            }
            ClipboardCard(
                text = displayedText,
                type = entry.type.toClipboardCardType(),
                typeLabel = HistoryTypeLabel(entry.type),
                sourceLabel = HistorySourceLabel(entry),
                sourceIcon = entry.sourceIcon.toSyncClipIcon(),
                timeLabel = HistoryTimeLabel(entry.timestampMillis, nowMillis),
                badgeLabel = HistoryExpiryLabel(entry.expiresAtMillis, nowMillis),
                isPinned = entry.isPinned,
                isFavorite = entry.isFavorite,
                isSelected = isSelected,
                // Клик всегда открывает деталь: на широком окне её показывает
                // detail-pane той же сцены, на узком — отдельный экран.
                onClick = {
                    if (hidden) {
                        revealed = true
                    } else {
                        onIntent(HistoryIntent.Select(entry.id, navigate = true))
                    }
                },
                // US-020: двойной тап копирует текст в системный буфер.
                onDoubleClick = { onIntent(HistoryIntent.CopyToClipboard(entry.id)) },
                onPinClick = { onIntent(HistoryIntent.TogglePin(entry.id)) },
                pinContentDescription = stringResource(
                    if (entry.isPinned) {
                        Res.string.history_unpin
                    } else {
                        Res.string.history_pin
                    },
                ),
                // US-017: звезда избранного.
                onFavoriteClick = { onIntent(HistoryIntent.ToggleFavorite(entry.id)) },
                favoriteContentDescription = stringResource(
                    if (entry.isFavorite) {
                        Res.string.history_unfavorite
                    } else {
                        Res.string.history_favorite
                    },
                ),
            )
        },
    )
}

/** Сколько текст остаётся видимым после тапа в privacy mode (US-027). */
private const val PRIVACY_REVEAL_MS = 3_000L

/** US-026: Ctrl/⌘+1…9 копируют N-ю запись списка. */
private val DIGIT_KEYS: List<Key> = listOf(
    Key.One,
    Key.Two,
    Key.Three,
    Key.Four,
    Key.Five,
    Key.Six,
    Key.Seven,
    Key.Eight,
    Key.Nine,
)

/**
 * US-026: горячие клавиши внутри приложения.
 *
 * Глобальный `Ctrl/Cmd+Shift+V` живёт в `:app:desktopApp` (окно может быть
 * скрыто), а эти комбинации работают, пока фокус внутри экрана истории.
 */
private fun handleHistoryShortcut(
    event: KeyEvent,
    state: HistoryUiState,
    onIntent: (HistoryIntent) -> Unit,
    searchFocused: Boolean,
    focusSearch: () -> Unit,
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val modifier = event.isCtrlPressed || event.isMetaPressed
    val selectedId = state.selectedEntryId ?: state.entries.firstOrNull()?.id
    return when {
        modifier && (event.key == Key.F || event.key == Key.K) -> {
            focusSearch()
            true
        }

        modifier && event.key == Key.P -> {
            selectedId?.let { onIntent(HistoryIntent.TogglePin(it)) }
            selectedId != null
        }

        modifier -> {
            val index = DIGIT_KEYS.indexOf(event.key)
            val entry = state.entries.getOrNull(index)
            if (index >= 0 && entry != null) {
                onIntent(HistoryIntent.CopyToClipboard(entry.id))
                true
            } else {
                false
            }
        }

        event.key == Key.Delete && selectedId != null && !searchFocused -> {
            onIntent(HistoryIntent.Delete(selectedId))
            true
        }

        event.key == Key.Escape && state.query.isNotEmpty() -> {
            onIntent(HistoryIntent.ClearQuery)
            true
        }

        else -> false
    }
}

@Composable
private fun HistorySkeletonList(modifier: Modifier) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = HistoryCardMinWidth),
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(SyncClipSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(SyncClipSpacing.sm),
    ) {
        items(count = SKELETON_CARD_COUNT, contentType = { "skeleton" }) {
            HistorySkeletonCard()
        }
    }
}

@Composable
private fun HistorySkeletonCard() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Column(
            modifier = Modifier.padding(SyncClipSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(SyncClipSpacing.sm),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.35f)
                    .height(12.dp)
                    .clip(MaterialTheme.shapes.extraSmall)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(16.dp)
                    .clip(MaterialTheme.shapes.extraSmall)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.7f)
                    .height(16.dp)
                    .clip(MaterialTheme.shapes.extraSmall)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
        }
    }
}

@FormFactorPreviews
@Composable
private fun HistoryContentPreview() {
    val now = Clock.System.now().toEpochMilliseconds()
    SyncClipTheme {
        HistoryContent(
            state = HistoryUiState(
                entries = listOf(
                    HistoryEntryUi(
                        id = "1",
                        text = "github.com/JetBrains/compose-multiplatform",
                        timestampMillis = now - 2 * 60_000L,
                        sourceDeviceId = "mac",
                        isPinned = true,
                        sourceDeviceName = "MacBook Pro",
                        sourceIcon = DeviceIcon.LAPTOP,
                        type = HistoryEntryType.LINK,
                    ),
                    HistoryEntryUi(
                        id = "2",
                        text = "Check Room migrations on iOS before the release",
                        timestampMillis = now - 12 * 60_000L,
                        sourceDeviceId = "phone",
                        isPinned = false,
                        sourceDeviceName = "iPhone 15 Pro",
                        sourceIcon = DeviceIcon.PHONE,
                        type = HistoryEntryType.TEXT,
                    ),
                ),
                totalCount = 10,
            ),
            onIntent = {},
        )
    }
}
