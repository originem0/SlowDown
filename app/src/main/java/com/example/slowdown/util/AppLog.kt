package com.sharonZ.slowdown.util

import android.util.Log
import com.sharonZ.slowdown.BuildConfig

/**
 * 日志包装：release 构建关闭 debug 级日志。
 *
 * 原因：服务会在每个无障碍事件上打日志（记录用户打开的每个应用包名），
 * release 又未启用 R8 压缩，原生 Log.d 会全部留在产物里——既是持续的
 * CPU/IO 开销，也把用户行为模式泄漏到 logcat。错误与警告保留，便于排障。
 */
object AppLog {

    fun d(tag: String, msg: String) {
        if (BuildConfig.DEBUG) Log.d(tag, msg)
    }

    fun w(tag: String, msg: String) {
        Log.w(tag, msg)
    }

    fun e(tag: String, msg: String, tr: Throwable? = null) {
        if (tr != null) Log.e(tag, msg, tr) else Log.e(tag, msg)
    }
}
