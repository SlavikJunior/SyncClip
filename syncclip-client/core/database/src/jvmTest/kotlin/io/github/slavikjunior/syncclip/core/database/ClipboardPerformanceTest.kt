package io.github.slavikjunior.syncclip.core.database

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import kotlin.system.measureTimeMillis
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * FR-1 Phase 1: критерии производительности на реальном SQLite.
 *
 * Порог из дорожной карты — открытие истории с 1000 записей < 500 мс, поиск
 * по 1000 записей < 200 мс. Тест измеряет слой хранения (Room + SQL), а не
 * Compose: у UI-метрик отдельные скриншот-эталоны и ручная проверка на
 * устройствах.
 */
class ClipboardPerformanceTest {

    @Test
    fun `first page and search over 1000 entries meet the roadmap budget`() = runBlocking {
        val file = Files.createTempFile("syncclip-perf", ".db").toFile()
        file.deleteOnExit()
        val database = Room.databaseBuilder<AppDatabase>(
            name = file.absolutePath,
            factory = AppDatabaseConstructor::initialize,
        )
            .setDriver(BundledSQLiteDriver())
            .addMigrations(*ClipboardMigrations.ALL)
            .build()

        try {
            val dao = database.clipboardEventDao()
            val now = 1_700_000_000_000L
            repeat(1000) { index ->
                dao.upsert(
                    ClipboardEventEntity(
                        id = "event-$index",
                        text = "payload $index ${if (index % 100 == 0) "needle" else "text"}",
                        timestampMillis = now - index * 1_000L,
                        sourceDeviceId = if (index % 2 == 0) "phone" else "laptop",
                        isPinned = index % 50 == 0,
                    ),
                )
            }

            val firstPageMillis = measureTimeMillis {
                val page = dao.observeSearchPage(query = "", limit = 50, offset = 0).first()
                assertEquals(50, page.size)
                assertEquals("event-0", page.first().id)
            }
            val searchMillis = measureTimeMillis {
                val found = dao.observeSearchPage(query = "needle", limit = 50, offset = 0).first()
                assertEquals(10, found.size)
            }

            assertTrue(
                firstPageMillis < FIRST_PAGE_BUDGET_MS,
                "first page took $firstPageMillis ms (budget $FIRST_PAGE_BUDGET_MS ms)",
            )
            assertTrue(
                searchMillis < SEARCH_BUDGET_MS,
                "search took $searchMillis ms (budget $SEARCH_BUDGET_MS ms)",
            )
        } finally {
            database.close()
            file.delete()
        }
    }

    private companion object {
        const val FIRST_PAGE_BUDGET_MS = 500L
        const val SEARCH_BUDGET_MS = 200L
    }
}
