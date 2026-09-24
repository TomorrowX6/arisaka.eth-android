package eth.arisaka.writer

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionGateTest {
    @Test
    fun logoutDiscardsAnInFlightRefreshResultBeforeItCanBeStored() = runBlocking {
        val gate = SessionGate()
        val session = gate.capture()
        val response = CompletableDeferred<String>()
        var storedToken: String? = null
        val refresh = async(start = CoroutineStart.UNDISPATCHED) {
            storedToken = gate.call(session) { response.await() }
        }

        gate.invalidate()
        response.complete("new-access-token")

        assertTrue(runCatching { refresh.await() }.exceptionOrNull() is CancellationException)
        assertEquals(null, storedToken)
    }

    @Test
    fun staleSessionCannotStartARequestButNewSessionCan() = runBlocking {
        val gate = SessionGate()
        val oldSession = gate.capture()
        gate.invalidate()
        var called = false

        assertTrue(runCatching {
            gate.call(oldSession) {
                called = true
                "old"
            }
        }.exceptionOrNull() is CancellationException)
        assertFalse(called)
        assertEquals("new", gate.call(gate.capture()) { "new" })
    }
}
