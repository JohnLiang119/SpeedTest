package com.johnliang119.speedtest.charge

import kotlin.math.abs

/**
 * 充電讀數的換算 —— 純函式，供 JVM 單元測試釘住。
 *
 * Android 文件說 BATTERY_PROPERTY_CURRENT_NOW 是微安培（µA）、充電時為正，
 * 但各廠牌實作不一：小米等機型常回報毫安培（mA），也有充電時為負值的。
 * 電壓（EXTRA_VOLTAGE）文件是毫伏（mV），少數機型回報伏特（V）。
 */
object ChargeMath {

    /** 讀不到電流（不支援）時系統回傳的值。 */
    fun isCurrentUnsupported(raw: Int): Boolean = raw == Int.MIN_VALUE || raw == Int.MAX_VALUE || raw == 0

    /**
     * 原始電流值 → 毫安培（取絕對值；方向由充電狀態判斷）。
     * 手機電池端電流實際不會超過約 20 A，因此絕對值大於 20,000 一律視為 µA。
     */
    fun currentMa(raw: Int): Double {
        val a = abs(raw.toLong()).toDouble()
        return if (a > 20_000) a / 1000.0 else a
    }

    /** 原始電壓值 → 伏特；小於 100 視為已經是伏特。 */
    fun voltageV(raw: Int): Double = when {
        raw <= 0 -> 0.0
        raw < 100 -> raw.toDouble()
        else -> raw / 1000.0
    }

    /** 電池端功率（瓦）＝ 電壓 × 電流。 */
    fun powerW(voltageV: Double, currentMa: Double): Double = voltageV * currentMa / 1000.0

    /** 溫度（EXTRA_TEMPERATURE 為 0.1 °C）。 */
    fun temperatureC(raw: Int): Double = raw / 10.0
}
