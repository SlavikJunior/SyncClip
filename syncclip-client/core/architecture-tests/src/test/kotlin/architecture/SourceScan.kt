package architecture

/**
 * Текстовые примитивы для проверок уровня INV-21 (пустые `catch`, проглоченный
 * `runCatching`).
 *
 * Регулярного выражения здесь мало: тело обработчика может содержать
 * комментарий (`catch (_: E) { /* best-effort */ }`), а строковые литералы с
 * `{` сбивают подсчёт вложенности. Поэтому разбор идёт в два шага:
 *
 * 1. [maskNonCode] гасит комментарии и строковые литералы, сохраняя длину и
 *    переводы строк, — смещения в маскированной копии совпадают с оригиналом,
 *    поэтому номер строки считается по исходному тексту;
 * 2. [findMatchingBracket] считает вложенность скобок уже по «чистому» коду.
 */

/** Код без комментариев и строковых литералов; длина и переводы строк сохранены. */
internal fun maskNonCode(source: String): String {
    val out = StringBuilder(source.length)
    var i = 0
    while (i < source.length) {
        when {
            source.startsWith("//", i) -> {
                while (i < source.length && source[i] != '\n') {
                    out.append(' ')
                    i++
                }
            }

            source.startsWith("/*", i) -> {
                var depth = 0
                while (i < source.length) {
                    when {
                        source.startsWith("/*", i) -> {
                            depth++
                            out.append("  ")
                            i += 2
                        }

                        source.startsWith("*/", i) -> {
                            depth--
                            out.append("  ")
                            i += 2
                            if (depth == 0) break
                        }

                        else -> {
                            out.append(keepNewline(source[i]))
                            i++
                        }
                    }
                }
            }

            source.startsWith("\"\"\"", i) -> {
                out.append("   ")
                i += 3
                while (i < source.length && !source.startsWith("\"\"\"", i)) {
                    out.append(keepNewline(source[i]))
                    i++
                }
                if (i < source.length) {
                    out.append("   ")
                    i += 3
                }
            }

            source[i] == '"' -> {
                out.append(' ')
                i++
                while (i < source.length) {
                    when {
                        source[i] == '\\' -> {
                            out.append("  ")
                            i += 2
                        }

                        source[i] == '"' -> {
                            out.append(' ')
                            i++
                            break
                        }

                        // Незакрытая строка: дальше разбираем как обычный код,
                        // иначе маскирование съест весь остаток файла.
                        source[i] == '\n' -> {
                            out.append('\n')
                            i++
                            break
                        }

                        else -> {
                            out.append(' ')
                            i++
                        }
                    }
                }
            }

            source[i] == '\'' -> {
                out.append(' ')
                i++
                while (i < source.length && source[i] != '\'' && source[i] != '\n') {
                    if (source[i] == '\\') {
                        out.append("  ")
                        i += 2
                    } else {
                        out.append(' ')
                        i++
                    }
                }
                if (i < source.length && source[i] == '\'') {
                    out.append(' ')
                    i++
                }
            }

            else -> {
                out.append(source[i])
                i++
            }
        }
    }
    return out.toString()
}

/** Индекс закрывающей скобки для открывающей в позиции [openIndex] (или `null`). */
internal fun findMatchingBracket(masked: String, openIndex: Int): Int? {
    val open = masked.getOrNull(openIndex) ?: return null
    val close = when (open) {
        '{' -> '}'
        '(' -> ')'
        '[' -> ']'
        else -> return null
    }
    var depth = 0
    for (i in openIndex until masked.length) {
        when (masked[i]) {
            open -> depth++
            close -> {
                depth--
                if (depth == 0) return i
            }
        }
    }
    return null
}

/** Первый непробельный индекс начиная с [from]; длина строки, если такого нет. */
internal fun String.nextNonWhitespace(from: Int): Int {
    var i = from
    while (i < length && this[i].isWhitespace()) i++
    return i
}

/** Последний непробельный индекс до [before]; `-1`, если такого нет. */
internal fun String.previousNonWhitespace(before: Int): Int {
    var i = before - 1
    while (i >= 0 && this[i].isWhitespace()) i--
    return i
}

/** Последний идентификатор перед [offset] (`return`, `yield` и т. п.). */
internal fun String.wordBefore(offset: Int): String {
    var i = previousNonWhitespace(offset)
    val end = i + 1
    while (i >= 0 && (this[i].isLetterOrDigit() || this[i] == '_')) i--
    return substring(i + 1, end)
}

/** Номер строки (1-based) для смещения [offset]. */
internal fun String.lineNumberAt(offset: Int): Int {
    var line = 1
    for (i in 0 until minOf(offset, length)) {
        if (this[i] == '\n') line++
    }
    return line
}

private fun keepNewline(char: Char): Char = if (char == '\n') '\n' else ' '

/** Обработчики, тело которых пусто после маскирования. */
internal fun emptyErrorHandlerBlocks(
    masked: String,
    allowedSignalTypes: Set<String> = emptySet(),
): List<Int> {
    val offsets = mutableListOf<Int>()

    Regex("""\bcatch\s*\(""").findAll(masked).forEach { match ->
        val parenStart = masked.indexOf('(', match.range.first)
        val parenEnd = findMatchingBracket(masked, parenStart) ?: return@forEach
        if (caughtType(masked, parenStart, parenEnd) in allowedSignalTypes) return@forEach
        val braceStart = masked.nextNonWhitespace(parenEnd + 1)
        if (masked.getOrNull(braceStart) != '{') return@forEach
        val braceEnd = findMatchingBracket(masked, braceStart) ?: return@forEach
        if (masked.substring(braceStart + 1, braceEnd).isBlank()) offsets += braceStart
    }

    // Flow.catch { } — тот же проглатываемый сбой, только в терминах Flow.
    Regex("""\.catch\s*\{""").findAll(masked).forEach { match ->
        val braceStart = match.range.last
        val braceEnd = findMatchingBracket(masked, braceStart) ?: return@forEach
        if (masked.substring(braceStart + 1, braceEnd).isBlank()) offsets += braceStart
    }

    return offsets.sorted()
}

/** Имя типа в `catch (name: Type)`: `Exception` для `catch (error: Exception)`. */
private fun caughtType(masked: String, parenStart: Int, parenEnd: Int): String =
    masked.substring(parenStart + 1, parenEnd)
        .substringAfterLast(':')
        .substringBefore('<')
        .trim()
        .removeSuffix("?")
        .trim()

/**
 * Смещения `runCatching { }`, результат которых не используется и не обработан.
 *
 * Обработкой считается цепочка `onFailure`/`onSuccess`/`getOrElse`/`fold`…, а
 * использованием — присваивание, `return` или позиция аргумента. Всё остальное —
 * оператор-выражение: сбой исчезает молча (INV-21).
 */
internal fun swallowedRunCatchingBlocks(masked: String): List<Int> {
    val offsets = mutableListOf<Int>()
    Regex("""\brunCatching\s*\{""").findAll(masked).forEach { match ->
        val braceEnd = findMatchingBracket(masked, match.range.last) ?: return@forEach
        val afterBrace = masked.nextNonWhitespace(braceEnd + 1)
        val chain = if (masked.getOrNull(afterBrace) == '.') {
            Regex("[A-Za-z]+").find(masked, afterBrace)?.value
        } else {
            null
        }
        if (chain in HANDLED_RESULT_CHAINS) return@forEach

        val usedBefore = when (masked.getOrNull(masked.previousNonWhitespace(match.range.first))) {
            '=', '(', ',', ':' -> true
            else -> masked.wordBefore(match.range.first) in RETURN_PREFIXES
        }
        if (!usedBefore) offsets += match.range.first
    }
    return offsets
}

private val HANDLED_RESULT_CHAINS = setOf(
    "onFailure", "onSuccess", "getOrElse", "getOrDefault", "getOrNull", "getOrThrow",
    "exceptionOrNull", "fold", "isSuccess", "isFailure", "map", "mapCatching",
    "recover", "recoverCatching",
)

private val RETURN_PREFIXES = setOf("return", "yield")
