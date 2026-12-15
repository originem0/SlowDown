package com.sharonZ.slowdown.util

import java.text.Normalizer

/** 同时匹配全角输入、名称和包名。 */
fun AppInfo.matches(query: String): Boolean {
    val term = Normalizer.normalize(query.trim(), Normalizer.Form.NFKC)
    return term.isEmpty() || packageName.contains(term, ignoreCase = true) ||
        Normalizer.normalize(appName, Normalizer.Form.NFKC).contains(term, ignoreCase = true)
}
