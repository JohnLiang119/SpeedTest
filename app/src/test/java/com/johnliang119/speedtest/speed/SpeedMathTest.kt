package com.johnliang119.speedtest.speed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpeedMathTest {

    @Test fun 中位數_奇數與偶數() {
        assertEquals(3.0, SpeedMath.median(listOf(5.0, 1.0, 3.0))!!, 1e-9)
        assertEquals(2.5, SpeedMath.median(listOf(4.0, 1.0, 3.0, 2.0))!!, 1e-9)
        assertNull(SpeedMath.median(emptyList()))
    }

    @Test fun 抖動為相鄰差絕對值平均() {
        // |12-10| + |9-12| + |9-9| = 5，共 3 個差 → 5/3
        assertEquals(5.0 / 3, SpeedMath.jitter(listOf(10.0, 12.0, 9.0, 9.0))!!, 1e-9)
        assertNull(SpeedMath.jitter(listOf(10.0)))
    }

    @Test fun 位元組轉Mbps() {
        // 12,500,000 位元組 = 100,000,000 位元，1 秒 → 100 Mbps
        assertEquals(100.0, SpeedMath.mbps(12_500_000, 1000), 1e-9)
        assertEquals(50.0, SpeedMath.mbps(12_500_000, 2000), 1e-9)
        assertEquals(0.0, SpeedMath.mbps(100, 0), 1e-9)
    }

    @Test fun 排除前兩秒暖身期() {
        // 前 2 秒慢啟動只收 1 MB，之後每 200ms 收 2.5 MB（= 100 Mbps）
        val samples = mutableListOf(Sample(0, 0))
        var bytes = 0L
        for (t in 200L..10_000L step 200) {
            bytes += if (t <= 2000) 100_000 else 2_500_000
            samples += Sample(t, bytes)
        }
        assertEquals(100.0, SpeedMath.steadyMbps(samples, 2000), 1e-6)
        // 若不排除會被拉低
        val all = SpeedMath.mbps(samples.last().totalBytes, 10_000)
        assert(all < 100.0)
    }

    @Test fun 暖身期內就停止時退回全部取樣() {
        val samples = listOf(Sample(0, 0), Sample(200, 250_000), Sample(400, 500_000))
        assertEquals(10.0, SpeedMath.steadyMbps(samples, 2000), 1e-9)
        assertEquals(0.0, SpeedMath.steadyMbps(emptyList(), 2000), 1e-9)
    }

    @Test fun 即時速度取最近一秒() {
        val samples = (0..10).map { Sample(it * 200L, it * 250_000L) } // 每 200ms 0.25MB = 10 Mbps
        assertEquals(10.0, SpeedMath.recentMbps(samples), 1e-9)
    }

    @Test fun 解析ServerTiming() {
        assertEquals(12.5, SpeedMath.serverTimingMs("cfRequestDuration;dur=12.5"), 1e-9)
        assertEquals(15.0, SpeedMath.serverTimingMs("cfSpeedEdge;dur=3, cfSpeedWorker;dur=15, cfL4;desc=\"?rtt=1\""), 1e-9)
        assertEquals(7.0, SpeedMath.serverTimingMs("cfSpeedWorker;dur=15, cfRequestDuration;dur=7"), 1e-9)
        assertEquals(0.0, SpeedMath.serverTimingMs(null), 1e-9)
        assertEquals(0.0, SpeedMath.serverTimingMs("cfL4;desc=\"?proto=TCP&rtt=11509\""), 1e-9)
    }

    @Test fun 扣除伺服器時間() {
        assertEquals(25.0, SpeedMath.netLatencyMs(40.0, 15.0), 1e-9)
        assertEquals(10.0, SpeedMath.netLatencyMs(10.0, 30.0), 1e-9)
    }
}
