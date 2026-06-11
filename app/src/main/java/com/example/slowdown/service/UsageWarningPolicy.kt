package com.sharonZ.slowdown.service

/**
 * 使用时长警告的决策核心（纯函数，可单元测试）。
 *
 * 从 UsageTrackingManager.checkUsageWarning 中提取——此前阈值逻辑埋在
 * Android 依赖里无法测试，测试文件只能复制一份逻辑（UsageWarningThresholdsTest），
 * 测的永远不是生产代码。
 */
object UsageWarningPolicy {

    /** 软提醒阈值：使用量达到限额的 80% */
    const val WARNING_THRESHOLD = 0.80

    const val LIMIT_MODE_STRICT = "strict"

    /**
     * @param usedMinutes 今日已用分钟数
     * @param dailyLimitMinutes 每日限额；null 或 <=0 视为无限制（旧实现对 0 会除零得
     *        Infinity 直接触发强制关闭，这里显式挡掉）
     * @return 应触发的警告类型，null = 无需警告
     */
    fun decideWarning(
        usedMinutes: Int,
        dailyLimitMinutes: Int?,
        limitMode: String
    ): UsageWarningType? {
        if (dailyLimitMinutes == null || dailyLimitMinutes <= 0) return null

        val usageRatio = usedMinutes.toDouble() / dailyLimitMinutes
        return when {
            usageRatio >= 1.0 ->
                if (limitMode == LIMIT_MODE_STRICT) UsageWarningType.LIMIT_REACHED_STRICT
                else UsageWarningType.LIMIT_REACHED_SOFT
            usageRatio >= WARNING_THRESHOLD -> UsageWarningType.SOFT_REMINDER
            else -> null
        }
    }
}
