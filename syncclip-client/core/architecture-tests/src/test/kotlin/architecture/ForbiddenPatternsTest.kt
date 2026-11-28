package architecture

import com.lemonappdev.konsist.api.declaration.KoFileDeclaration
import com.lemonappdev.konsist.api.ext.list.*
import com.lemonappdev.konsist.api.verify.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * INV-21 — нет GlobalScope, !! и проглатываемых сбоев в production-коде.
 *
 * Проверки текстовые: они эвристические, поэтому работают по маскированному
 * коду (см. [maskNonCode]) — комментарии и строковые литералы не считаются
 * кодом. Это важно: обработчик `catch (_: E) { /* best-effort */ }` пуст по
 * смыслу, но regex по сырому тексту его пропускает.
 */
class ForbiddenPatternsTest {

    private val productionScope = applicationScope()

    /**
     * Исключения-сигналы: private/internal типы проекта, которые бросаются и
     * ловятся для управления потоком (`OfflineSignal`, `LanRetrySignal`).
     *
     * Их пустой обработчик — не проглоченный сбой, а выход из цикла. Публичные
     * исключения и типы платформы (`Exception`, `IOException`, …) в этот набор
     * не попадают: их молчаливая обработка остаётся нарушением.
     */
    private val controlFlowSignals: Set<String> = productionScope.files
        .flatMap { file -> file.classes(includeNested = true, includeLocal = false) }
        .filter { klass ->
            (klass.hasPrivateModifier || klass.hasInternalModifier) &&
                klass.parents().any { parent -> parent.name in EXCEPTION_ROOTS }
        }
        .map { klass -> klass.name }
        .toSet()

    @Test
    fun `no GlobalScope in production code`() {
        Coverage.report("ForbiddenPatternsTest.globalScope", "прикладные Kotlin-файлы", productionScope.files.size)

        productionScope.files.assertTrue { file ->
            !file.text.contains("GlobalScope")
        }
    }

    @Test
    fun `no not-null assertion operator in production code`() {
        Coverage.report("ForbiddenPatternsTest.notNullAssertion", "прикладные Kotlin-файлы", productionScope.files.size)
        productionScope.files.assertTrue { file ->
            file.codeLines().none { it.contains("!!") }
        }
    }

    @Test
    fun `no runBlocking in production code`() {
        Coverage.report("ForbiddenPatternsTest.runBlocking", "прикладные Kotlin-файлы", productionScope.files.size)
        productionScope.files.assertTrue { file ->
            !file.text.contains("runBlocking")
        }
    }

    @Test
    fun `no empty catch block in production code`() {
        val files = productionScope.files.filter { it.text.contains("catch") }
        Coverage.report("ForbiddenPatternsTest.emptyCatch", "файлы с catch/`.catch`", files.size)

        assertNoViolations(
            rule = "INV-21: обработчик ошибки пуст — сбой исчезает без следа",
            findings = files.flatMap { file ->
                emptyErrorHandlerBlocks(maskNonCode(file.text), controlFlowSignals)
                    .map { offset -> Finding(file.path, file.text.lineNumberAt(offset)) }
            },
            hint = "Логируйте (FailureLog.report) или обрабатывайте явно: типизированный catch, " +
                "`onFailure`, `getOrElse`. Пустым может быть только обработчик исключения-сигнала, " +
                "объявленного в проекте как private/internal.",
        )
    }

    @Test
    fun `no swallowed runCatching result`() {
        val files = productionScope.files.filter { it.text.contains("runCatching") }
        Coverage.report("ForbiddenPatternsTest.swallowedRunCatching", "файлы с runCatching", files.size)

        assertNoViolations(
            rule = "INV-21: результат runCatching отброшен — ошибка проглатывается",
            findings = files.flatMap { file ->
                swallowedRunCatchingBlocks(maskNonCode(file.text))
                    .map { offset -> Finding(file.path, file.text.lineNumberAt(offset)) }
            },
            hint = "Добавьте `.onFailure { log(it) }` или обработайте Result " +
                "(`isFailure`, `getOrElse`, `fold`). Если сбой осознанно игнорируется — " +
                "вынесите вызов в helper с логированием.",
        )
    }
}

private data class Finding(val path: String, val line: Int)

/** Корни иерархии исключений: сигнал проекта наследуется от одного из них. */
private val EXCEPTION_ROOTS = setOf(
    "Exception",
    "RuntimeException",
    "Throwable",
    "Error",
    "IOException",
    "CancellationException",
)

private fun assertNoViolations(rule: String, findings: List<Finding>, hint: String) {
    if (findings.isEmpty()) return
    fail(
        buildString {
            appendLine("$rule — ${findings.size} шт.")
            findings.sortedWith(compareBy({ it.path }, { it.line }))
                .forEach { appendLine("  - ${it.path}:${it.line}") }
            appendLine(hint)
        },
    )
}

/** Строки кода без комментариев, импортов и строковых литералов. */
private fun KoFileDeclaration.codeLines(): List<String> =
    text.lines()
        .map { it.trim() }
        .filterNot { it.isEmpty() }
        .filterNot { it.startsWith("//") }
        .filterNot { it.startsWith("*") }
        .filterNot { it.startsWith("/*") }
        .filterNot { it.startsWith("import ") }
        .filterNot { it.startsWith("\"") }
