package com.johnliang119.speedtest.core

/**
 * Cloudflare `__down?bytes=0` 回應的 Server-Timing 解析。
 *
 * 實測（2026-12，TPE）回應帶兩個 header：
 *   `Server-Timing: cfSpeedEdge;dur=9, cfSpeedWorker;dur=32`
 *   `server-timing: cfL4;desc="?proto=TCP&rtt=40559&min_rtt=30799&rtt_var=11503&..."`
 * 舊版的 cfRequestDuration 已不存在。延遲 = 熱連線 TTFB − (cfSpeedEdge + cfSpeedWorker)。
 */
object ServerTiming {

    /** 一個 Server-Timing 項目：名稱與參數（參數名一律小寫，值已去掉引號）。 */
    data class Metric(val name: String, val params: Map<String, String>) {
        val dur: Double? get() = params["dur"]?.toDoubleOrNull()
        val desc: String? get() = params["desc"]
    }

    /**
     * 解析任意數量的 Server-Timing header 值（大小寫不拘的多個 header、每個以逗號分隔多個項目）。
     * 引號內的逗號與分號不會被切開；格式錯誤的片段略過。
     */
    fun parse(headerValues: List<String>): List<Metric> {
        val out = ArrayList<Metric>()
        for (value in headerValues) {
            for (entry in splitOutsideQuotes(value, ',')) {
                val parts = splitOutsideQuotes(entry, ';').map { it.trim() }
                val name = parts.firstOrNull()?.trim().orEmpty()
                if (name.isEmpty()) continue
                val params = LinkedHashMap<String, String>()
                for (p in parts.drop(1)) {
                    if (p.isEmpty()) continue
                    val eq = p.indexOf('=')
                    if (eq <= 0) {
                        params[p.lowercase()] = ""
                    } else {
                        params[p.substring(0, eq).trim().lowercase()] = unquote(p.substring(eq + 1).trim())
                    }
                }
                out.add(Metric(name, params))
            }
        }
        return out
    }

    /** 從所有 header（名稱大小寫不拘）中取出 Server-Timing 的值後解析。 */
    fun parseHeaders(headers: Map<String?, List<String>>): List<Metric> {
        val values = headers.entries
            .filter { it.key?.equals("server-timing", ignoreCase = true) == true }
            .flatMap { it.value }
        return parse(values)
    }

    /** cfSpeedEdge 與 cfSpeedWorker 的 dur 總和（毫秒）；兩者都沒有時回傳 null。 */
    fun serverTimeMs(metrics: List<Metric>): Double? {
        var sum = 0.0
        var found = false
        for (m in metrics) {
            if (m.name.equals("cfSpeedEdge", true) || m.name.equals("cfSpeedWorker", true)) {
                val d = m.dur ?: continue
                sum += d
                found = true
            }
        }
        return if (found) sum else null
    }

    /** cfL4 desc 中的伺服器端 TCP RTT（原單位微秒，換算為毫秒）；沒有時回傳 null。 */
    fun tcpRttMs(metrics: List<Metric>): Double? {
        val desc = metrics.firstOrNull { it.name.equals("cfL4", true) }?.desc ?: return null
        val query = desc.substringAfter('?')
        for (kv in query.split('&')) {
            val eq = kv.indexOf('=')
            if (eq > 0 && kv.substring(0, eq) == "rtt") {
                return kv.substring(eq + 1).toDoubleOrNull()?.div(1000.0)
            }
        }
        return null
    }

    /**
     * 延遲 = TTFB − 伺服器處理時間；缺 Server-Timing 欄位時用原始 TTFB；扣完至少 1ms。
     */
    fun latencyMs(ttfbMs: Double, metrics: List<Metric>): Double {
        val server = serverTimeMs(metrics) ?: return maxOf(1.0, ttfbMs)
        return maxOf(1.0, ttfbMs - server)
    }

    private fun unquote(s: String): String =
        if (s.length >= 2 && s.startsWith('"') && s.endsWith('"')) s.substring(1, s.length - 1) else s

    private fun splitOutsideQuotes(s: String, sep: Char): List<String> {
        val out = ArrayList<String>()
        val cur = StringBuilder()
        var inQuote = false
        for (c in s) {
            when {
                c == '"' -> { inQuote = !inQuote; cur.append(c) }
                c == sep && !inQuote -> { out.add(cur.toString()); cur.setLength(0) }
                else -> cur.append(c)
            }
        }
        out.add(cur.toString())
        return out.map { it.trim() }.filter { it.isNotEmpty() }
    }
}
