package io.github.slavikjunior.syncclip.feature.history.impl.presentation.ui

/**
 * US-027: маска текста в режиме конфиденциальности.
 *
 * Длина маски ограничена: карточка не должна менять высоту при включении
 * режима, а очень длинный текст иначе растянул бы её на весь экран. Пробелы и
 * переводы строк сохраняются, чтобы структура текста оставалась читаемой.
 */
internal object PrivacyMask {

    const val MAX_MARKS: Int = 64

    fun mask(text: String): String {
        if (text.isEmpty()) return text
        return buildString {
            var marks = 0
            text.forEach { symbol ->
                when {
                    symbol == '\n' -> append('\n')
                    symbol.isWhitespace() -> append(symbol)
                    marks < MAX_MARKS -> {
                        append(BULLET)
                        marks++
                    }
                }
            }
            if (marks == 0) append(BULLET)
        }
    }

    private const val BULLET: Char = '•'
}
