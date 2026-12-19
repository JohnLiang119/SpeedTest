package com.johnliang119.speedtest.speed

import kotlin.math.abs

/** 一筆取樣：自階段開始經過的毫秒數，與到該時間點為止累計的位元組數。 */
data class Sample(val elapsedMs: Long, val totalBytes: Long)

/**
 * 測速的純計算 —— 不碰網路與 Android API，供 JVM 單元測試釘住。
 */
object SpeedMath {

    /** 中位數；空清單回傳 null。 */
    fun median(values: List<Double>): Double? {
        if (values.isEmpty()) return null
        val s = values.sorted()
        val mid = s.size / 2
        return if (s.size % 2 == 1) s[mid] else (s[mid - 1] + s[mid]) / 2.0
    }

    /** 抖動：相鄰樣本差的絕對值平均；少於 2 個樣本回傳 null。 */
    fun jitter(values: List<Double>): Double? {
        if (values.size < 2) return null
        var sum = 0.0
        for (i in 1 until values.size) sum += abs(values[i] - values[i - 1])
        return sum / (values.size - 1)
    }

    /** 位元組 → Mbps（位元 / 1e6 / 秒）；時間為 0 或負數時回傳 0。 */
    fun mbps(bytes: Long, durationMs: Long): Double {
        if (durationMs <= 0 || bytes <= 0) return 0.0
        return bytes * 8.0 / 1e6 / (durationMs / 1000.0)
    }

    /**
     * 排除暖身期（TCP 慢啟動）後的平均速度。
     * 以「暖身期結束時（或之後第一個）取樣」為起點、最後一個取樣為終點計算；
     * 取樣不足（測試在暖身期內就被停止）時退回用全部取樣。
     */
    fun steadyMbps(samples: List<Sample>, warmupMs: Long): Double {
        if (samples.isEmpty()) return 0.0
        val last = samples.last()
        val start = samples.firstOrNull { it.elapsedMs >= warmupMs }
        if (start == null || start === last || last.elapsedMs - start.elapsedMs <= 0) {
            return mbps(last.totalBytes, last.elapsedMs)
        }
        return mbps(last.totalBytes - start.totalBytes, last.elapsedMs - start.elapsedMs)
    }

    /** 即時速度：最近 [windowMs] 內的平均速度（畫面顯示用）。 */
    fun recentMbps(samples: List<Sample>, windowMs: Long = 1000): Double {
        if (samples.size < 2) return 0.0
        val last = samples.last()
        val from = samples.lastOrNull { it.elapsedMs <= last.elapsedMs - windowMs } ?: samples.first()
        return mbps(last.totalBytes - from.totalBytes, last.elapsedMs - from.elapsedMs)
    }

    /**
     * 解析 Server-Timing 標頭中伺服器處理時間（毫秒）。
     * 優先取 cfRequestDuration；實測（2026-12）Cloudflare 改回傳 cfSpeedWorker，
     * 且其值確實落在回應的關鍵路徑上，故退而取 cfSpeedWorker。都沒有回傳 0。
     */
    fun serverTimingMs(header: String?): Double {
        if (header.isNullOrBlank()) return 0.0
        fun find(name: String): Double? {
            val re = Regex("""(?i)(?:^|,)\s*${Regex.escape(name)}\s*;[^,]*?dur=([0-9.]+)""")
            return re.find(header)?.groupValues?.get(1)?.toDoubleOrNull()
        }
        return find("cfRequestDuration") ?: find("cfSpeedWorker") ?: 0.0
    }

    /** 扣掉伺服器處理時間後的延遲；扣完不合理（≤0）時保留原值。 */
    fun netLatencyMs(totalMs: Double, serverMs: Double): Double {
        val v = totalMs - serverMs
        return if (v > 0) v else totalMs
    }
}
