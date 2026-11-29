package io.github.slavikjunior.syncclip.core.database

import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor

/**
 * Локальная база истории, категорий и отложенных правок устройств.
 *
 * Версия 2: избранное и `expiresAtMillis` для автоочистки чувствительных
 * записей. Версия 3: категории и связь many-to-many (US-023).
 * Миграции — [ClipboardMigrations].
 */
@Database(
    entities = [
        ClipboardEventEntity::class,
        PendingDeviceUpdateEntity::class,
        CategoryEntity::class,
        EventCategoryEntity::class,
    ],
    version = 3,
    exportSchema = false,
)
@ConstructedBy(AppDatabaseConstructor::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun clipboardEventDao(): ClipboardEventDao
    abstract fun pendingDeviceUpdateDao(): PendingDeviceUpdateDao
    abstract fun categoryDao(): CategoryDao
    abstract fun insightsDao(): ClipboardInsightsDao
}

/** Реализация создаётся KSP для каждого target'а. */
expect object AppDatabaseConstructor : RoomDatabaseConstructor<AppDatabase> {
    override fun initialize(): AppDatabase
}
