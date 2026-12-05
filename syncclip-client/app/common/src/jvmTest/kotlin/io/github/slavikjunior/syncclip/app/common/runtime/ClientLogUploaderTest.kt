package io.github.slavikjunior.syncclip.app.common.runtime

import io.github.slavikjunior.syncclip.app.common.runtime.data.ClientLogBatchDto
import io.github.slavikjunior.syncclip.core.datastore.SessionSnapshot
import io.github.slavikjunior.syncclip.core.datastore.SessionState
import io.github.slavikjunior.syncclip.core.datastore.SessionStore
import io.github.slavikjunior.syncclip.core.platform.LogLevel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ClientLogUploaderTest {

    @Test
    fun `log sink uploads batch with session metadata`() = runTest {
        val batches = mutableListOf<ClientLogBatchDto>()
        val uploader = ClientLogUploader(
            sender = ClientLogSender { batch ->
                batches += batch
                true
            },
            session = FakeSessionStore,
            nowMillis = { 1_700_000_000_000 },
        )

        uploader.start(this)
        uploader.write(LogLevel.INFO, "History", "intent type=Load")
        advanceTimeBy(1_100)
        runCurrent()

        assertEquals(1, batches.size)
        assertEquals(1, batches.single().entries.size)
        assertEquals("History", batches.single().entries.single().section)
        assertEquals("intent type=Load", batches.single().entries.single().message)
        assertTrue(batches.single().sessionId?.startsWith("run-1700000000000-") == true)
        uploader.stop()
    }

    @Test
    fun `disabled uploader drops entries`() {
        var sends = 0
        val uploader = ClientLogUploader(
            sender = ClientLogSender {
                sends++
                true
            },
            session = FakeSessionStore,
        )
        uploader.write(LogLevel.INFO, "History", "before start")
        assertEquals(0, sends)
    }
}

private object FakeSessionStore : SessionStore {
    override val state: StateFlow<SessionState> = MutableStateFlow(SessionState.SignedOut)
    override suspend fun refresh() = Unit
    override suspend fun save(session: SessionSnapshot) = Unit
    override suspend fun updateTokens(accessToken: String, refreshToken: String) = Unit
    override suspend fun clear() = Unit
    override fun accessToken(): String = "test-token"
}
