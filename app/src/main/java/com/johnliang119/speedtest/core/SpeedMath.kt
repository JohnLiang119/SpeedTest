package com.johnliang119.speedtest.core

import kotlin.math.abs

/** 吞吐量取樣點：自該階段開始經過的毫秒數，與到此為止累計傳輸的位元組數。 */
data class Sample(val elapsedMs: Long, val totalBytes: Long)

/**
 * 測速用的純計算函式 —— 不碰網路與 Android API，以 JVM 單元測試釘住。
 */
object SpeedMath {

    /** 中位數；空集合回傳 NaN。偶數個取中間兩個的平均。 */
    fun median(values: List<Double>): Double {
        if (values.isEmpty()) return Double.NaN
        val s = values.sorted()
        val mid = s.size / 2
        return if (s.size % 2 == 1) s[mid] else (s[mid - 1] + s[mid]) / 2.0
    }

    /** 抖動：相鄰樣本差的絕對值平均；少於兩個樣本回傳 NaN。 */
    fun jitter(values: List<Double>): Double {
        if (values.size < 2) return Double.NaN
        var sum = 0.0
        for (i in 1 until values.size) sum += abs(values[i] - values[i - 1])
        return sum / (values.size - 1)
    }

    /** 位元組數與經過時間換算為 Mbps（位元 / 1e6 / 秒）；時間不為正時回傳 0。 */
    fun mbps(bytes: Long, millis: Long): Double {
        if (millis <= 0 || bytes <= 0) return 0.0
        return bytes * 8.0 / 1e6 / (millis / 1000.0)
    }

    /**
     * 最終結果：排除前 [warmupMs] 毫秒（TCP 慢啟動），以第一個 elapsedMs ≥ warmupMs 的取樣點
     * 為起點、最後一個取樣點為終點計算平均 Mbps。取樣不足（全部落在暖身期內）時退回整段平均。
     */
    fun steadyMbps(samples: List<Sample>, warmupMs: Long): Double {
        if (samples.isEmpty()) return 0.0
        val last = samples.last()
        val start = samples.firstOrNull { it.elapsedMs >= warmupMs }
        if (start == null || start === last || last.elapsedMs <= start.elapsedMs) {
            return mbps(last.totalBytes, last.elapsedMs)
        }
        return mbps(last.totalBytes - start.totalBytes, last.elapsedMs - start.elapsedMs)
    }

    /** 即時速度：最近 [windowMs] 毫秒內的平均 Mbps（取樣不到一個窗口時從 0 算起）。 */
    fun windowMbps(samples: List<Sample>, windowMs: Long): Double {
        if (samples.isEmpty()) return 0.0
        val last = samples.last()
        val from = last.elapsedMs - windowMs
        var start = Sample(0, 0)
        for (s in samples) {
            if (s.elapsedMs <= from) start = s else break
        }
        return mbps(last.totalBytes - start.totalBytes, last.elapsedMs - start.elapsedMs)
    }
}
