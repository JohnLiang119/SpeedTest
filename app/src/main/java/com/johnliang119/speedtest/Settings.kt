package com.johnliang119.speedtest

import android.content.Context

/** 使用者設定：測試時間（標準 10 秒／快速 5 秒）與計量網路提醒。 */
class Settings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var quickMode: Boolean
        get() = prefs.getBoolean("quick", false)
        set(v) = prefs.edit().putBoolean("quick", v).apply()

    var skipMeteredWarning: Boolean
        get() = prefs.getBoolean("skip_metered", false)
        set(v) = prefs.edit().putBoolean("skip_metered", v).apply()

    val durationSec: Int get() = if (quickMode) 5 else 10
}
