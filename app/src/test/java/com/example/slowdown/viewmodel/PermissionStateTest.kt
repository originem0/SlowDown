package com.sharonZ.slowdown.viewmodel

import com.sharonZ.slowdown.util.BackgroundStartStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PermissionState 三态决策矩阵（Bug #4 的纯逻辑部分）。
 *
 * 核心契约：
 * - UNKNOWN（检测失败）不阻断开关、不触发自动关闭，但 UI 显示为未确认
 * - DENIED（确定性拒绝）阻断 + 自动关闭 + 出现在缺失列表
 * - 核心权限（无障碍/悬浮窗/使用统计）缺失始终触发自动关闭
 */
class PermissionStateTest {

    private fun allGranted(
        isMiui: Boolean = true,
        popup: BackgroundStartStatus = BackgroundStartStatus.GRANTED
    ) = PermissionState(
        accessibilityEnabled = true,
        overlayEnabled = true,
        usageStatsEnabled = true,
        batteryOptimizationDisabled = true,
        isMiui = isMiui,
        miuiBackgroundPopup = popup
    )

    @Test
    fun `UNKNOWN does not block enabling and does not auto-disable`() {
        val state = allGranted(popup = BackgroundStartStatus.UNKNOWN)
        assertTrue("UNKNOWN 不能把用户挡在开关外", state.allRequiredPermissionsGranted)
        assertFalse("UNKNOWN 绝不触发自动关闭", state.shouldAutoDisableService)
    }

    @Test
    fun `UNKNOWN still shows as unconfirmed in UI`() {
        val state = allGranted(popup = BackgroundStartStatus.UNKNOWN)
        assertFalse("UI 上显示未确认，引导用户检查", state.miuiBackgroundPopupGranted)
    }

    @Test
    fun `DENIED blocks and auto-disables and is listed as missing`() {
        val state = allGranted(popup = BackgroundStartStatus.DENIED)
        assertFalse(state.allRequiredPermissionsGranted)
        assertTrue(state.shouldAutoDisableService)
        assertTrue(state.missingRequiredPermissions.isNotEmpty())
    }

    @Test
    fun `GRANTED on MIUI is fully clean`() {
        val state = allGranted(popup = BackgroundStartStatus.GRANTED)
        assertTrue(state.allRequiredPermissionsGranted)
        assertFalse(state.shouldAutoDisableService)
        assertTrue(state.miuiBackgroundPopupGranted)
        assertEquals(emptyList<String>(), state.missingRequiredPermissions)
    }

    @Test
    fun `non-MIUI ignores popup status entirely`() {
        val state = allGranted(isMiui = false, popup = BackgroundStartStatus.DENIED)
        assertTrue(state.allRequiredPermissionsGranted)
        assertFalse(state.shouldAutoDisableService)
    }

    @Test
    fun `missing accessibility always auto-disables`() {
        val state = allGranted().copy(accessibilityEnabled = false)
        assertTrue(state.shouldAutoDisableService)
        assertFalse(state.allRequiredPermissionsGranted)
    }

    @Test
    fun `missing overlay always auto-disables`() {
        val state = allGranted().copy(overlayEnabled = false)
        assertTrue(state.shouldAutoDisableService)
    }

    @Test
    fun `missing usage stats always auto-disables`() {
        val state = allGranted().copy(usageStatsEnabled = false)
        assertTrue(state.shouldAutoDisableService)
    }
}
