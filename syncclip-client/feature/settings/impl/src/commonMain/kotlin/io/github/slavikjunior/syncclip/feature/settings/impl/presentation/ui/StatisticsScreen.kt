package io.github.slavikjunior.syncclip.feature.settings.impl.presentation.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import io.github.slavikjunior.syncclip.feature.settings.impl.presentation.state.StatisticsEffect
import io.github.slavikjunior.syncclip.feature.settings.impl.presentation.state.StatisticsIntent
import io.github.slavikjunior.syncclip.feature.settings.impl.presentation.state.StatisticsViewModel
import org.jetbrains.compose.resources.getString
import org.koin.compose.viewmodel.koinViewModel

/** Route-слой статистики: связывает ViewModel, эффекты и stateless-контент. */
@Composable
internal fun StatisticsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    openDuplicates: Boolean = false,
) {
    val viewModel: StatisticsViewModel = koinViewModel()
    val state by viewModel.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.handleIntent(StatisticsIntent.Load)
        if (openDuplicates) viewModel.handleIntent(StatisticsIntent.FindDuplicates)
        viewModel.effect.collect { effect ->
            when (effect) {
                is StatisticsEffect.ShowMessage -> snackbarHostState.showSnackbar(
                    message = getString(effect.message, *effect.args.toTypedArray()),
                )
            }
        }
    }

    StatisticsContent(
        state = state,
        onIntent = viewModel::handleIntent,
        onBack = onBack,
        modifier = modifier,
        snackbarHostState = snackbarHostState,
    )
}
