package dev.huecoder.md3agent.subagents

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

class SubagentPool(private val limit: () -> Int, private val clock: () -> Long = System::currentTimeMillis) {
    private val entrance = Mutex()
    private val lock = Any()
    private val changes = MutableStateFlow(0)
    private var active = 0
    private var cut = 0
    private val capacity: Int get() = (limit() - cut).coerceAtLeast(1)
    private var warm = false
    private var warmBy = 0L
    private var nextLaunchAt = 0L
    private var capacityChangedAt = 0L

    suspend fun <T> use(block: suspend () -> T): T {
        entrance.withLock { enter() }
        try {
            return block()
        } finally {
            change { active-- }
        }
    }

    fun warmedUp() {
        if (synchronized(lock) { warm }) return
        change { warm = true }
    }

    fun rateLimited() = change {
        val now = clock()
        if (now - capacityChangedAt >= SHRINK_GAP_MS || cut == 0) {
            cut = (limit() - (minOf(capacity, active) - 1).coerceAtLeast(1)).coerceAtLeast(0)
            capacityChangedAt = now
        }
        nextLaunchAt = maxOf(nextLaunchAt, now + LIMITED_LAUNCH_GAP_MS)
    }

    private suspend fun enter() {
        while (true) {
            val seen = changes.value
            val waitMs = synchronized(lock) { tryEnter(clock()) }
            if (waitMs == 0L) return
            withTimeoutOrNull(waitMs) { changes.first { it != seen } }
        }
    }

    private fun tryEnter(now: Long): Long {
        if (cut > 0 && now - capacityChangedAt >= RECOVERY_MS) {
            cut--
            capacityChangedAt = now
        }
        if (active >= capacity) return RECHECK_MS
        if (active > 0 && !warm && now < warmBy) return warmBy - now
        if (now < nextLaunchAt) return nextLaunchAt - now
        if (active == 0) {
            warm = false
            warmBy = now + WARM_UP_MS
        }
        active++
        nextLaunchAt = now + LAUNCH_GAP_MS
        return 0L
    }

    private fun change(action: () -> Unit) {
        synchronized(lock) { action() }
        changes.update { it + 1 }
    }

    companion object {
        const val WARM_UP_MS = 5_000L
        const val LAUNCH_GAP_MS = 700L
        const val LIMITED_LAUNCH_GAP_MS = 3_000L
        const val SHRINK_GAP_MS = 2_000L
        const val RECOVERY_MS = 60_000L
        private const val RECHECK_MS = 5_000L
    }
}
