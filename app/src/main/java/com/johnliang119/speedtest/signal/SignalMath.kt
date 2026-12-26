package com.johnliang119.speedtest.signal

/** 訊號類型；Wi‑Fi、LTE／5G 與 2G／3G 的 dBm 量尺不同，分級門檻也不同。 */
enum class SignalKind { WIFI, CELL_LTE_NR, CELL_LEGACY }

enum class SignalLevel(val label: String) {
    EXCELLENT("很強"), GOOD("良好"), FAIR("普通"), WEAK("弱")
}

/** 訊號強度的純計算（不依賴 Android，可做單元測試）。 */
object SignalMath {

    /** 濾掉系統的「無效值」（-127、Int.MIN_VALUE、Int.MAX_VALUE、0 等）；無效回傳 null。 */
    fun validDbm(kind: SignalKind, raw: Int?): Int? {
        if (raw == null) return null
        return when (kind) {
            // -127 是 Wi‑Fi 的無效值
            SignalKind.WIFI -> raw.takeIf { it in -126..-1 }
            // 行動網路的 -127 dBm 是合法的極弱訊號（5G 最低可到 -156）
            else -> raw.takeIf { it in -156..-1 }
        }
    }

    fun level(kind: SignalKind, dbm: Int): SignalLevel {
        val (excellent, good, fair) = when (kind) {
            SignalKind.WIFI -> Triple(-50, -60, -70)
            SignalKind.CELL_LTE_NR -> Triple(-80, -90, -100)
            SignalKind.CELL_LEGACY -> Triple(-70, -85, -100)
        }
        return when {
            dbm >= excellent -> SignalLevel.EXCELLENT
            dbm >= good -> SignalLevel.GOOD
            dbm >= fair -> SignalLevel.FAIR
            else -> SignalLevel.WEAK
        }
    }

    /** 由 Wi‑Fi 中心頻率（MHz）判斷頻段。 */
    fun band(frequencyMhz: Int): String? = when (frequencyMhz) {
        in 2400..2500 -> "2.4 GHz"
        in 4900..5895 -> "5 GHz"
        in 5925..7125 -> "6 GHz"
        else -> null
    }

    /**
     * 解析 /proc/net/wireless，取 wlan 介面的訊號（dBm）。
     * 有些驅動以 0～255 表示負值（例如 200 代表 -56）。
     */
    fun parseProcWireless(text: String): Int? {
        for (line in text.lineSequence()) {
            val t = line.trim()
            if (!t.startsWith("wlan")) continue
            // 欄位：介面、狀態、連線品質、訊號、雜訊…
            val raw = t.split(Regex("\\s+")).getOrNull(3)?.trimEnd('.')?.toIntOrNull() ?: continue
            val dbm = if (raw in 128..255) raw - 256 else raw
            validDbm(SignalKind.WIFI, dbm)?.let { return it }
        }
        return null
    }
}
