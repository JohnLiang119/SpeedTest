package com.johnliang119.speedtest

import android.app.Activity
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * targetSdk 35 起系統強制「邊到邊」顯示：內容會畫到狀態列與導覽列底下。
 * 在 android.R.id.content 上加狀態列／導覽列／瀏海的內距，橫直切換重新 setContentView 也仍有效。
 */
fun applySystemBarInsets(activity: Activity) {
    val content = activity.findViewById<View>(android.R.id.content)
    ViewCompat.setOnApplyWindowInsetsListener(content) { v, insets ->
        val bars = insets.getInsets(
            WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
        )
        v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
        WindowInsetsCompat.CONSUMED
    }
    ViewCompat.requestApplyInsets(content)
}
