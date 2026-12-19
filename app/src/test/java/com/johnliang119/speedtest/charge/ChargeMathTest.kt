package com.johnliang119.speedtest.charge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChargeMathTest {

    @Test fun 電流單位自動判斷() {
        assertEquals(2500.0, ChargeMath.currentMa(2_500_000), 1e-9) // µA
        assertEquals(2500.0, ChargeMath.currentMa(-2_500_000), 1e-9) // 負值也取絕對值
        assertEquals(2500.0, ChargeMath.currentMa(2500), 1e-9) // 小米等回報 mA
        assertEquals(12000.0, ChargeMath.currentMa(-12000), 1e-9)
        assertEquals(30.0, ChargeMath.currentMa(30_000), 1e-9) // 30,000 µA = 30 mA
    }

    @Test fun 不支援的電流值() {
        assertTrue(ChargeMath.isCurrentUnsupported(Int.MIN_VALUE))
        assertTrue(ChargeMath.isCurrentUnsupported(0))
        assertFalse(ChargeMath.isCurrentUnsupported(1500))
    }

    @Test fun 電壓與功率() {
        assertEquals(4.35, ChargeMath.voltageV(4350), 1e-9)
        assertEquals(4.0, ChargeMath.voltageV(4), 1e-9)
        assertEquals(0.0, ChargeMath.voltageV(-1), 1e-9)
        // 4.2 V × 3000 mA = 12.6 W
        assertEquals(12.6, ChargeMath.powerW(4.2, 3000.0), 1e-9)
        assertEquals(31.5, ChargeMath.temperatureC(315), 1e-9)
    }
}
