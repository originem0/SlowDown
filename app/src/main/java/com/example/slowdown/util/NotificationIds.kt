package com.sharonZ.slowdown.util

/**
 * 通知 ID 的唯一权威来源。
 *
 * 历史 bug（#16）：使用警告通知曾用 `1003 + packageName.hashCode() % 1000` 计算 ID。
 * Kotlin 的 % 保留符号，负 hash 会产生 [3, 1002] 区间的 ID——撞上 1002 时会
 * 顶掉前台服务保活通知，且对该包名是确定性复现。
 *
 * 现在固定 ID 与动态 ID 分区隔离：动态区从 2000 起，永不重叠。
 */
object NotificationIds {

    /** 干预弹窗通知（Full-Screen Intent 回退方案用） */
    const val INTERVENTION = 1001

    /** 前台服务保活通知（AppMonitorService.startForeground 绑定） */
    const val FOREGROUND_SERVICE = 1002

    private const val USAGE_WARNING_BASE = 2000
    private const val USAGE_WARNING_RANGE = 1000

    /**
     * 每个被监控应用一个稳定的使用警告通知 ID（同应用更新而非堆叠）。
     * floorMod 保证非负；结果落在 [2000, 2999]，与固定 ID 区隔离。
     */
    fun usageWarning(packageName: String): Int =
        USAGE_WARNING_BASE + Math.floorMod(packageName.hashCode(), USAGE_WARNING_RANGE)
}
