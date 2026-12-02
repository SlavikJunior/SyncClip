package io.github.slavikjunior.syncclip.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences

/**
 * Публичные фабрики хранилищ для DI.
 *
 * Реализации остаются `internal` (INV-26): снаружи виден только контракт.
 */
public fun createSessionStore(dataStore: DataStore<Preferences>): SessionStore =
    SessionPreferences(dataStore)

public fun createDeviceIdentityStore(
    dataStore: DataStore<Preferences>,
    sessionDeviceId: suspend () -> String? = { null },
): DeviceIdentityStore =
    DeviceIdentityPreferences(dataStore, sessionDeviceId = sessionDeviceId)

public fun createClipboardSettingsStore(
    dataStore: DataStore<Preferences>,
    nowMillis: () -> Long = { kotlin.time.Clock.System.now().toEpochMilliseconds() },
): ClipboardSettingsStore = ClipboardSettingsPreferences(dataStore, nowMillis)

public fun createAppSettingsStore(
    dataStore: DataStore<Preferences>,
): AppSettingsStore = AppSettingsPreferences(dataStore)

public fun createE2eeLockoutStore(
    dataStore: DataStore<Preferences>,
): E2eeLockoutStore = E2eeLockoutPreferences(dataStore)

public fun createE2eeKeyStore(platformContext: Any? = null): E2eeKeyStore =
    SecureE2eeKey(createE2eeKeyStorage(platformContext))
