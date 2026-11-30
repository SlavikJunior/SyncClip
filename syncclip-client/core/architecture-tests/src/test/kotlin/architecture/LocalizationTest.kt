package architecture

import com.lemonappdev.konsist.api.Konsist
import java.nio.file.Files
import java.nio.file.Path
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * FEATURE_ROADMAP Phase 2: «100% UI strings локализованы (RU/EN), ключи EN и RU
 * совпадают во всех модулях с ресурсами».
 *
 * Проверка читает `composeResources/values/strings.xml` и `values-ru/strings.xml`
 * каждого модуля и сравнивает наборы имён. Пропущенный перевод или ключ только
 * в одном языке валит сборку, а не находится глазами на ревью.
 */
class LocalizationTest {

    private val resourceRoots = productionResourceRoots()

    @Test
    fun `en and ru string keys match in every module`() {
        Coverage.report("LocalizationTest", "модули composeResources", resourceRoots.size)

        assertTrue("ни одного strings.xml не найдено", resourceRoots.isNotEmpty())
        resourceRoots.forEach { valuesDir ->
            val module = valuesDir.parent.parent
            val en = keys(valuesDir.resolve("strings.xml"))
            val ruFile = valuesDir.resolveSibling("values-ru").resolve("strings.xml")

            assertTrue("нет русской локализации: $ruFile", Files.exists(ruFile))
            assertEquals("наборы ключей EN/RU расходятся: $module", en, keys(ruFile))
        }
    }
}

/** Каталоги `composeResources/values` без сгенерированных копий в `build/`. */
private fun productionResourceRoots(): List<Path> {
    val root = Path.of(Konsist.projectRootPath).toAbsolutePath().normalize()
    return Files.walk(root).use { files ->
        files
            .filter { path ->
                Files.isRegularFile(path) &&
                    path.fileName.toString() == "strings.xml" &&
                    path.parent?.fileName?.toString() == "values" &&
                    path.parent?.parent?.fileName?.toString() == "composeResources" &&
                    !root.relativize(path).toString().replace('\\', '/').contains("/build/")
            }
            .map { it.parent }
            .toList()
    }
}

private val STRING_NAME = Regex("""<string\s+name="([^"]+)"""")

private fun keys(file: Path): Set<String> =
    STRING_NAME.findAll(file.toFile().readText())
        .map { match -> match.groupValues[1] }
        .toSet()
