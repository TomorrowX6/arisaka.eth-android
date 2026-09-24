package eth.arisaka.writer

import kotlinx.coroutines.CancellationException

/** Invalidates results from requests that began before a login or logout. */
internal class SessionGate {
    private var generation = 0L

    fun capture(): Long = generation

    fun invalidate() {
        generation++
    }

    fun isCurrent(captured: Long): Boolean = captured == generation

    fun requireCurrent(captured: Long) {
        if (!isCurrent(captured)) throw CancellationException("Login session changed")
    }

    suspend fun <T> call(captured: Long, request: suspend () -> T): T {
        requireCurrent(captured)
        val result = request()
        requireCurrent(captured)
        return result
    }
}
