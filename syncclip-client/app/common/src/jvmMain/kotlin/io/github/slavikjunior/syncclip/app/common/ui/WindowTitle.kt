package io.github.slavikjunior.syncclip.app.common.ui

import androidx.compose.runtime.Composable
import org.jetbrains.compose.resources.stringResource
import syncclip.app.common.generated.resources.Res
import syncclip.app.common.generated.resources.app_name
import syncclip.app.common.generated.resources.window_paused

/**
 * Заголовок окна Desktop (INV-14).
 *
 * Живёт в `jvmMain` `:app:common` по той же причине, что и [TrayStrings]:
 * сгенерированный `Res` внутренний для модуля, а `:app:desktopApp` нужна строка,
 * а не литерал.
 */
@Composable
public fun windowTitle(paused: Boolean = false): String {
    val name = stringResource(Res.string.app_name)
    // Пауза из трея иначе незаметна: окно выглядит как обычно, а копии
    // перестают уходить на другие устройства — пользователь считает, что
    // синхронизация сломалась.
    return if (paused) "$name · ${stringResource(Res.string.window_paused)}" else name
}
