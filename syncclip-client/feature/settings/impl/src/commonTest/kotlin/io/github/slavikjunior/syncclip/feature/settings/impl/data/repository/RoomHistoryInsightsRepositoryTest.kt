package io.github.slavikjunior.syncclip.feature.settings.impl.data.repository

import io.github.slavikjunior.syncclip.core.database.ClipboardEventEntity
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.DailyCopyCount
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** US-029/US-030: агрегаты и очистка дублей. */
internal class RoomHistoryInsightsRepositoryTest {

    private val now = 1_700_006_400_000L // ровно сутки-граница, фиксирует день
    private val today = now / 86_400_000L

    private fun event(id: String, text: String, daysAgo: Long, device: String? = "phone") =
        ClipboardEventEntity(
            id = id,
            text = text,
            timestampMillis = (today - daysAgo) * 86_400_000L + 1_000,
            sourceDeviceId = device,
            isPinned = false,
        )

    @Test
    fun `statistics fills empty days with zeros`() = runTest {
        val dao = FakeInsightsDao(
            listOf(
                event("1", "hello", daysAgo = 0),
                event("2", "hello", daysAgo = 1),
                event("3", "world", daysAgo = 3, device = "laptop"),
            ),
        )
        val repository = RoomHistoryInsightsRepository(dao, devices = null)

        val statistics = repository.statistics(now)

        assertEquals(3, statistics.totalCopies)
        assertEquals(7, statistics.lastWeek.size)
        assertEquals(today, statistics.lastWeek.last().dayIndex)
        assertEquals(
            listOf(DailyCopyCount(today - 1, 1), DailyCopyCount(today, 1)),
            statistics.lastWeek.takeLast(2),
        )
        assertEquals(3.0 / 30, statistics.averagePerDay)
        // Средний размер считается по UTF-8: "hello"=5, "hello"=5, "world"=5.
        assertEquals(5, statistics.averageBytes)
        assertEquals("phone", statistics.topDevices.first().deviceName)
        assertEquals(2, statistics.topDevices.first().count)
    }

    @Test
    fun `duplicates are grouped by text with removables count`() = runTest {
        val dao = FakeInsightsDao(
            listOf(
                event("1", "dup", daysAgo = 2),
                event("2", "dup", daysAgo = 1),
                event("3", "dup", daysAgo = 0),
                event("4", "unique", daysAgo = 0),
            ),
        )
        val repository = RoomHistoryInsightsRepository(dao, devices = null)

        val groups = repository.duplicates()

        assertEquals(1, groups.size)
        assertEquals("dup", groups.single().text)
        assertEquals(3, groups.single().count)
        assertEquals(2, groups.single().removableCount)
    }

    @Test
    fun `copies are listed newest first with their device`() = runTest {
        val dao = FakeInsightsDao(
            listOf(
                event("old", "dup", daysAgo = 2, device = "phone"),
                event("new", "dup", daysAgo = 0, device = "laptop"),
            ),
        )
        val repository = RoomHistoryInsightsRepository(dao, devices = null)

        val copies = repository.copies("dup")

        assertEquals(listOf("new", "old"), copies.map { it.id })
        assertEquals("laptop", copies.first().sourceDeviceId)
    }

    @Test
    fun `delete duplicates keeps the newest copy of every text`() = runTest {
        val dao = FakeInsightsDao(
            listOf(
                event("old", "dup", daysAgo = 5),
                event("middle", "dup", daysAgo = 2),
                event("new", "dup", daysAgo = 0),
                event("solo", "only", daysAgo = 1),
            ),
        )
        val repository = RoomHistoryInsightsRepository(dao, devices = null)

        val removed = repository.deleteDuplicates()

        assertEquals(2, removed)
        assertEquals(2, dao.totalCount())
        assertTrue(dao.entriesWithText("dup").single().id == "new")
        assertTrue(dao.entriesWithText("only").size == 1)
    }
}
