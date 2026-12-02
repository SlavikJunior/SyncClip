package io.github.slavikjunior.syncclip.feature.settings.impl.presentation.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import io.github.slavikjunior.syncclip.core.designsystem.theme.FontScale
import io.github.slavikjunior.syncclip.core.designsystem.theme.LocalFontScale
import io.github.slavikjunior.syncclip.core.designsystem.theme.LocalThemeState
import io.github.slavikjunior.syncclip.core.designsystem.theme.ThemeState
import io.github.slavikjunior.syncclip.feature.settings.impl.presentation.state.DeviceEffect
import io.github.slavikjunior.syncclip.feature.settings.impl.presentation.state.DeviceIntent
import io.github.slavikjunior.syncclip.feature.settings.impl.presentation.state.DeviceManagementViewModel
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.koin.compose.viewmodel.koinViewModel

@Composable
internal fun SettingsScreen(
    onThemeChange: (ThemeState) -> Unit,
    onRegenerateRandomTheme: () -> Unit,
    onFontScaleChange: (FontScale) -> Unit,
    onOpenStatistics: () -> Unit,
    onOpenDuplicates: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // ViewModel, use case и настройки приходят из контейнера (INV-08, INV-22).
    val viewModel: DeviceManagementViewModel = koinViewModel()
    val state by viewModel.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.handleIntent(DeviceIntent.Load)
        viewModel.effect.collect { effect ->
            when (effect) {
                // Снекбар живёт несколько секунд; без launch он блокировал
                // бы коллектор эффектов и откладывал следующие сообщения.
                is DeviceEffect.ShowMessage -> launch {
                    snackbarHostState.showSnackbar(
                        message = getString(effect.message, *effect.args.toTypedArray()),
                    )
                }
            }
        }
    }

    SettingsContent(
        state = state,
        // Тема — ambient-состояние: параметр, захваченный `NavEntry`, замирал,
        // и чек-бокс выбранной палитры не переезжал после смены темы.
        theme = LocalThemeState.current,
        fontScale = LocalFontScale.current,
        onThemeChange = onThemeChange,
        onRegenerateRandomTheme = onRegenerateRandomTheme,
        onFontScaleChange = onFontScaleChange,
        onIntent = viewModel::handleIntent,
        modifier = modifier,
        onOpenStatistics = onOpenStatistics,
        onOpenDuplicates = onOpenDuplicates,
        snackbarHostState = snackbarHostState,
    )
}
