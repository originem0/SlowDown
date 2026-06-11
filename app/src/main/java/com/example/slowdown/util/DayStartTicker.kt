package com.sharonZ.slowdown.util

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import java.util.Calendar

/**
 * "今天从几点开始"的可观察源（Bug #9）。
 *
 * 旧实现里 getTodayCount() 等查询在 Flow 构造时把 getTodayStart() 固化成常量，
 * ViewModel 持有这些 Flow 跨过午夜后，"今日统计"仍锚在昨天零点——
 * 而熬夜刷手机恰恰是本应用的核心场景。
 *
 * dayStartFlow() 先发射当天零点，然后睡到下一个午夜再发射新的一天，
 * 下游用 flatMapLatest 重建日期边界查询。
 *
 * @param now 可注入时钟，便于单元测试
 */
class DayStartTicker(private val now: () -> Long = System::currentTimeMillis) {

    companion object {
        private const val DAY_MS = 24 * 60 * 60 * 1000L
        // 醒来时间加一秒余量，确保已越过午夜（防时钟精度抖动导致重复发射旧日期）
        private const val ROLLOVER_SLACK_MS = 1000L
    }

    /** 当前时刻所在日的 00:00:00.000（设备时区） */
    fun todayStartMs(): Long = Calendar.getInstance().apply {
        timeInMillis = now()
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    /**
     * 发射当天零点时间戳；每跨一个午夜重新发射。
     * 注意 DST 调整日（23/25 小时）下醒来时刻可能偏移一小时，
     * 醒来后用 todayStartMs() 重算保证值始终正确。
     */
    fun dayStartFlow(): Flow<Long> = flow {
        while (currentCoroutineContext().isActive) {
            val start = todayStartMs()
            emit(start)
            val nextMidnight = start + DAY_MS
            val sleepMs = (nextMidnight - now()).coerceAtLeast(ROLLOVER_SLACK_MS) + ROLLOVER_SLACK_MS
            delay(sleepMs)
        }
    }
}
