package com.johnliang119.speedtest

import com.johnliang119.speedtest.core.Sample
import com.johnliang119.speedtest.core.SpeedMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedMathTest {
    @Test fun 中位數_奇數與偶數() {
        assertEquals(3.0, SpeedMath.median(listOf(5.0, 1.0, 3.0)), 1e-9)
        assertEquals(2.5, SpeedMath.median(listOf(4.0, 1.0, 2.0, 3.0)), 1e-9)
        assertTrue(SpeedMath.median(emptyList()).isNaN())
    }

    @Test fun 抖動為相鄰差絕對值平均() {
        // |12-10| + |9-12| + |15-9| = 2 + 3 + 6 = 11，除以 3
        assertEquals(11.0 / 3, SpeedMath.jitter(listOf(10.0, 12.0, 9.0, 15.0)), 1e-9)
        assertTrue(SpeedMath.jitter(listOf(1.0)).isNaN())
    }

    @Test fun 位元組換算Mbps() {
        // 12,500,000 位元組 = 100,000,000 位元，1 秒 → 100 Mbps
        assertEquals(100.0, SpeedMath.mbps(12_500_000, 1000), 1e-9)
        assertEquals(0.0, SpeedMath.mbps(100, 0), 1e-9)
    }

    @Test fun 排除前兩秒暖身期() {
        // 前 2 秒只傳 1MB（慢啟動），之後每 200ms 傳 2.5MB（= 100 Mbps）
        val samples = ArrayList<Sample>()
        var bytes = 0L
        var t = 0L
        while (t < 10_000) {
            t += 200
            bytes += if (t <= 2000) 100_000 else 2_500_000
            samples.add(Sample(t, bytes))
        }
        assertEquals(100.0, SpeedMath.steadyMbps(samples, 2000), 1e-6)
        // 不排除時會被慢啟動拉低
        assertTrue(SpeedMath.steadyMbps(samples, 0) < 100.0)
    }

    @Test fun 取樣全在暖身期內時退回整段平均() {
        val samples = listOf(Sample(200, 1_250_000), Sample(400, 2_500_000))
        assertEquals(50.0, SpeedMath.steadyMbps(samples, 2000), 1e-9)
    }

    @Test fun 即時速度取最近一秒() {
        val samples = (1..10).map { Sample(it * 200L, it * 1_250_000L) } // 每 200ms 1.25MB = 50 Mbps
        assertEquals(50.0, SpeedMath.windowMbps(samples, 1000), 1e-9)
        assertEquals(50.0, SpeedMath.windowMbps(samples.take(2), 1000), 1e-9)
    }
}
