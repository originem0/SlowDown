package com.sharonZ.slowdown.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger

/**
 * Bug #18：cooldown 检查与占用必须原子。
 */
class CooldownGateTest {

    @Test
    fun `first acquire succeeds and second within cooldown fails`() {
        var fakeNow = 1_000_000L
        val gate = CooldownGate { fakeNow }

        assertTrue(gate.tryAcquire("app.a", 60_000))
        fakeNow += 30_000
        assertFalse("冷却期内不得再次通过", gate.tryAcquire("app.a", 60_000))
    }

    @Test
    fun `acquire succeeds again after cooldown expires`() {
        var fakeNow = 1_000_000L
        val gate = CooldownGate { fakeNow }

        assertTrue(gate.tryAcquire("app.a", 60_000))
        fakeNow += 60_000
        assertTrue("冷却到期后应放行", gate.tryAcquire("app.a", 60_000))
    }

    @Test
    fun `keys are independent`() {
        val gate = CooldownGate { 1_000_000L }
        assertTrue(gate.tryAcquire("app.a", 60_000))
        assertTrue("不同 key 互不影响", gate.tryAcquire("app.b", 60_000))
    }

    @Test
    fun `clear resets all cooldowns`() {
        var fakeNow = 1_000_000L
        val gate = CooldownGate { fakeNow }
        assertTrue(gate.tryAcquire("app.a", 60_000))
        gate.clear()
        assertTrue("清空后立即可再触发", gate.tryAcquire("app.a", 60_000))
    }

    @Test
    fun `cleanup removes only stale entries`() {
        var fakeNow = 1_000_000L
        val gate = CooldownGate { fakeNow }
        gate.tryAcquire("old", 1_000)
        fakeNow += 100_000
        gate.tryAcquire("fresh", 1_000)

        val cleaned = gate.cleanupOlderThan(50_000)

        assertEquals(1, cleaned)
        // old 被清掉 → 可立即重新触发；fresh 仍在冷却
        assertTrue(gate.tryAcquire("old", 60_000))
        assertFalse(gate.tryAcquire("fresh", 60_000))
    }

    @Test
    fun `concurrent acquires admit exactly one winner`() {
        // 复现旧 bug 的并发场景：N 个线程同时检查同一 key，只能有一个通过
        val gate = CooldownGate { 1_000_000L }
        val threads = 16
        val ready = CountDownLatch(threads)
        val go = CountDownLatch(1)
        val winners = AtomicInteger(0)

        val pool = (1..threads).map {
            Thread {
                ready.countDown()
                go.await()
                if (gate.tryAcquire("app.a", 60_000)) winners.incrementAndGet()
            }.apply { start() }
        }

        ready.await()
        go.countDown()
        pool.forEach { it.join() }

        assertEquals("并发下必须恰好一个赢家", 1, winners.get())
    }
}
