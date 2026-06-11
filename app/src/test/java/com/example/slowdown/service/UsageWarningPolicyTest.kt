package com.sharonZ.slowdown.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 警告阈值决策测试 —— 测的是真实生产函数 UsageWarningPolicy.decideWarning。
 * 取代旧的 UsageWarningThresholdsTest（那份测试把逻辑复制进测试文件，
 * 生产代码改了测试也不会发现）。
 */
class UsageWarningPolicyTest {

    @Test
    fun `below 80 percent returns null`() {
        assertNull(UsageWarningPolicy.decideWarning(47, 60, "soft"))
    }

    @Test
    fun `at exactly 80 percent returns soft reminder`() {
        assertEquals(
            UsageWarningType.SOFT_REMINDER,
            UsageWarningPolicy.decideWarning(48, 60, "soft")
        )
    }

    @Test
    fun `between 80 and 100 percent returns soft reminder`() {
        assertEquals(
            UsageWarningType.SOFT_REMINDER,
            UsageWarningPolicy.decideWarning(59, 60, "soft")
        )
    }

    @Test
    fun `at 100 percent soft mode returns limit reached soft`() {
        assertEquals(
            UsageWarningType.LIMIT_REACHED_SOFT,
            UsageWarningPolicy.decideWarning(60, 60, "soft")
        )
    }

    @Test
    fun `at 100 percent strict mode returns limit reached strict`() {
        assertEquals(
            UsageWarningType.LIMIT_REACHED_STRICT,
            UsageWarningPolicy.decideWarning(60, 60, "strict")
        )
    }

    @Test
    fun `over 100 percent strict mode returns limit reached strict`() {
        assertEquals(
            UsageWarningType.LIMIT_REACHED_STRICT,
            UsageWarningPolicy.decideWarning(70, 60, "strict")
        )
    }

    @Test
    fun `no limit returns null`() {
        assertNull(UsageWarningPolicy.decideWarning(999, null, "strict"))
    }

    @Test
    fun `zero limit returns null instead of dividing by zero`() {
        // 旧实现 0 限额会除零得 Infinity → 直接强制关闭
        assertNull(UsageWarningPolicy.decideWarning(5, 0, "strict"))
    }

    @Test
    fun `negative limit returns null`() {
        assertNull(UsageWarningPolicy.decideWarning(5, -10, "strict"))
    }

    @Test
    fun `zero usage with valid limit returns null`() {
        assertNull(UsageWarningPolicy.decideWarning(0, 60, "strict"))
    }
}
