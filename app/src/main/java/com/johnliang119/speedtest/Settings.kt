package com.johnliang119.speedtest

import android.content.Context

/** 使用者設定。 */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** true＝快速（5 秒），false＝標準（10 秒）。 */
    var quickMode: Boolean
        get() = prefs.getBoolean("quick", false)
        set(v) = prefs.edit().putBoolean("quick", v).apply()

    /** 計量網路開始前是否先確認。 */
    var meteredWarning: Boolean
        get() = prefs.getBoolean("meteredWarning", true)
        set(v) = prefs.edit().putBoolean("meteredWarning", v).apply()

    val durationMs: Long get() = if (quickMode) 5_000 else 10_000
}
