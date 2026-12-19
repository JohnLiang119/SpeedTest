package com.johnliang119.speedtest.charge

import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Color
import android.os.BatteryManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.johnliang119.speedtest.GaugeView
import com.johnliang119.speedtest.R
import com.johnliang119.speedtest.applySystemBarInsets
import java.util.Locale

/**
 * 充電測試：每秒讀取電池的電流與電壓，算出電池端充電瓦數，並記錄最高值與 10 秒平均。
 * 只用 BatteryManager 與 ACTION_BATTERY_CHANGED（黏性廣播），不需任何權限。
 */
class ChargeActivity : AppCompatActivity() {

    companion object {
        private const val INTERVAL_MS = 1000L
        private const val AVG_WINDOW_MS = 10_000L
        private const val CARD_CURRENT = "電流（mA）"
        private const val CARD_VOLTAGE = "電壓（V）"
        private const val CARD_PEAK = "最高（W）"
        private const val CARD_AVG = "10 秒平均（W）"
        private const val CARD_LEVEL = "電量（%）"
        private const val CARD_TEMP = "溫度（°C）"
        private val COLOR_CHARGE = Color.parseColor("#66BB6A")
        private val COLOR_IDLE = Color.parseColor("#78909C")
    }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var battery: BatteryManager

    private lateinit var gauge: GaugeView
    private lateinit var stateText: TextView
    private val cardValues = mutableMapOf<String, TextView>()

    private val values = linkedMapOf(
        CARD_CURRENT to "—", CARD_VOLTAGE to "—", CARD_PEAK to "—",
        CARD_AVG to "—", CARD_LEVEL to "—", CARD_TEMP to "—",
    )
    private var watts = 0.0
    private var charging = false
    private var stateLine = "讀取中…"
    private var peakW = 0.0
    /** 充電中的功率樣本（時間, 瓦）。 */
    private val recent = ArrayDeque<Pair<Long, Double>>()

    private val ticker = object : Runnable {
        override fun run() {
            sample()
            handler.postDelayed(this, INTERVAL_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        battery = getSystemService(BATTERY_SERVICE) as BatteryManager
        setContentView(R.layout.activity_charge)
        applySystemBarInsets(this)
        bindViews()
        render()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val focused = currentFocus?.id
        setContentView(R.layout.activity_charge)
        bindViews()
        render()
        focused?.let { findViewById<android.view.View>(it)?.requestFocus() }
    }

    override fun onResume() {
        super.onResume()
        handler.post(ticker)
    }

    override fun onPause() {
        handler.removeCallbacks(ticker)
        super.onPause()
    }

    private fun bindViews() {
        gauge = findViewById(R.id.chargeGauge)
        gauge.ticks = doubleArrayOf(0.0, 5.0, 10.0, 15.0, 20.0, 30.0, 45.0, 65.0, 90.0, 120.0)
        stateText = findViewById(R.id.chargeState)
        val reset = findViewById<Button>(R.id.btnResetPeak)
        reset.setOnClickListener {
            peakW = 0.0
            recent.clear()
            values[CARD_PEAK] = "—"
            values[CARD_AVG] = "—"
            render()
        }
        findViewById<Button>(R.id.btnBack).setOnClickListener { finish() }
        buildCards(findViewById(R.id.chargeGrid))
        reset.requestFocus()
    }

    private fun buildCards(grid: LinearLayout) {
        grid.removeAllViews()
        cardValues.clear()
        val perRow = if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) 3 else 2
        val dp = resources.displayMetrics.density
        var row: LinearLayout? = null
        for ((i, key) in values.keys.withIndex()) {
            if (i % perRow == 0) {
                row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                grid.addView(row)
            }
            val card = layoutInflater.inflate(R.layout.result_card, row, false)
            card.findViewById<TextView>(R.id.cardLabel).text = key
            cardValues[key] = card.findViewById(R.id.cardValue)
            val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            val m = (4 * dp).toInt()
            lp.setMargins(m, m, m, m)
            row!!.addView(card, lp)
        }
    }

    private fun render() {
        for ((k, v) in values) cardValues[k]?.text = v
        gauge.accentColor = if (charging) COLOR_CHARGE else COLOR_IDLE
        gauge.unitText = "W"
        gauge.valueText = if (watts > 0) fmt(watts, if (watts < 10) 2 else 1) else "—"
        gauge.phaseText = if (charging) "充電中" else "未充電"
        gauge.setSpeed(watts)
        stateText.text = stateLine
    }

    private fun fmt(v: Double, digits: Int) = String.format(Locale.US, "%.${digits}f", v)

    private fun sample() {
        val intent: Intent? = try {
            registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        } catch (_: Exception) {
            null
        }
        if (intent == null || !intent.getBooleanExtra(BatteryManager.EXTRA_PRESENT, true)) {
            watts = 0.0
            charging = false
            stateLine = "此裝置沒有電池（例如電視盒），無法測試充電。"
            render()
            return
        }

        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val voltage = ChargeMath.voltageV(intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0))
        val tempRaw = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        val rawCurrent = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)

        charging = plugged != 0
        val source = when (plugged) {
            BatteryManager.BATTERY_PLUGGED_AC -> "充電器"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB（電腦）"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "無線充電"
            8 -> "底座" // BATTERY_PLUGGED_DOCK（API 33）
            0 -> "未接上"
            else -> "其他"
        }
        val statusText = when (status) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "充電中"
            BatteryManager.BATTERY_STATUS_FULL -> "已充飽"
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "已接上但未充電"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "放電中"
            else -> "狀態不明"
        }

        val unsupported = ChargeMath.isCurrentUnsupported(rawCurrent)
        val currentMa = if (unsupported) 0.0 else ChargeMath.currentMa(rawCurrent)
        watts = if (unsupported) 0.0 else ChargeMath.powerW(voltage, currentMa)

        val now = SystemClock.elapsedRealtime()
        if (charging && watts > 0) {
            if (watts > peakW) peakW = watts
            recent.addLast(now to watts)
        }
        while (recent.isNotEmpty() && now - recent.first().first > AVG_WINDOW_MS) recent.removeFirst()

        values[CARD_CURRENT] = if (unsupported) "不支援" else fmt(currentMa, 0)
        values[CARD_VOLTAGE] = if (voltage > 0) fmt(voltage, 2) else "—"
        values[CARD_PEAK] = if (peakW > 0) fmt(peakW, 1) else "—"
        values[CARD_AVG] = if (recent.isNotEmpty()) fmt(recent.map { it.second }.average(), 1) else "—"
        values[CARD_LEVEL] = if (level >= 0 && scale > 0) "${level * 100 / scale}" else "—"
        values[CARD_TEMP] = if (tempRaw != Int.MIN_VALUE) fmt(ChargeMath.temperatureC(tempRaw), 1) else "—"

        // 部分機型在廣播中附上充電器宣告的最大電流（µA）與電壓（µV），非標準欄位，有才顯示
        val maxI = intent.getIntExtra("max_charging_current", 0)
        val maxV = intent.getIntExtra("max_charging_voltage", 0)
        val declared = if (maxI > 0 && maxV > 0) {
            "　充電器宣告約 ${fmt(maxI / 1e6 * maxV / 1e6, 1)} W"
        } else {
            ""
        }
        stateLine = buildString {
            append("狀態：$statusText　來源：$source$declared")
            if (unsupported) append("\n此裝置不提供即時電流，無法計算瓦數。")
            else if (!charging) append("\n請接上充電器，數值會在幾秒內穩定。")
        }
        render()
    }
}
