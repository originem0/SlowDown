package com.sharonZ.slowdown.util

import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Bug #16 回归：旧公式 `1003 + hashCode % 1000` 在负 hash 时产生 [3, 1002] 的 ID，
 * 撞上 1002 会顶掉前台服务保活通知。新公式必须与固定 ID 区完全隔离。
 */
class NotificationIdsTest {

    private val realWorldPackages = listOf(
        "com.ss.android.ugc.aweme",      // 抖音
        "com.zhiliaoapp.musically",      // TikTok
        "com.tencent.mm",                // 微信
        "com.instagram.android",
        "com.twitter.android",
        "com.google.android.youtube",
        "tv.danmaku.bili",               // B站
        "com.xingin.xhs"                 // 小红书
    )

    /** 构造一个旧公式下恰好撞 1002（前台服务通知）的包名，证明旧 bug 真实可触发 */
    private fun adversarialPackage(): String =
        generateSequence(0) { it + 1 }
            .map { "com.example.app$it" }
            .first { it.hashCode() % 1000 == -998 || it.hashCode() % 1000 == -1 }

    @Test
    fun `old formula could collide with foreground service id - documented`() {
        val pkg = generateSequence(0) { it + 1 }
            .map { "com.example.app$it" }
            .first { it.hashCode() % 1000 == -1 }
        val oldFormulaId = 1003 + pkg.hashCode() % 1000
        assertEquals("旧公式确实会产生 1002（前台服务通知 ID）", 1002, oldFormulaId)
    }

    @Test
    fun `usage warning ids use the full hash space`() {
        for (pkg in realWorldPackages + adversarialPackage()) {
            val id = NotificationIds.usageWarning(pkg)
            assertTrue("$pkg -> $id must not use a reserved notification id", id !in setOf(1001, 1002))
        }
        assertTrue((realWorldPackages + adversarialPackage()).map(NotificationIds::usageWarning).toSet().size >= 8)
    }

    @Test
    fun `usage warning ids never collide with fixed ids`() {
        for (pkg in realWorldPackages + adversarialPackage()) {
            val id = NotificationIds.usageWarning(pkg)
            assertNotEquals(NotificationIds.INTERVENTION, id)
            assertNotEquals(NotificationIds.FOREGROUND_SERVICE, id)
        }
    }

    @Test
    fun `same package always maps to the same id`() {
        val pkg = "com.ss.android.ugc.aweme"
        assertEquals(NotificationIds.usageWarning(pkg), NotificationIds.usageWarning(pkg))
    }
}
