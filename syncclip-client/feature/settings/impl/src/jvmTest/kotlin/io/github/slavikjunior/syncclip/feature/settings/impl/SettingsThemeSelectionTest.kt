package io.github.slavikjunior.syncclip.feature.settings.impl

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import io.github.slavikjunior.syncclip.core.designsystem.theme.LocalFontScale
import io.github.slavikjunior.syncclip.core.designsystem.theme.LocalThemeState
import io.github.slavikjunior.syncclip.core.designsystem.theme.SyncClipTheme
import io.github.slavikjunior.syncclip.core.designsystem.theme.ThemePreset
import io.github.slavikjunior.syncclip.core.designsystem.theme.ThemeState
import io.github.slavikjunior.syncclip.feature.settings.api.navigation.SettingsRoute
import io.github.slavikjunior.syncclip.feature.settings.impl.presentation.state.DeviceManagementUiState
import io.github.slavikjunior.syncclip.feature.settings.impl.presentation.ui.SettingsContent
import kotlin.test.assertEquals
import org.junit.Test

/**
 * US-011/US-012: чек-бокс выбранной палитры обязан переезжать при смене темы.
 *
 * Раньше тема приходила в экран параметром и захватывалась контентом `NavEntry`.
 * Оболочка не пересобирает entry на каждое изменение темы, поэтому
 * `selected = entry == theme.preset` замирал и чек-бокс не двигался. Тест
 * повторяет каркас приложения (`NavDisplay` + ambient-тема) и проверяет, что
 * экран читает `LocalThemeState`, а не захваченное значение.
 */
@OptIn(ExperimentalTestApi::class)
class SettingsThemeSelectionTest {

    @Test
    fun `check badge follows selected palette`() {
        val themeState = mutableStateOf(ThemeState(preset = ThemePreset.AQUA))

        runDesktopComposeUiTest(width = 420, height = 1600) {
            setContent {
                SyncClipTheme(theme = themeState.value) {
                    NavDisplay(
                        backStack = remember { mutableStateListOf<NavKey>(SettingsRoute) },
                        entryProvider = entryProvider<NavKey> {
                            entry<SettingsRoute> {
                                SettingsContent(
                                    state = DeviceManagementUiState(),
                                    theme = LocalThemeState.current,
                                    fontScale = LocalFontScale.current,
                                    onThemeChange = { updated -> themeState.value = updated },
                                    onRegenerateRandomTheme = {},
                                    onFontScaleChange = {},
                                    onIntent = {},
                                )
                            }
                        },
                    )
                }
            }

            onNodeWithTag("theme_check_AQUA", useUnmergedTree = true).assertIsDisplayed()
            onNodeWithTag("theme_check_MONOCHROME", useUnmergedTree = true).assertDoesNotExist()

            onNodeWithTag("theme_preset_MONOCHROME").performScrollTo().performClick()
            waitForIdle()

            assertEquals(ThemePreset.MONOCHROME, themeState.value.preset)
            onNodeWithTag("theme_check_MONOCHROME", useUnmergedTree = true).assertIsDisplayed()
            onNodeWithTag("theme_check_AQUA", useUnmergedTree = true).assertDoesNotExist()
        }
    }
}
