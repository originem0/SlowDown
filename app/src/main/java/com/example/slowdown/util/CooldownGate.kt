package com.sharonZ.slowdown.util

import java.util.concurrent.ConcurrentHashMap

/**
 * 按 key 的冷却闸门：check-and-set 原子化（Bug #18）。
 *
 * 旧实现 checkCooldown() 与 updateCooldown() 是两次独立 Map 操作，
 * 中间隔着 suspend 点（读 DataStore 取倒计时配置），两个并发检查
 * 可以同时通过 → 同一应用双弹窗。ConcurrentHashMap.compute 对单 key
 * 原子执行"过期则占用"，关闭这个窗口。
 *
 * @param now 可注入时钟，便于单元测试
 */
class CooldownGate(private val now: () -> Long = System::currentTimeMillis) {

    private val lastFired = ConcurrentHashMap<String, Long>()

    /**
     * 若 key 的冷却已过期则占用之（写入当前时间）并返回 true；否则返回 false。
     * 占用与判断在同一原子操作内完成。
     */
    fun tryAcquire(key: String, cooldownMs: Long): Boolean {
        val t = now()
        var acquired = false
        lastFired.compute(key) { _, last ->
            if (last == null || t - last >= cooldownMs) {
                acquired = true
                t
            } else {
                last
            }
        }
        return acquired
    }

    /** 查询剩余冷却毫秒数（仅用于日志/展示，勿用于判断后再占用） */
    fun remainingMs(key: String, cooldownMs: Long): Long {
        val last = lastFired[key] ?: return 0
        return (last + cooldownMs - now()).coerceAtLeast(0)
    }

    fun clear() = lastFired.clear()

    /** 清理超过 maxAgeMs 未触发的条目，防止 Map 无限增长 */
    fun cleanupOlderThan(maxAgeMs: Long): Int {
        val t = now()
        var cleaned = 0
        lastFired.entries.removeIf { entry ->
            val stale = t - entry.value > maxAgeMs
            if (stale) cleaned++
            stale
        }
        return cleaned
    }
}
