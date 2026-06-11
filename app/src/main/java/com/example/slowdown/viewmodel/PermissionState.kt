package com.sharonZ.slowdown.viewmodel

import com.sharonZ.slowdown.R
import com.sharonZ.slowdown.util.BackgroundStartStatus

/**
 * 权限状态数据类，供多个 ViewModel 复用
 */
data class PermissionState(
    // === 必要权限（核心功能必须）===
    val accessibilityEnabled: Boolean = false,           // 无障碍服务 - 检测应用启动
    val overlayEnabled: Boolean = false,                 // 悬浮窗权限 - 显示弹窗
    val usageStatsEnabled: Boolean = false,              // 使用统计权限 - 追踪使用时长

    // === 建议权限（提升稳定性）===
    val batteryOptimizationDisabled: Boolean = false,    // 电池优化 - 防止后台被杀

    // === MIUI 特殊权限 ===
    val isMiui: Boolean = false,
    // MIUI 后台弹出权限 - 三态检测结果（反射检测可能失败 → UNKNOWN）
    val miuiBackgroundPopup: BackgroundStartStatus = BackgroundStartStatus.UNKNOWN,
    // 以下权限无法通过 API 检测，使用用户确认方式（建议权限）
    val miuiAutoStartConfirmed: Boolean = false,         // 自启动
    val miuiBackgroundPopupConfirmed: Boolean = false,   // 用户确认（备用）
    val miuiBatterySaverConfirmed: Boolean = false,      // 省电策略设为无限制
    val miuiLockAppConfirmed: Boolean = false            // 在最近任务中锁定应用
) {
    /**
     * UI 展示用：后台弹出权限是否确认可用。
     * UNKNOWN 显示为"未确认"，引导用户去手动检查，但不参与任何阻断/自动关闭决策。
     */
    val miuiBackgroundPopupGranted: Boolean
        get() = miuiBackgroundPopup == BackgroundStartStatus.GRANTED

    /**
     * 检查是否所有必需权限都已设置（用于：服务开关放行、隐藏权限提示横幅）。
     * 注意 UNKNOWN 不算"未授予"——检测手段失效时不能把用户挡在门外。
     */
    val allRequiredPermissionsGranted: Boolean
        get() = accessibilityEnabled &&
                overlayEnabled &&
                usageStatsEnabled &&
                (!isMiui || miuiBackgroundPopup != BackgroundStartStatus.DENIED)

    /**
     * 是否应该自动关闭保护服务。
     * 只有权限被【确定性】拒绝/缺失才返回 true；UNKNOWN（检测失败）绝不触发。
     * 这是 Bug #4 的核心修复：检测失败 ≠ 无权限。
     */
    val shouldAutoDisableService: Boolean
        get() = !accessibilityEnabled ||
                !overlayEnabled ||
                !usageStatsEnabled ||
                (isMiui && miuiBackgroundPopup == BackgroundStartStatus.DENIED)

    /**
     * 检查 MIUI 建议权限是否需要配置
     * 只有在 MIUI 设备上且核心权限已设置后才需要关注
     */
    val miuiPermissionsNeeded: Boolean
        get() = isMiui && allRequiredPermissionsGranted &&
                (!miuiAutoStartConfirmed || !miuiBatterySaverConfirmed || !miuiLockAppConfirmed)

    /**
     * 缺失的必要权限（字符串资源 ID，UI 层用 stringResource 渲染——
     * Bug #13：此前直接返回硬编码中文）
     */
    val missingRequiredPermissions: List<Int>
        get() = buildList {
            if (!accessibilityEnabled) add(R.string.accessibility_service)
            if (!overlayEnabled) add(R.string.overlay_permission)
            if (!usageStatsEnabled) add(R.string.usage_stats)
            if (isMiui && miuiBackgroundPopup == BackgroundStartStatus.DENIED) add(R.string.background_popup)
        }
}
