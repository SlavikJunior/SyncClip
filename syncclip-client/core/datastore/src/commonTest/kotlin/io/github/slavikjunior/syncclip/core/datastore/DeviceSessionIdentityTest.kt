package io.github.slavikjunior.syncclip.core.datastore

import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/**
 * Идентичность устройства и сессия должны указывать на одно устройство:
 * сервер отклоняет WebSocket, если `deviceId` не равен claim `dev`.
 */
internal class DeviceSessionIdentityTest {

    private val sessionDevice = "de536e0a-d42f-4ded-b3f1-e7cad2c10a7c"
    private val otherDevice = "9d26d17c-ae7f-4730-94d2-b81f0dd23871"

    @Test
    fun `session device id is restored from the token of an old session`() = runTest {
        val dataStore = InMemoryPreferencesDataStore(
            oldSession(token = jwt(device = sessionDevice)),
        )
        val session = createSessionStore(dataStore)

        session.refresh()

        val state = session.state.value
        assertNotNull(state as? SessionState.SignedIn)
        assertEquals(sessionDevice, state.session.deviceId)
    }

    @Test
    fun `identity adopts the device id the server issued the token for`() = runTest {
        val dataStore = InMemoryPreferencesDataStore(
            mutablePreferencesOf(
                stringPreferencesKey("session.user_id") to "01a235ec-5da4-705e-b77c-502ab1af6c7a",
                stringPreferencesKey("session.access_token") to jwt(device = sessionDevice),
                stringPreferencesKey("session.refresh_token") to "refresh-token",
                stringPreferencesKey("device.id") to otherDevice,
            ),
        )
        val session = createSessionStore(dataStore)
        session.refresh()
        val identity = createDeviceIdentityStore(dataStore) {
            (session.state.value as? SessionState.SignedIn)?.session?.deviceId
        }

        val resolved = identity.identity()

        assertEquals(sessionDevice, resolved.deviceId)
        // Исправление сохраняется: следующее чтение не должно откатиться.
        val persisted = dataStore.data.first()[stringPreferencesKey("device.id")]
        assertEquals(sessionDevice, persisted)
    }

    @Test
    fun `identity keeps its own id when nobody is signed in`() = runTest {
        val dataStore = InMemoryPreferencesDataStore()
        val identity = createDeviceIdentityStore(dataStore) { null }

        val first = identity.identity()
        val second = createDeviceIdentityStore(dataStore) { null }.identity()

        assertEquals(first.deviceId, second.deviceId)
    }

    @Test
    fun `device id claim is parsed from a token without padding`() {
        val token = "header.${base64Url("""{"sub":"user","dev":"$sessionDevice"}""")}.signature"

        assertEquals(sessionDevice, JwtDeviceId.of(token))
    }

    private fun oldSession(token: String) = mutablePreferencesOf(
        stringPreferencesKey("session.user_id") to "01a235ec-5da4-705e-b77c-502ab1af6c7a",
        stringPreferencesKey("session.access_token") to token,
        stringPreferencesKey("session.refresh_token") to "refresh-token",
    ).toPreferences()

    @OptIn(ExperimentalEncodingApi::class)
    private fun jwt(device: String): String =
        "header.${base64Url("""{"sub":"user","dev":"$device"}""")}.signature"

    @OptIn(ExperimentalEncodingApi::class)
    private fun base64Url(text: String): String =
        Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(text.encodeToByteArray())
}
