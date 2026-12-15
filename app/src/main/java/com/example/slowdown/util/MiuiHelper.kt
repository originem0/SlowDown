package com.sharonZ.slowdown.util

import android.content.Context
import android.os.Build

/**
 * MIUI 特定功能帮助类
 *
 * 小米在 MIUI 中增加了 "后台弹出界面" 权限限制，默认禁止应用从后台启动 Activity。
 * 通过设置 Intent 的 mMiuiFlags = 0x2 可以绕过这个限制。
 *
 * 参考: https://ljd1996.github.io/2021/01/26/Android后台启动的实践之路二/
 */
object MiuiHelper {

    private const val TAG = "SlowDown"

    /**
     * 检查是否是 MIUI 系统
     */
    fun isMiui(): Boolean {
        return Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true)
    }

    /**
     * 检查应用是否有 MIUI 后台弹出界面权限
     * OpCode 10021 = OP_BACKGROUND_START_ACTIVITY
     *
     * 三态返回是刻意设计：检测手段本身是反射调用 MIUI 内部 API，
     * ROM 升级随时可能让它失效。"检测不出来"和"被用户拒绝"必须区分——
     * 前者绝不能触发任何自动降级行为（如关闭保护服务）。
     */
    fun backgroundStartStatus(context: Context): BackgroundStartStatus {
        if (!isMiui()) {
            return BackgroundStartStatus.GRANTED // 非 MIUI 无此限制
        }

        return try {
            val appOpsManager = context.getSystemService(Context.APP_OPS_SERVICE)
            val opCode = 10021 // MIUI's OP_BACKGROUND_START_ACTIVITY

            // 使用反射调用 checkOpNoThrow
            val checkOpMethod = appOpsManager.javaClass.getMethod(
                "checkOpNoThrow",
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                String::class.java
            )

            val uid = android.os.Process.myUid()
            val result = checkOpMethod.invoke(appOpsManager, opCode, uid, context.packageName) as Int

            // 0 = MODE_ALLOWED, 1 = MODE_IGNORED, 2 = MODE_ERRORED, 3 = MODE_DEFAULT
            val allowed = result == 0 || result == 3
            AppLog.d(TAG, "[MiuiHelper] backgroundStartStatus check: opCode=$opCode, result=$result, allowed=$allowed")
            if (allowed) BackgroundStartStatus.GRANTED else BackgroundStartStatus.DENIED
        } catch (e: Exception) {
            AppLog.e(TAG, "[MiuiHelper] Failed to check backgroundStartStatus: ${e.message}")
            BackgroundStartStatus.UNKNOWN
        }
    }
}

/**
 * MIUI"后台弹出界面"权限的检测结果。
 * UNKNOWN = 反射检测失败（内部 API 变更等），不代表权限被拒绝。
 */
enum class BackgroundStartStatus {
    GRANTED,
    DENIED,
    UNKNOWN
}

