package io.github.slavikjunior.syncclip.core.designsystem.theme

import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf

/** Выбранный режим, палитра темы и seed случайной палитры (US-015). */
public data class ThemeState(
    public val mode: ThemeMode = ThemeMode.SYSTEM,
    public val preset: ThemePreset = ThemePreset.AQUA,
    public val randomSeed: Long? = null,
)

/**
 * Текущее состояние темы для экранов.
 *
 * Экраны внутри `NavDisplay` читают тему отсюда, а не получают параметром:
 * оболочка приложения пересобирает `NavEntry` не на каждое изменение темы,
 * поэтому захваченное значение замирает и чек-бокс выбранной палитры
 * перестаёт двигаться. Значение предоставляет [SyncClipTheme].
 */
public val LocalThemeState: ProvidableCompositionLocal<ThemeState> =
    staticCompositionLocalOf { ThemeState() }
