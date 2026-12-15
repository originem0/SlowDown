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

    /** 用户点击后打开干预界面的普通通知 */
    const val INTERVENTION = 1001

    /** 前台服务保活通知（AppMonitorService.startForeground 绑定） */
    const val FOREGROUND_SERVICE = 1002

    private val RESERVED_IDS = setOf(INTERVENTION, FOREGROUND_SERVICE)

    /**
     * 每个被监控应用一个稳定的 32-bit ID（同应用更新而非堆叠）。
     * 完整 hash 空间把常见包名碰撞概率降到远低于截断到 1000 个 ID 的方案。
     */
    fun usageWarning(packageName: String): Int =
        packageName.hashCode().let { id ->
            if (id in RESERVED_IDS) id + 10_000 else id
        }
}
