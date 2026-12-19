package com.johnliang119.speedtest

import java.util.Locale

/** 數值顯示格式。 */
object Format {
    fun mbps(v: Double): String = when {
        v.isNaN() -> "—"
        v >= 100 -> String.format(Locale.US, "%.0f", v)
        v >= 10 -> String.format(Locale.US, "%.1f", v)
        else -> String.format(Locale.US, "%.2f", v)
    }

    fun ms(v: Double): String = if (v.isNaN()) "—" else String.format(Locale.US, "%.0f", v)

    fun megabytes(bytes: Long): String = String.format(Locale.US, "%.1f MB", bytes / 1e6)
}
