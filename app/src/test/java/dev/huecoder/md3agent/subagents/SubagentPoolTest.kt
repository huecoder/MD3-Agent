package dev.huecoder.md3agent.subagents

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SubagentPoolTest {
    private fun TestScope.pool(size: Int = 4) = SubagentPool({ size }) { currentTime }

    @Test
    fun `never runs more than its size at once and finishes everything`() = runTest {
        val pool = pool()
        var running = 0
        var peak = 0
        var done = 0
        val jobs = List(12) {
            launch {
                pool.use {
                    pool.warmedUp()
                    running++
                    peak = maxOf(peak, running)
                    delay(20_000)
                    running--
                    done++
                }
            }
        }
        jobs.forEach { it.join() }
        assertEquals(4, peak)
        assertEquals(12, done)
    }

    @Test
    fun `the first one warms the cache before the rest start`() = runTest {
        val pool = pool()
        val starts = mutableListOf<Long>()
        val gate = CompletableDeferred<Unit>()
        repeat(3) { launch { pool.use { starts += currentTime; gate.await() } } }
        runCurrent()
        assertEquals(listOf(0L), starts)
        advanceTimeBy(2_000)
        pool.warmedUp()
        runCurrent()
        assertEquals(listOf(0L, 2_000L), starts)
        advanceTimeBy(SubagentPool.LAUNCH_GAP_MS + 1)
        assertEquals(3, starts.size)
        gate.complete(Unit)
    }

    @Test
    fun `a silent first one does not hold the others forever`() = runTest {
        val pool = pool()
        val starts = mutableListOf<Long>()
        val gate = CompletableDeferred<Unit>()
        repeat(2) { launch { pool.use { starts += currentTime; gate.await() } } }
        advanceTimeBy(SubagentPool.WARM_UP_MS + 1)
        assertEquals(listOf(0L, SubagentPool.WARM_UP_MS), starts)
        gate.complete(Unit)
    }

    @Test
    fun `rate limits shrink the pool and it recovers later`() = runTest {
        val pool = pool()
        var running = 0
        val gates = List(8) { CompletableDeferred<Unit>() }
        gates.forEach { gate -> launch { pool.use { running++; pool.warmedUp(); gate.await(); running-- } } }
        advanceTimeBy(5_000)
        assertEquals(4, running)
        pool.rateLimited()
        gates.take(3).forEach { it.complete(Unit) }
        advanceTimeBy(20_000)
        assertEquals(3, running)
        advanceTimeBy(SubagentPool.RECOVERY_MS)
        assertEquals(4, running)
        gates.forEach { it.complete(Unit) }
    }

    @Test
    fun `cancelling one that waits frees nothing and blocks nobody`() = runTest {
        val pool = pool(size = 1)
        val gate = CompletableDeferred<Unit>()
        var last = false
        launch { pool.use { gate.await() } }
        runCurrent()
        val waiting = launch { pool.use { error("must not start") } }
        launch { pool.use { last = true } }
        runCurrent()
        waiting.cancel()
        gate.complete(Unit)
        advanceTimeBy(10_000)
        assertTrue(last)
    }
}
