package io.github.slavikjunior.syncclip.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Категория истории (US-023).
 *
 * [color] — ARGB-значение без альфы в старшем байте; UI переводит его в
 * `Color` сам, чтобы хранилище не зависело от Compose.
 */
@Entity(tableName = "categories", indices = [Index(value = ["name"], unique = true)])
data class CategoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val color: Long,
)

/**
 * Связь many-to-many запись ↔ категория (US-023).
 *
 * Внешних ключей нет намеренно: удаление записи и категории чистят связи
 * явными запросами в DAO, а миграция остаётся простой и переносимой между
 * SQLite-драйверами. Индекс по `categoryId` нужен фильтру истории.
 */
@Entity(
    tableName = "event_categories",
    primaryKeys = ["eventId", "categoryId"],
    indices = [Index(value = ["categoryId"])],
)
data class EventCategoryEntity(
    val eventId: String,
    val categoryId: String,
)

/** Предустановленные категории (US-023) — те же id использует миграция 2→3. */
object PresetCategories {

    const val WORK_ID: String = "preset-work"
    const val PERSONAL_ID: String = "preset-personal"
    const val PASSWORDS_ID: String = "preset-passwords"
    const val CODE_ID: String = "preset-code"

    val ALL: List<CategoryEntity> = listOf(
        CategoryEntity(WORK_ID, "Work", 0xFF2F6FED),
        CategoryEntity(PERSONAL_ID, "Personal", 0xFF2E9E5B),
        CategoryEntity(PASSWORDS_ID, "Passwords", 0xFFD9453D),
        CategoryEntity(CODE_ID, "Code", 0xFF8B5CF6),
    )
}
