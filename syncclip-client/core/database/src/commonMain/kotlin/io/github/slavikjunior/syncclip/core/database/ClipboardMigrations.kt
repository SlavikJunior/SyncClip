package io.github.slavikjunior.syncclip.core.database

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * Миграции схемы истории.
 *
 * Версия 2 добавила избранное (US-017) и срок автоудаления чувствительной
 * записи (US-021). Обе колонки имеют значения по умолчанию, поэтому
 * существующие записи остаются валидными: `isFavorite = 0`, `expiresAtMillis`
 * = `NULL` (бессрочно).
 *
 * Версия 3 добавила категории (US-023): таблицы `categories` и
 * `event_categories` плюс четыре предустановленные категории. Существующие
 * записи остаются без категорий — фильтр по категории их просто не показывает.
 */
internal object ClipboardMigrations {

    val MIGRATION_1_2: Migration = object : Migration(1, 2) {
        override fun migrate(connection: SQLiteConnection) {
            connection.execSQL(
                "ALTER TABLE clipboard_events ADD COLUMN isFavorite INTEGER NOT NULL DEFAULT 0",
            )
            connection.execSQL(
                "ALTER TABLE clipboard_events ADD COLUMN expiresAtMillis INTEGER",
            )
        }
    }

    val MIGRATION_2_3: Migration = object : Migration(2, 3) {
        override fun migrate(connection: SQLiteConnection) {
            connection.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `categories` (
                    `id` TEXT NOT NULL,
                    `name` TEXT NOT NULL,
                    `color` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            connection.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_categories_name` ON `categories` (`name`)",
            )
            connection.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `event_categories` (
                    `eventId` TEXT NOT NULL,
                    `categoryId` TEXT NOT NULL,
                    PRIMARY KEY(`eventId`, `categoryId`)
                )
                """.trimIndent(),
            )
            connection.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_event_categories_categoryId` " +
                    "ON `event_categories` (`categoryId`)",
            )
            PresetCategories.ALL.forEach { category ->
                connection.execSQL(
                    "INSERT OR IGNORE INTO `categories` (`id`, `name`, `color`) VALUES " +
                        "('${category.id}', '${category.name}', ${category.color})",
                )
            }
        }
    }

    val ALL: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3)
}
