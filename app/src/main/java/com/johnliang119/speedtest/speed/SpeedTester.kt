package com.johnliang119.speedtest.speed

import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.util.Collections
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.SSLException
import kotlin.random.Random

/** 測速階段。 */
enum class Phase(val label: String) {
    META("取得連線資訊"),
    LATENCY("測量延遲"),
    DOWNLOAD("下載測試"),
    UPLOAD("上傳測試"),
    DONE("完成"),
}

/** Cloudflare 回報的連線資訊；取不到的欄位為空字串。 */
data class ServerMeta(
    val ip: String = "",
    val isp: String = "",
    val colo: String = "",
    val city: String = "",
)

data class TestConfig(
    val durationMs: Long = 10_000,
    val warmupMs: Long = 2_000,
    val downStreams: Int = 6,
    val upStreams: Int = 4,
)

data class TestResult(
    val latencyMs: Double?,
    val jitterMs: Double?,
    val latencyFailures: Int,
    val downMbps: Double,
    val upMbps: Double,
    val loadedLatencyMs: Double?,
    val totalBytes: Long,
    val meta: ServerMeta,
)

/** 測速失敗，message 為可直接顯示的中文訊息。 */
class SpeedTestException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** 伺服器回 HTTP 429（限制請求次數或流量）。 */
class RateLimitedException(message: String) : IOException(message)

/** 使用者按下「停止」。 */
class CancelledException : Exception("已停止")

/**
 * 測速引擎：以 HttpURLConnection 對 Cloudflare 測速端點量延遲、下載、上傳。
 * 每條並行串流都是獨立的 HTTP/1.1 TCP 連線。[run] 會阻塞，請在背景執行緒呼叫；
 * [Listener] 的回呼也在背景執行緒，UI 端要自行切回主執行緒。
 *
 * 端點實測（2026-12-19）：
 * - `__down?bytes=N`：N ≤ 99,999,999 才回 200，100,000,000 以上回 403 → 下載分塊用 25 MB。
 * - `__up`：60 MB 的 POST 仍回 200 → 上傳分塊用 8 MB（每條約每秒一個請求即可量到數百 Mbps）。
 * - `meta`：不帶 Referer 時回傳 `{}`，故帶 Referer；仍失敗時退回 `/cdn-cgi/trace`。
 * - Server-Timing 已無 cfRequestDuration，改為 cfSpeedEdge 與 cfSpeedWorker，後者落在關鍵路徑上。
 */
class SpeedTester(
    private val config: TestConfig,
    private val listener: Listener,
) {
    interface Listener {
        fun onPhase(phase: Phase)
        /** 即時速度（下載／上傳時約每 200ms 一次）。 */
        fun onSpeed(phase: Phase, mbps: Double)
        /** 延遲階段每量完一次樣本。 */
        fun onLatencySample(index: Int, count: Int, ms: Double?)
        fun onMeta(meta: ServerMeta)
    }

    companion object {
        const val BASE = "https://speed.cloudflare.com"
        const val USER_AGENT = "SpeedTest-App"
        const val DOWN_CHUNK = 25_000_000L
        /** 遇到 429 時分塊減半的下限。 */
        const val MIN_DOWN_CHUNK = 1_000_000L
        const val UP_CHUNK = 8_000_000
        const val LATENCY_SAMPLES = 20
        private const val SAMPLE_INTERVAL_MS = 200L
        private const val LOADED_LATENCY_INTERVAL_MS = 500L
        private const val CONNECT_TIMEOUT_MS = 6_000
        private const val READ_TIMEOUT_MS = 8_000
        private const val IO_BUF = 64 * 1024

        /** 把各種例外轉成中文訊息。 */
        fun describe(e: Throwable): String = when (e) {
            is SpeedTestException -> e.message ?: "測速失敗"
            is RateLimitedException -> e.message ?: "伺服器暫時限制測速（HTTP 429）"
            is UnknownHostException -> "無法解析測速伺服器位址，請確認已連上網路。"
            is SocketTimeoutException -> "連線逾時，網路可能不穩或被阻擋。"
            is SSLException -> "安全連線失敗（可能被網路攔截，或裝置時間不正確）。"
            is java.net.ConnectException -> "無法連線到測速伺服器，請確認網路連線。"
            is IOException -> "網路錯誤：${e.message ?: e.javaClass.simpleName}"
            else -> "發生錯誤：${e.message ?: e.javaClass.simpleName}"
        }
    }

    @Volatile private var cancelled = false
    private val openConnections: MutableSet<HttpURLConnection> =
        Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap())
    private val usedBytes = AtomicLong(0)
    /** 目前的下載分塊大小；遇到 429 會減半。 */
    private val downChunk = AtomicLong(DOWN_CHUNK)

    /** 隨時可呼叫；正在進行的連線會被中斷，[run] 會拋出 [CancelledException]。 */
    fun cancel() {
        cancelled = true
        disconnectAll()
    }

    private fun disconnectAll() {
        for (c in openConnections.toList()) runCatching { c.disconnect() }
    }

    private fun checkCancelled() {
        if (cancelled) throw CancelledException()
    }

    private fun open(path: String, method: String = "GET"): HttpURLConnection {
        val conn = URL(BASE + path).openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = CONNECT_TIMEOUT_MS
        conn.readTimeout = READ_TIMEOUT_MS
        conn.useCaches = false
        conn.setRequestProperty("User-Agent", USER_AGENT)
        conn.setRequestProperty("Accept-Encoding", "identity")
        openConnections.add(conn)
        return conn
    }

    private fun release(conn: HttpURLConnection) {
        openConnections.remove(conn)
    }

    /** 讀完並關閉回應本體（讓連線回到 keep-alive 池）。 */
    private fun drain(input: InputStream?) {
        if (input == null) return
        val buf = ByteArray(8 * 1024)
        input.use { while (it.read(buf) > 0) Unit }
    }

    private fun checkStatus(code: Int) {
        if (code in 200..299) return
        val msg = when (code) {
            403 -> "測速伺服器拒絕要求（HTTP 403），可能被防火牆或網路管理阻擋。"
            429 -> throw RateLimitedException(
                "Cloudflare 暫時限制這個網路的測速流量（HTTP 429），通常是短時間內測了好幾次。" +
                    "請等幾分鐘再試，或在「設定」改用快速模式以減少用量。",
            )
            else -> "測速伺服器回應錯誤（HTTP $code）。"
        }
        throw SpeedTestException(msg)
    }

    fun run(): TestResult {
        cancelled = false
        usedBytes.set(0)
        downChunk.set(DOWN_CHUNK)
        try {
            listener.onPhase(Phase.META)
            val meta = fetchMeta()
            listener.onMeta(meta)
            checkCancelled()

            listener.onPhase(Phase.LATENCY)
            val (latencies, failures) = measureIdleLatency()
            checkCancelled()

            listener.onPhase(Phase.DOWNLOAD)
            val loaded = Collections.synchronizedList(mutableListOf<Double>())
            val down = transfer(Phase.DOWNLOAD, config.downStreams, loaded)
            checkCancelled()

            listener.onPhase(Phase.UPLOAD)
            val up = transfer(Phase.UPLOAD, config.upStreams, null)
            checkCancelled()

            listener.onPhase(Phase.DONE)
            return TestResult(
                latencyMs = SpeedMath.median(latencies),
                jitterMs = SpeedMath.jitter(latencies),
                latencyFailures = failures,
                downMbps = down,
                upMbps = up,
                loadedLatencyMs = SpeedMath.median(synchronized(loaded) { loaded.toList() }),
                totalBytes = usedBytes.get(),
                meta = meta,
            )
        } catch (e: Exception) {
            if (cancelled) throw CancelledException()
            throw e
        } finally {
            disconnectAll()
        }
    }

    // ---- 連線資訊 ----

    private fun fetchMeta(): ServerMeta {
        try {
            val conn = open("/meta")
            conn.setRequestProperty("Referer", "$BASE/")
            try {
                if (conn.responseCode == 200) {
                    val text = conn.inputStream.bufferedReader().use { it.readText() }
                    val o = JSONObject(text)
                    val colo = o.optJSONObject("colo")
                    val meta = ServerMeta(
                        ip = o.optString("clientIp"),
                        isp = o.optString("asOrganization"),
                        colo = colo?.optString("iata").orEmpty(),
                        city = colo?.optString("city").orEmpty(),
                    )
                    if (meta.ip.isNotEmpty()) return meta
                }
            } finally {
                release(conn)
            }
        } catch (_: Exception) {
            // 改用 trace
        }
        checkCancelled()
        // 退回 /cdn-cgi/trace（只有 IP 與機房代碼，沒有 ISP）；連這個都失敗就是網路不通，直接報錯
        val conn = open("/cdn-cgi/trace")
        try {
            checkStatus(conn.responseCode)
            val map = conn.inputStream.bufferedReader().use { r ->
                r.readLines().mapNotNull { line ->
                    val i = line.indexOf('=')
                    if (i > 0) line.substring(0, i) to line.substring(i + 1) else null
                }.toMap()
            }
            return ServerMeta(ip = map["ip"].orEmpty(), colo = map["colo"].orEmpty())
        } finally {
            release(conn)
        }
    }

    // ---- 延遲 ----

    /** 量一次延遲（毫秒），已扣掉伺服器處理時間。 */
    private fun latencyOnce(): Double {
        val conn = open("/__down?bytes=0")
        try {
            val t0 = System.nanoTime()
            val code = conn.responseCode
            val t1 = System.nanoTime()
            checkStatus(code)
            // 同名標頭可能有多個（Server-Timing 與 server-timing），全部合併再解析
            val timing = conn.headerFields
                .filterKeys { it != null && it.equals("Server-Timing", ignoreCase = true) }
                .values.flatten().joinToString(", ")
            drain(conn.inputStream)
            usedBytes.addAndGet(300)
            return SpeedMath.netLatencyMs((t1 - t0) / 1e6, SpeedMath.serverTimingMs(timing))
        } finally {
            release(conn)
        }
    }

    private fun measureIdleLatency(): Pair<List<Double>, Int> {
        // 暖身：建立 TCP/TLS 連線，之後走 keep-alive
        try {
            latencyOnce()
        } catch (e: Exception) {
            checkCancelled()
            if (e is SpeedTestException) throw e
            throw SpeedTestException(describe(e), e)
        }
        val values = mutableListOf<Double>()
        var failures = 0
        var lastError: Exception? = null
        for (i in 1..LATENCY_SAMPLES) {
            checkCancelled()
            val v = try {
                latencyOnce()
            } catch (e: Exception) {
                checkCancelled()
                failures++
                lastError = e
                null
            }
            if (v != null) values += v
            listener.onLatencySample(i, LATENCY_SAMPLES, v)
        }
        if (values.isEmpty()) {
            throw SpeedTestException("延遲測試全部失敗：" + describe(lastError ?: IOException("未知錯誤")))
        }
        return values to failures
    }

    // ---- 下載／上傳 ----

    /** 共用的下載或上傳流程；回傳排除暖身期後的 Mbps。 */
    private fun transfer(phase: Phase, streams: Int, loadedLatency: MutableList<Double>?): Double {
        val bytes = AtomicLong(0)
        val lastError = AtomicReference<Exception?>(null)
        val stop = java.util.concurrent.atomic.AtomicBoolean(false)
        val start = System.nanoTime()
        val deadline = start + config.durationMs * 1_000_000
        val stopFlag = { stop.get() || cancelled || System.nanoTime() >= deadline }
        val upPayload = if (phase == Phase.UPLOAD) Random.nextBytes(1_000_000) else null

        val workers = (0 until streams).map { idx ->
            Thread({
                while (!stopFlag()) {
                    try {
                        if (phase == Phase.DOWNLOAD) downloadOnce(bytes, stopFlag)
                        else uploadOnce(bytes, upPayload!!, stopFlag)
                    } catch (e: Exception) {
                        if (stopFlag()) break
                        lastError.set(e)
                        // 某條連線失敗時稍等再重連，不中斷整個測試；
                        // 被限流（429）時把下載分塊減半並等久一點，避免越打越被擋
                        val wait = if (e is RateLimitedException) {
                            downChunk.updateAndGet { maxOf(MIN_DOWN_CHUNK, it / 2) }
                            1_000L + Random.nextLong(1_000)
                        } else {
                            300L
                        }
                        try { Thread.sleep(wait) } catch (_: InterruptedException) { break }
                    }
                }
            }, "speed-${phase.name.lowercase()}-$idx").apply { isDaemon = true; start() }
        }

        // 負載下延遲：下載期間每 500ms 量一次，只計入暖身期之後的樣本
        val loadedThread = loadedLatency?.let { list ->
            Thread({
                while (!stopFlag()) {
                    try {
                        Thread.sleep(LOADED_LATENCY_INTERVAL_MS)
                    } catch (_: InterruptedException) {
                        break
                    }
                    if (stopFlag()) break
                    val v = runCatching { latencyOnce() }.getOrNull()
                    val elapsed = (System.nanoTime() - start) / 1_000_000
                    if (v != null && elapsed >= config.warmupMs && !stopFlag()) list += v
                }
            }, "speed-loaded-latency").apply { isDaemon = true; start() }
        }

        val samples = mutableListOf(Sample(0, 0))
        try {
            while (true) {
                Thread.sleep(SAMPLE_INTERVAL_MS)
                checkCancelled()
                val now = System.nanoTime()
                val elapsed = (minOf(now, deadline) - start) / 1_000_000
                samples += Sample(elapsed, bytes.get())
                listener.onSpeed(phase, SpeedMath.recentMbps(samples))
                if (now >= deadline) break
            }
        } finally {
            stop.set(true)
            disconnectAll()
            workers.forEach { it.join(2_000) }
            loadedThread?.let { it.interrupt(); it.join(2_000) }
            usedBytes.addAndGet(bytes.get())
        }
        checkCancelled()
        if (bytes.get() == 0L) {
            val e = lastError.get()
            val what = if (phase == Phase.DOWNLOAD) "下載" else "上傳"
            throw SpeedTestException("${what}測試失敗：" + (e?.let { describe(it) } ?: "沒有收到任何資料。"), e)
        }
        return SpeedMath.steadyMbps(samples, config.warmupMs)
    }

    private fun downloadOnce(bytes: AtomicLong, stop: () -> Boolean) {
        val conn = open("/__down?bytes=${downChunk.get()}")
        try {
            checkStatus(conn.responseCode)
            val input = conn.inputStream
            val buf = ByteArray(IO_BUF)
            while (true) {
                if (stop()) {
                    conn.disconnect()
                    return
                }
                val n = input.read(buf)
                if (n < 0) break
                bytes.addAndGet(n.toLong())
            }
            input.close()
        } finally {
            release(conn)
        }
    }

    private fun uploadOnce(bytes: AtomicLong, payload: ByteArray, stop: () -> Boolean) {
        val conn = open("/__up", "POST")
        try {
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/octet-stream")
            conn.setFixedLengthStreamingMode(UP_CHUNK)
            val out = conn.outputStream
            var sent = 0
            var off = 0
            while (sent < UP_CHUNK) {
                if (stop()) {
                    conn.disconnect()
                    return
                }
                val n = minOf(IO_BUF, UP_CHUNK - sent, payload.size - off)
                out.write(payload, off, n)
                sent += n
                off = (off + n) % payload.size
                bytes.addAndGet(n.toLong())
            }
            out.close()
            checkStatus(conn.responseCode)
            drain(conn.inputStream)
        } finally {
            release(conn)
        }
    }
}
