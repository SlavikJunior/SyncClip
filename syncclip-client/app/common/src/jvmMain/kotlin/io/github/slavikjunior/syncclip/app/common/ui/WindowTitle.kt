package io.github.slavikjunior.syncclip.app.common.ui

import androidx.compose.runtime.Composable
import org.jetbrains.compose.resources.stringResource
import syncclip.app.common.generated.resources.Res
import syncclip.app.common.generated.resources.app_name

/**
 * Заголовок окна Desktop (INV-14).
 *
 * Живёт в `jvmMain` `:app:common` по той же причине, что и [TrayStrings]:
 * сгенерированный `Res` внутренний для модуля, а `:app:desktopApp` нужна строка,
 * а не литерал.
 */
@Composable
public fun windowTitle(): String = stringResource(Res.string.app_name)
