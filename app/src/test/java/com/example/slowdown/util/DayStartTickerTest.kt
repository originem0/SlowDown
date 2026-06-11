package com.sharonZ.slowdown.util

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

/**
 * Bug #9：跨午夜后"今日"边界必须翻转。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DayStartTickerTest {

    private val dayMs = 24 * 60 * 60 * 1000L

    @Test
    fun `todayStartMs is midnight of the current day`() {
        val ticker = DayStartTicker()
        val start = ticker.todayStartMs()
        val cal = Calendar.getInstance().apply { timeInMillis = start }
        assertEquals(0, cal.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, cal.get(Calendar.MINUTE))
        assertEquals(0, cal.get(Calendar.SECOND))
        assertEquals(0, cal.get(Calendar.MILLISECOND))
    }

    @Test
    fun `flow emits new day start after crossing midnight`() = runTest {
        var fakeNow = System.currentTimeMillis()
        val ticker = DayStartTicker { fakeNow }
        val firstStart = ticker.todayStartMs()

        val emissions = mutableListOf<Long>()
        val job = launch { ticker.dayStartFlow().take(2).toList(emissions) }
        runCurrent()
        assertEquals("订阅时立即发射当天零点", listOf(firstStart), emissions)

        // 把假时钟推到午夜之后，再放行虚拟延时
        val sleepMs = (firstStart + dayMs - fakeNow).coerceAtLeast(1000) + 1000
        fakeNow += sleepMs
        advanceTimeBy(sleepMs)
        runCurrent()
        job.join()

        assertEquals(2, emissions.size)
        assertEquals(
            "第二次发射必须是新一天的零点",
            DayStartTicker { fakeNow }.todayStartMs(),
            emissions[1]
        )
    }
}
