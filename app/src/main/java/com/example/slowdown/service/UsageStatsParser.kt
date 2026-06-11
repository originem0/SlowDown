package com.sharonZ.slowdown.service

/**
 * 与 Android UsageEvents 解耦的中性前台事件，便于纯 JVM 单元测试。
 * 由 SlowDownRepository 的事件适配层从 UsageStatsManager 转换而来。
 */
data class ForegroundEvent(
    val packageName: String,
    val kind: Kind,
    val timestampMs: Long
) {
    enum class Kind { TO_FOREGROUND, TO_BACKGROUND }
}

/**
 * UsageStats 事件流 → 每应用前台毫秒数的唯一解析实现。
 *
 * 此前同样的解析逻辑复制了三份（UsageTrackingManager.syncUsageStats、
 * SlowDownRepository.syncAllMonitoredAppsUsage、syncAppUsage），且都有两个缺陷：
 * 1. 重复 RESUMED 会覆盖起点，丢失先前时长（同应用多 Activity 切换场景）
 * 2. 跨窗口起点的会话（如跨午夜）的孤儿 PAUSED 被直接忽略，少计窗口内部分
 */
object UsageStatsParser {

    fun foregroundMsByPackage(
        events: List<ForegroundEvent>,
        windowStartMs: Long,
        windowEndMs: Long,
        monitoredPackages: Set<String>
    ): Map<String, Long> {
        val totals = mutableMapOf<String, Long>()
        val openSince = mutableMapOf<String, Long>()
        // 记录"已见过该包的事件"：孤儿 PAUSED 只在它是该包首个事件时才回溯到窗口起点，
        // 中途出现的无配对 PAUSED 视为事件流噪声忽略，避免从窗口起点重复多计
        val seen = mutableSetOf<String>()

        for (event in events) {
            val pkg = event.packageName
            if (pkg !in monitoredPackages) continue
            // 防御乱序/越界时间戳
            val ts = event.timestampMs.coerceIn(windowStartMs, windowEndMs)

            when (event.kind) {
                ForegroundEvent.Kind.TO_FOREGROUND -> {
                    // 已在前台则忽略重复 RESUMED，保留最早起点
                    if (pkg !in openSince) openSince[pkg] = ts
                }
                ForegroundEvent.Kind.TO_BACKGROUND -> {
                    val start = openSince.remove(pkg)
                    val effectiveStart = when {
                        start != null -> start
                        pkg !in seen -> windowStartMs  // 会话跨窗口起点（如跨午夜）
                        else -> null                    // 中途孤儿 PAUSED：噪声
                    }
                    if (effectiveStart != null) {
                        val duration = ts - effectiveStart
                        if (duration > 0) totals.merge(pkg, duration, Long::plus)
                    }
                }
            }
            seen.add(pkg)
        }

        // 窗口结束时仍在前台的会话，计到窗口终点
        for ((pkg, start) in openSince) {
            val duration = windowEndMs - start
            if (duration > 0) totals.merge(pkg, duration, Long::plus)
        }

        return totals
    }
}
