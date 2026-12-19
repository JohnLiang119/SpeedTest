package com.johnliang119.speedtest.net

import com.johnliang119.speedtest.core.ServerTiming
import com.johnliang119.speedtest.core.Trace
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/** 連線資訊：公網 IP、ISP、Cloudflare 機房。 */
data class ConnectionInfo(
    val ip: String = "",
    val isp: String = "",
    val colo: String = "",
    val coloCity: String = "",
    val country: String = "",
)

/**
 * speed.cloudflare.com 的 HTTP 存取。全部用 HttpURLConnection（HTTP/1.1），
 * 並行的請求各自佔用一條 TCP 連線；連線完成並讀完回應後由系統連線池保持 keep-alive。
 * 所有進行中的連線都登記在 [active]，[abortAll] 可立即中斷（停止測試用）。
 */
class CloudflareClient {
    companion object {
        const val BASE = "https://speed.cloudflare.com"
        private const val REFERER = "https://speed.cloudflare.com/"
        const val CONNECT_TIMEOUT_MS = 5000
        const val READ_TIMEOUT_MS = 10000
    }

    private val active: MutableSet<HttpURLConnection> = ConcurrentHashMap.newKeySet()

    fun open(path: String): HttpURLConnection {
        val c = URL(BASE + path).openConnection() as HttpURLConnection
        c.connectTimeout = CONNECT_TIMEOUT_MS
        c.readTimeout = READ_TIMEOUT_MS
        c.useCaches = false
        c.setRequestProperty("Referer", REFERER)
        active.add(c)
        return c
    }

    fun release(c: HttpURLConnection) {
        active.remove(c)
    }

    /** 中斷所有進行中的連線（各工作執行緒會因 IOException 結束）。 */
    fun abortAll() {
        for (c in active.toList()) {
            try { c.disconnect() } catch (_: Throwable) {}
        }
        active.clear()
    }

    /** 取得連線資訊：先查 /meta（必須帶 Referer，否則回 {}），失敗再退回 /cdn-cgi/trace。 */
    fun fetchInfo(): ConnectionInfo {
        try {
            val text = getText("/meta")
            val j = JSONObject(text)
            if (j.length() > 0) {
                val coloObj = j.optJSONObject("colo")
                val colo = coloObj?.optString("iata").orEmpty().ifEmpty { j.optString("colo") }
                return ConnectionInfo(
                    ip = j.optString("clientIp"),
                    isp = j.optString("asOrganization"),
                    colo = colo,
                    coloCity = coloObj?.optString("city").orEmpty(),
                    country = j.optString("country"),
                )
            }
        } catch (_: Exception) {
            // 退回 trace
        }
        val t = Trace.parse(getText("/cdn-cgi/trace"))
        return ConnectionInfo(ip = t["ip"].orEmpty(), colo = t["colo"].orEmpty(), country = t["loc"].orEmpty())
    }

    private fun getText(path: String): String {
        val c = open(path)
        try {
            val code = c.responseCode
            if (code !in 200..299) throw IOException("HTTP $code")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            release(c)
        }
    }

    /**
     * 量一次延遲：`__down?bytes=0` 的 TTFB（送出請求到收到回應標頭）扣掉 Server-Timing 的伺服器時間。
     * 讀完空的回應本體讓連線回到連線池，下一次即為熱連線。
     */
    fun probeLatencyMs(): Double {
        val c = open("/__down?bytes=0")
        try {
            val t0 = System.nanoTime()
            val code = c.responseCode
            val ttfb = (System.nanoTime() - t0) / 1e6
            if (code !in 200..299) throw IOException("HTTP $code")
            c.inputStream.use { s -> val buf = ByteArray(256); while (s.read(buf) >= 0) { /* 讀完 */ } }
            return ServerTiming.latencyMs(ttfb, ServerTiming.parseHeaders(c.headerFields))
        } finally {
            release(c)
        }
    }
}
