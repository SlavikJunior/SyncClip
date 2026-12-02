package io.github.slavikjunior.syncclip.feature.sync.impl.presentation.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import io.github.slavikjunior.syncclip.feature.sync.impl.presentation.state.SyncEffect
import io.github.slavikjunior.syncclip.feature.sync.impl.presentation.state.SyncStatusViewModel
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import syncclip.feature.sync.impl.generated.resources.Res
import syncclip.feature.sync.impl.generated.resources.sync_paused_snackbar
import syncclip.feature.sync.impl.generated.resources.sync_resumed_snackbar

@Composable
internal fun SyncStatusScreen(
    modifier: Modifier = Modifier,
) {
    // Зависимости и ViewModel собирает Koin (INV-08, INV-22).
    val viewModel: SyncStatusViewModel = koinViewModel()
    val state by viewModel.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val pausedMessage = stringResource(Res.string.sync_paused_snackbar)
    val resumedMessage = stringResource(Res.string.sync_resumed_snackbar)

    // Иначе переключение «Пауза» проходит молча и пользователь не понимает,
    // почему буфер больше не уезжает на другие устройства.
    LaunchedEffect(viewModel) {
        viewModel.effect.collect { effect ->
            when (effect) {
                SyncEffect.SyncPaused -> snackbarHostState.showSnackbar(pausedMessage)
                SyncEffect.SyncResumed -> snackbarHostState.showSnackbar(resumedMessage)
            }
        }
    }

    SyncStatusContent(
        modifier = modifier,
        state = state,
        onIntent = viewModel::handleIntent,
        snackbarHostState = snackbarHostState,
    )
}
