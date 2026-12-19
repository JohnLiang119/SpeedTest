package com.johnliang119.speedtest.core

/** `/cdn-cgi/trace` 的純文字回應（每行 key=value）解析。 */
object Trace {
    fun parse(text: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (line in text.lineSequence()) {
            val eq = line.indexOf('=')
            if (eq > 0) out[line.substring(0, eq).trim()] = line.substring(eq + 1).trim()
        }
        return out
    }
}
