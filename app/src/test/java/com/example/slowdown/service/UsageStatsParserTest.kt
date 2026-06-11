package com.sharonZ.slowdown.service

import com.sharonZ.slowdown.service.ForegroundEvent.Kind.TO_BACKGROUND
import com.sharonZ.slowdown.service.ForegroundEvent.Kind.TO_FOREGROUND
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * Bug #2 的解析核心测试。重点回归：
 * - 跨应用绝不串数据（旧实现的全局 accumulatedRealtimeMs 缓冲会把 A 的时长记到 B 头上）
 * - 重复 RESUMED 不丢时长
 * - 跨午夜会话的窗口内部分被正确计入
 */
class UsageStatsParserTest {

    private val windowStart = 1_000_000L
    private val windowEnd = 2_000_000L
    private val monitored = setOf("app.a", "app.b")

    private fun fg(pkg: String, ts: Long) = ForegroundEvent(pkg, TO_FOREGROUND, ts)
    private fun bg(pkg: String, ts: Long) = ForegroundEvent(pkg, TO_BACKGROUND, ts)

    private fun parse(vararg events: ForegroundEvent) =
        UsageStatsParser.foregroundMsByPackage(events.toList(), windowStart, windowEnd, monitored)

    @Test
    fun `simple session is summed`() {
        val result = parse(fg("app.a", 1_100_000), bg("app.a", 1_160_000))
        assertEquals(60_000L, result["app.a"])
    }

    @Test
    fun `multiple sessions accumulate`() {
        val result = parse(
            fg("app.a", 1_100_000), bg("app.a", 1_160_000),
            fg("app.a", 1_300_000), bg("app.a", 1_330_000)
        )
        assertEquals(90_000L, result["app.a"])
    }

    @Test
    fun `session still open at window end counts up to window end`() {
        val result = parse(fg("app.a", 1_900_000))
        assertEquals(100_000L, result["app.a"])
    }

    @Test
    fun `interleaved apps never contaminate each other`() {
        // A 用 60s，B 用 30s，事件交错 —— 各自独立计算
        val result = parse(
            fg("app.a", 1_100_000),
            bg("app.a", 1_160_000),
            fg("app.b", 1_160_000),
            bg("app.b", 1_190_000),
            fg("app.a", 1_500_000),
            bg("app.a", 1_500_500)
        )
        assertEquals(60_500L, result["app.a"])
        assertEquals(30_000L, result["app.b"])
    }

    @Test
    fun `duplicate RESUMED keeps the earliest start instead of losing time`() {
        // 同应用内多 Activity：第二个 RESUMED 在 PAUSED 之前到达。
        // 旧实现覆盖起点 → 只计 1_150_000..1_200_000；正确应计 1_100_000..1_200_000
        val result = parse(
            fg("app.a", 1_100_000),
            fg("app.a", 1_150_000),
            bg("app.a", 1_200_000)
        )
        assertEquals(100_000L, result["app.a"])
    }

    @Test
    fun `orphan PAUSE as first event counts from window start - midnight crossing`() {
        // 23:50 打开（窗口外），00:10 暂停：旧实现完全忽略，少计 10 分钟
        val result = parse(bg("app.a", 1_600_000))
        assertEquals(600_000L, result["app.a"])
    }

    @Test
    fun `orphan PAUSE mid-stream is ignored as noise`() {
        val result = parse(
            fg("app.a", 1_100_000), bg("app.a", 1_160_000),
            bg("app.a", 1_500_000)  // 无配对 RESUMED 的中途 PAUSED
        )
        assertEquals(60_000L, result["app.a"])
    }

    @Test
    fun `unmonitored packages are skipped`() {
        val result = parse(fg("app.other", 1_100_000), bg("app.other", 1_900_000))
        assertFalse(result.containsKey("app.other"))
    }

    @Test
    fun `zero or negative durations are not recorded`() {
        val result = parse(fg("app.a", 1_500_000), bg("app.a", 1_500_000))
        assertFalse(result.containsKey("app.a"))
    }

    @Test
    fun `timestamps outside window are clamped`() {
        // RESUMED 早于窗口起点（理论上 queryEvents 不会返回，防御性钳制）
        val result = parse(fg("app.a", 500_000), bg("app.a", 1_100_000))
        assertEquals(100_000L, result["app.a"])
    }
}
