package com.johnliang119.speedtest.signal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SignalMathTest {

    @Test
    fun `無效值一律視為取不到`() {
        for (v in listOf(-127, 0, 10, Int.MIN_VALUE, Int.MAX_VALUE)) {
            assertNull(SignalMath.validDbm(SignalKind.WIFI, v))
        }
        assertNull(SignalMath.validDbm(SignalKind.CELL_LTE_NR, Int.MAX_VALUE))
        assertEquals(-55, SignalMath.validDbm(SignalKind.WIFI, -55))
        assertEquals(-127, SignalMath.validDbm(SignalKind.CELL_LTE_NR, -127))
    }

    @Test
    fun `分級門檻`() {
        assertEquals(SignalLevel.EXCELLENT, SignalMath.level(SignalKind.WIFI, -50))
        assertEquals(SignalLevel.GOOD, SignalMath.level(SignalKind.WIFI, -51))
        assertEquals(SignalLevel.FAIR, SignalMath.level(SignalKind.WIFI, -70))
        assertEquals(SignalLevel.WEAK, SignalMath.level(SignalKind.WIFI, -71))
        assertEquals(SignalLevel.GOOD, SignalMath.level(SignalKind.CELL_LTE_NR, -90))
        assertEquals(SignalLevel.EXCELLENT, SignalMath.level(SignalKind.CELL_LEGACY, -70))
    }

    @Test
    fun `頻段判斷`() {
        assertEquals("2.4 GHz", SignalMath.band(2437))
        assertEquals("5 GHz", SignalMath.band(5180))
        assertEquals("6 GHz", SignalMath.band(5955))
        assertNull(SignalMath.band(-1))
    }

    @Test
    fun `解析 proc net wireless`() {
        val header = "Inter-| sta-|   Quality        |\n face | tus | link level noise |\n"
        assertEquals(-56, SignalMath.parseProcWireless(header + " wlan0: 0000   54.  -56.  -256  0 0 0 0 0 0"))
        assertEquals(-56, SignalMath.parseProcWireless(header + " wlan0: 0000   54.  200.  0  0 0 0 0 0 0"))
        assertNull(SignalMath.parseProcWireless(header + " wlan0: 0000   0.  0.  0  0 0 0 0 0 0"))
        assertNull(SignalMath.parseProcWireless(header))
    }
}
