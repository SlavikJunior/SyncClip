package io.github.slavikjunior.syncclip.core.database

/**
 * Размер записи в байтах UTF-8 — строка запроса для вытеснения по памяти.
 *
 * Отдельный тип, чтобы политика FR-4.3 удаляла ровно столько записей, сколько
 * нужно: пересчёт `SUM` после каждого удаления давал O(n²) на полной истории.
 */
data class ClipboardEntryBytes(
    val id: String,
    val bytes: Long,
)
