package io.github.slavikjunior.syncclip.core.database

/**
 * Экранирует пользовательский ввод для `LIKE … ESCAPE '\'`.
 *
 * Без экранирования `%` и `_` в поисковом запросе работают как wildcard: ввод
 * «100%» находил бы любую строку, начинающуюся с «100».
 */
public fun escapeLikePattern(value: String): String = value
    .replace("\\", "\\\\")
    .replace("%", "\\%")
    .replace("_", "\\_")
