package io.github.slavikjunior.syncclip.core.designsystem

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import io.github.slavikjunior.syncclip.core.designsystem.component.ClipboardCard
import io.github.slavikjunior.syncclip.core.designsystem.component.DeviceRow
import io.github.slavikjunior.syncclip.core.designsystem.component.SearchField
import io.github.slavikjunior.syncclip.core.designsystem.component.SectionHeader
import io.github.slavikjunior.syncclip.core.designsystem.component.SettingsRow
import io.github.slavikjunior.syncclip.core.designsystem.theme.SyncClipTheme
import org.junit.Test

/**
 * Доступность дизайн-системы без изменения визуала: заголовки секций — это
 * heading для навигации TalkBack, а каждая кликабельная строка и иконка-действие
 * объявляются кнопкой, иначе скринридер читает их как обычный текст.
 */
@OptIn(ExperimentalTestApi::class)
class AccessibilitySemanticsTest {

    @Test
    fun sectionHeaderTitleIsHeading() {
        runDesktopComposeUiTest {
            setContent {
                SyncClipTheme {
                    SectionHeader(title = "Recent")
                }
            }
            onNodeWithText("Recent")
                .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        }
    }

    @Test
    fun sectionHeaderTrailingActionIsButton() {
        runDesktopComposeUiTest {
            setContent {
                SyncClipTheme {
                    SectionHeader(title = "Recent", trailing = "Clear", onTrailingClick = {})
                }
            }
            onNodeWithText("Clear")
                .assert(hasClickAction())
                .assert(buttonRole())
        }
    }

    @Test
    fun clickableSettingsRowIsButton() {
        runDesktopComposeUiTest {
            setContent {
                SyncClipTheme {
                    SettingsRow(title = "Devices", onClick = {})
                }
            }
            onNodeWithText("Devices")
                .assert(hasClickAction())
                .assert(buttonRole())
        }
    }

    @Test
    fun clickableDeviceRowIsButton() {
        runDesktopComposeUiTest {
            setContent {
                SyncClipTheme {
                    DeviceRow(name = "MacBook Pro", onClick = {})
                }
            }
            onNodeWithText("MacBook Pro")
                .assert(hasClickAction())
                .assert(buttonRole())
        }
    }

    @Test
    fun clipboardCardPinActionIsLabeledButton() {
        runDesktopComposeUiTest {
            setContent {
                SyncClipTheme {
                    ClipboardCard(
                        text = AnnotatedString("hello"),
                        onPinClick = {},
                        pinContentDescription = "Pin entry",
                    )
                }
            }
            onNodeWithContentDescription("Pin entry")
                .assert(hasClickAction())
                .assert(buttonRole())
        }
    }

    @Test
    fun clickableClipboardCardIsButton() {
        runDesktopComposeUiTest {
            setContent {
                SyncClipTheme {
                    ClipboardCard(text = AnnotatedString("copy me"), onClick = {})
                }
            }
            onNodeWithText("copy me")
                .assert(hasClickAction())
                .assert(buttonRole())
        }
    }

    @Test
    fun searchFieldClearActionIsButton() {
        runDesktopComposeUiTest {
            setContent {
                SyncClipTheme {
                    SearchField(
                        value = "abc",
                        onValueChange = {},
                        placeholder = "Search",
                        onClear = {},
                        clearContentDescription = "Clear search",
                    )
                }
            }
            onNodeWithContentDescription("Clear search")
                .assert(hasClickAction())
                .assert(buttonRole())
        }
    }

    /** Минимальный тач-таргет Material: 48×48dp. */
    private val minTouchTarget = 48.dp

    @Test
    fun cardActionMeetsMinTouchTarget() {
        runDesktopComposeUiTest {
            setContent {
                SyncClipTheme {
                    ClipboardCard(
                        text = AnnotatedString("hello"),
                        onPinClick = {},
                        pinContentDescription = "Pin entry",
                    )
                }
            }
            onNodeWithContentDescription("Pin entry")
                .assertHeightIsAtLeast(minTouchTarget)
                .assertWidthIsAtLeast(minTouchTarget)
        }
    }

    @Test
    fun searchFieldClearMeetsMinTouchTarget() {
        runDesktopComposeUiTest {
            setContent {
                SyncClipTheme {
                    SearchField(
                        value = "abc",
                        onValueChange = {},
                        placeholder = "Search",
                        onClear = {},
                        clearContentDescription = "Clear search",
                    )
                }
            }
            onNodeWithContentDescription("Clear search")
                .assertHeightIsAtLeast(minTouchTarget)
                .assertWidthIsAtLeast(minTouchTarget)
        }
    }

    @Test
    fun sectionHeaderTrailingActionMeetsMinTouchTarget() {
        runDesktopComposeUiTest {
            setContent {
                SyncClipTheme {
                    SectionHeader(title = "Recent", trailing = "Clear", onTrailingClick = {})
                }
            }
            onNodeWithText("Clear")
                .assertHeightIsAtLeast(minTouchTarget)
                .assertWidthIsAtLeast(minTouchTarget)
        }
    }

    private fun buttonRole(): SemanticsMatcher =
        SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
}
