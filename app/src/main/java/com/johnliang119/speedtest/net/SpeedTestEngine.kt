package com.johnliang119.speedtest.net

import android.os.Handler
import android.os.Looper
import com.johnliang119.speedtest.core.Sample
import com.johnliang119.speedtest.core.SpeedMath
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Collections
import java.util.Random
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.SSLException

/** 測試階段（顯示於儀表下方）。 */
enum class Phase(val label: String) {
    INFO("取得連線資訊"),
    LATENCY("測量延遲"),
    DOWNLOAD("下載"),
    UPLOAD("上傳"),
    DONE("完成"),
}

/** 測試設定。預設：下載 6 條、上傳 4 條並行，各 10 秒，前 2 秒不計。 */
data class TestConfig(
    val durationMs: Long = 10_000,
    val warmupMs: Long = 2_000,
    val downloadStreams: Int = 6,
    val uploadStreams: Int = 4,
    val latencySamples: Int = 20,
)

/** 測試結果；未測到的數值為 NaN。 */
data class TestResult(
    val timeMillis: Long,
    val networkType: String,
    val info: ConnectionInfo = ConnectionInfo(),
    val latencyMs: Double = Double.NaN,
    val jitterMs: Double = Double.NaN,
    val latencyFailures: Int = 0,
    val downloadMbps: Double = Double.NaN,
    val uploadMbps: Double = Double.NaN,
    val loadedLatencyMs: Double = Double.NaN,
    val totalBytes: Long = 0,
)

/**
 * 測速流程：連線資訊 → 延遲（暖身 1 次＋20 次）→ 下載（同時量負載下延遲）→ 上傳。
 * 在背景執行緒執行，所有回呼都轉到主執行緒。[stop] 可隨時中斷。
 */
class SpeedTestEngine(
    private val config: TestConfig,
    private val networkType: String,
    private val listener: Listener,
) {
    interface Listener {
        fun onPhase(phase: Phase)
        fun onInfo(info: ConnectionInfo)
        fun onLive(mbps: Double)
        fun onPartial(result: TestResult)
        fun onFinished(result: TestResult)
        fun onStopped(result: TestResult)
        fun onError(message: String, result: TestResult)
    }

    companion object {
        private const val DOWN_CHUNK = 25_000_000L          // 實測 25MB／50MB 回 200，100MB 以上 403
        private const val UP_CHUNK = 2 * 1024 * 1024        // 上傳分塊 2MB，固定長度串流
        private const val SLICE = 64 * 1024
        private const val SAMPLE_INTERVAL_MS = 200L
        private const val LOADED_PROBE_INTERVAL_MS = 500L

        /** 例外轉中文訊息。 */
        fun describe(e: Throwable?): String = when (e) {
            null -> "未知錯誤"
            is UnknownHostException -> "無法解析測速伺服器位址，請確認網路連線"
            is SocketTimeoutException -> "連線逾時，網路可能不穩定"
            is ConnectException -> "無法連線到測速伺服器"
            is SSLException -> "安全連線失敗（請確認裝置的日期與時間是否正確）"
            is HttpStatusException -> "伺服器回應錯誤（HTTP ${e.code}）"
            is IOException -> "網路錯誤：${e.message ?: e.javaClass.simpleName}"
            else -> "發生未預期的錯誤：${e.message ?: e.javaClass.simpleName}"
        }
    }

    class HttpStatusException(val code: Int) : IOException("HTTP $code")

    private class StoppedException : Exception()

    private val client = CloudflareClient()
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var cancelled = false
    @Volatile private var result = TestResult(System.currentTimeMillis(), networkType)
    private val downBytes = AtomicLong()
    private val upBytes = AtomicLong()

    fun start() {
        Thread({ runSafely() }, "speedtest-engine").start()
    }

    fun stop() {
        cancelled = true
        client.abortAll()
    }

    private fun post(block: () -> Unit) = main.post(block)

    private fun update(r: TestResult) {
        result = r.copy(totalBytes = downBytes.get() + upBytes.get())
        val snap = result
        post { listener.onPartial(snap) }
    }

    private fun checkStop() {
        if (cancelled) throw StoppedException()
    }

    private fun runSafely() {
        try {
            run()
            val snap = result.copy(totalBytes = downBytes.get() + upBytes.get())
            post { listener.onPhase(Phase.DONE); listener.onFinished(snap) }
        } catch (_: StoppedException) {
            val snap = result.copy(totalBytes = downBytes.get() + upBytes.get())
            post { listener.onStopped(snap) }
        } catch (t: Throwable) {
            client.abortAll()
            val snap = result.copy(totalBytes = downBytes.get() + upBytes.get())
            if (cancelled) {
                post { listener.onStopped(snap) }
            } else {
                val msg = if (t is FatalTestException) t.message.orEmpty() else describe(t)
                post { listener.onError(msg, snap) }
            }
        }
    }

    private class FatalTestException(message: String) : Exception(message)

    private fun run() {
        // 1. 連線資訊（失敗不影響測速）
        post { listener.onPhase(Phase.INFO) }
        try {
            val info = client.fetchInfo()
            result = result.copy(info = info)
            post { listener.onInfo(info) }
        } catch (_: Exception) {
        }
        checkStop()

        // 2. 延遲：暖身一次（失敗再試一次）後連續量 N 次
        post { listener.onPhase(Phase.LATENCY) }
        try {
            client.probeLatencyMs()
        } catch (e: Exception) {
            checkStop()
            try {
                client.probeLatencyMs()
            } catch (e2: Exception) {
                checkStop()
                throw FatalTestException("無法連線到 Cloudflare 測速伺服器：${describe(e2)}")
            }
        }
        val pings = ArrayList<Double>()
        var failures = 0
        repeat(config.latencySamples) {
            checkStop()
            try {
                pings.add(client.probeLatencyMs())
            } catch (_: Exception) {
                checkStop()
                failures++
            }
        }
        if (pings.isEmpty()) throw FatalTestException("延遲測試全部失敗，請確認網路連線")
        update(result.copy(latencyMs = SpeedMath.median(pings), jitterMs = SpeedMath.jitter(pings), latencyFailures = failures))

        // 3. 下載＋負載下延遲
        checkStop()
        post { listener.onPhase(Phase.DOWNLOAD); listener.onLive(0.0) }
        val loaded = Collections.synchronizedList(ArrayList<Double>())
        val down = measure(config.downloadStreams, downBytes, ::downloadWorker) { stopFlag ->
            // 每 500ms 量一次延遲（使用連線池中的熱連線，與下載串流分開）
            var next = System.nanoTime()
            while (!stopFlag()) {
                next += LOADED_PROBE_INTERVAL_MS * 1_000_000
                try { loaded.add(client.probeLatencyMs()) } catch (_: Exception) {}
                val wait = (next - System.nanoTime()) / 1_000_000
                if (wait > 0) sleepUntil(wait, stopFlag)
            }
        }
        val loadedMedian = synchronized(loaded) { SpeedMath.median(loaded.toList()) }
        if (down.bytes <= 0) throw FatalTestException("下載測試失敗：${describe(down.lastError)}")
        update(result.copy(downloadMbps = SpeedMath.steadyMbps(down.samples, config.warmupMs), loadedLatencyMs = loadedMedian))

        // 4. 上傳
        checkStop()
        post { listener.onPhase(Phase.UPLOAD); listener.onLive(0.0) }
        val payload = ByteArray(UP_CHUNK).also { Random().nextBytes(it) }
        val up = measure(config.uploadStreams, upBytes, { counter, stop, err -> uploadWorker(payload, counter, stop, err) }, null)
        if (up.bytes <= 0) throw FatalTestException("上傳測試失敗：${describe(up.lastError)}")
        update(result.copy(uploadMbps = SpeedMath.steadyMbps(up.samples, config.warmupMs)))
    }

    private class Outcome(val samples: List<Sample>, val bytes: Long, val lastError: Throwable?)

    /** 以 [streams] 條並行連線跑 [worker] 指定時間，每 200ms 取樣累計位元組。 */
    private fun measure(
        streams: Int,
        counter: AtomicLong,
        worker: (AtomicLong, () -> Boolean, (Throwable) -> Unit) -> Unit,
        side: ((() -> Boolean) -> Unit)?,
    ): Outcome {
        val phaseStop = AtomicBoolean(false)
        val stopFlag = { phaseStop.get() || cancelled }
        val lastError = AtomicReference<Throwable?>(null)
        val onError: (Throwable) -> Unit = { e -> lastError.set(e) }
        val base = counter.get()
        val threads = ArrayList<Thread>()
        repeat(streams) { i ->
            threads += Thread({ worker(counter, stopFlag, onError) }, "stream-$i")
        }
        if (side != null) threads += Thread({ side(stopFlag) }, "side")
        val samples = ArrayList<Sample>()
        samples.add(Sample(0, 0))
        val t0 = System.nanoTime()
        threads.forEach { it.start() }
        try {
            while (true) {
                sleepUntil(SAMPLE_INTERVAL_MS, stopFlag)
                val el = (System.nanoTime() - t0) / 1_000_000
                samples.add(Sample(el, counter.get() - base))
                val live = SpeedMath.windowMbps(samples, 1000)
                val total = downBytes.get() + upBytes.get()
                post {
                    listener.onLive(live)
                    listener.onPartial(result.copy(totalBytes = total))
                }
                if (cancelled || el >= config.durationMs) break
            }
        } finally {
            phaseStop.set(true)
            client.abortAll()
            threads.forEach { it.join(3000) }
        }
        checkStop()
        return Outcome(samples, counter.get() - base, lastError.get())
    }

    private fun sleepUntil(ms: Long, stop: () -> Boolean) {
        val end = System.nanoTime() + ms * 1_000_000
        while (!stop()) {
            val left = (end - System.nanoTime()) / 1_000_000
            if (left <= 0) return
            Thread.sleep(minOf(left, 50))
        }
    }

    private fun backoff(stop: () -> Boolean) = try { sleepUntil(300, stop) } catch (_: InterruptedException) {}

    private fun downloadWorker(counter: AtomicLong, stop: () -> Boolean, onError: (Throwable) -> Unit) {
        val buf = ByteArray(SLICE)
        while (!stop()) {
            val c = try { client.open("/__down?bytes=$DOWN_CHUNK") } catch (e: Exception) { onError(e); backoff(stop); continue }
            try {
                val code = c.responseCode
                if (code !in 200..299) throw HttpStatusException(code)
                c.inputStream.use { s ->
                    while (!stop()) {
                        val n = s.read(buf)
                        if (n < 0) break
                        counter.addAndGet(n.toLong())
                    }
                }
            } catch (e: Throwable) {
                if (!stop()) { onError(e); backoff(stop) }
            } finally {
                client.release(c)
                if (stop()) try { c.disconnect() } catch (_: Throwable) {}
            }
        }
    }

    private fun uploadWorker(payload: ByteArray, counter: AtomicLong, stop: () -> Boolean, onError: (Throwable) -> Unit) {
        while (!stop()) {
            val c = try { client.open("/__up") } catch (e: Exception) { onError(e); backoff(stop); continue }
            try {
                c.requestMethod = "POST"
                c.doOutput = true
                c.setFixedLengthStreamingMode(payload.size)
                c.setRequestProperty("Content-Type", "application/octet-stream")
                val out = c.outputStream
                var off = 0
                while (off < payload.size) {
                    if (stop()) throw InterruptedIOException("stopped")
                    val n = minOf(SLICE, payload.size - off)
                    out.write(payload, off, n)
                    off += n
                    counter.addAndGet(n.toLong())
                }
                out.close()
                val code = c.responseCode
                if (code !in 200..299) throw HttpStatusException(code)
                c.inputStream.use { s -> val b = ByteArray(1024); while (s.read(b) >= 0) { } }
            } catch (e: Throwable) {
                if (!stop()) { onError(e); backoff(stop) }
            } finally {
                client.release(c)
                if (stop()) try { c.disconnect() } catch (_: Throwable) {}
            }
        }
    }
}
