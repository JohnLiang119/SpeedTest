package com.johnliang119.speedtest

import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.johnliang119.speedtest.history.HistoryEntry
import com.johnliang119.speedtest.history.HistoryStore
import com.johnliang119.speedtest.signal.SignalLevel
import com.johnliang119.speedtest.signal.SignalMath
import com.johnliang119.speedtest.signal.SignalReader
import com.johnliang119.speedtest.speed.CancelledException
import com.johnliang119.speedtest.speed.NetInfo
import com.johnliang119.speedtest.speed.Phase
import com.johnliang119.speedtest.speed.ServerMeta
import com.johnliang119.speedtest.speed.SpeedTester
import com.johnliang119.speedtest.speed.TestConfig
import com.johnliang119.speedtest.speed.TestResult
import com.johnliang119.speedtest.update.UpdateManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity(), SpeedTester.Listener {

    private lateinit var settings: Settings
    private lateinit var history: HistoryStore
    private lateinit var updater: UpdateManager

    // 畫面元件（橫直切換時重新綁定）
    private lateinit var gauge: GaugeView
    private lateinit var netText: TextView
    private lateinit var signalText: TextView
    private lateinit var infoText: TextView
    private lateinit var statusText: TextView
    private lateinit var btnStart: Button
    private val cardValues = mutableMapOf<String, TextView>()

    // 畫面狀態（重新綁定後據此重繪）
    private var tester: SpeedTester? = null
    private val values = linkedMapOf(
        CARD_LATENCY to "—", CARD_JITTER to "—", CARD_DOWN to "—",
        CARD_UP to "—", CARD_LOADED to "—", CARD_USAGE to "—",
    )
    private var meta: ServerMeta? = null
    private var gaugeSpeed = 0.0
    private var gaugeValueText = "—"
    private var gaugeUnit = "Mbps"
    private var gaugePhase = "準備就緒"
    private var gaugeColor = COLOR_DOWN
    private var status = ""

    // 訊號強度：畫面可見時每秒更新
    private val handler = Handler(Looper.getMainLooper())
    private val signalTicker = object : Runnable {
        override fun run() {
            refreshNetwork()
            handler.postDelayed(this, SIGNAL_INTERVAL_MS)
        }
    }

    companion object {
        private const val SIGNAL_INTERVAL_MS = 1000L
        private const val CARD_LATENCY = "延遲"
        private const val CARD_JITTER = "抖動"
        private const val CARD_DOWN = "下載"
        private const val CARD_UP = "上傳"
        private const val CARD_LOADED = "負載延遲"
        private const val CARD_USAGE = "本次用量"
        private val COLOR_DOWN = Color.parseColor("#26C6DA")
        private val COLOR_UP = Color.parseColor("#AB47BC")
        private val COLOR_LATENCY = Color.parseColor("#FFB300")

        fun fmtMbps(v: Double): String = when {
            v < 10 -> String.format(Locale.US, "%.2f", v)
            v < 100 -> String.format(Locale.US, "%.1f", v)
            else -> String.format(Locale.US, "%.0f", v)
        }

        fun fmtMs(v: Double?): String = if (v == null) "—" else String.format(Locale.US, "%.1f", v)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = Settings(this)
        history = HistoryStore(this)
        updater = UpdateManager(this)
        setContentView(R.layout.activity_main)
        applySystemBarInsets(this)
        bindViews()
        render()
        btnStart.requestFocus()
        if (savedInstanceState == null) updater.check(manual = false)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // 測試進行中不重建 Activity，只換版面（layout / layout-land）並重繪狀態
        val focusedStart = currentFocus?.id
        setContentView(R.layout.activity_main)
        bindViews()
        render()
        (focusedStart?.let { findViewById<View>(it) } ?: btnStart).requestFocus()
    }

    override fun onResume() {
        super.onResume()
        updater.onResume()
        refreshNetwork()
    }

    override fun onStart() {
        super.onStart()
        handler.post(signalTicker)
    }

    override fun onStop() {
        handler.removeCallbacks(signalTicker)
        super.onStop()
    }

    override fun onDestroy() {
        tester?.cancel()
        super.onDestroy()
    }

    private fun bindViews() {
        gauge = findViewById(R.id.gauge)
        netText = findViewById(R.id.netText)
        signalText = findViewById(R.id.signalText)
        infoText = findViewById(R.id.infoText)
        statusText = findViewById(R.id.statusText)
        btnStart = findViewById(R.id.btnStart)
        findViewById<TextView>(R.id.versionText).text = "v${BuildConfig.VERSION_NAME}"
        btnStart.setOnClickListener { onStartStop() }
        findViewById<Button>(R.id.btnHistory).setOnClickListener { showHistory() }
        findViewById<Button>(R.id.btnSettings).setOnClickListener { showSettings() }
        findViewById<Button>(R.id.btnUpdate).setOnClickListener { updater.check(manual = true) }
        findViewById<Button>(R.id.btnCharge).setOnClickListener {
            startActivity(android.content.Intent(this, com.johnliang119.speedtest.charge.ChargeActivity::class.java))
        }
        buildCards(findViewById(R.id.resultGrid))
    }

    /** 結果卡片：直向每列 2 張、橫向每列 3 張。 */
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
            card.findViewById<TextView>(R.id.cardLabel).text = "$key（${unitOf(key)}）"
            cardValues[key] = card.findViewById(R.id.cardValue)
            val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            val m = (4 * dp).toInt()
            lp.setMargins(m, m, m, m)
            row!!.addView(card, lp)
        }
    }

    private fun unitOf(key: String) = when (key) {
        CARD_DOWN, CARD_UP -> "Mbps"
        CARD_USAGE -> "MB"
        else -> "ms"
    }

    private fun render() {
        for ((k, v) in values) cardValues[k]?.text = v
        gauge.accentColor = gaugeColor
        gauge.valueText = gaugeValueText
        gauge.unitText = gaugeUnit
        gauge.phaseText = gaugePhase
        gauge.setSpeed(gaugeSpeed, animate = false)
        renderInfo()
        statusText.text = status
        statusText.visibility = if (status.isEmpty()) View.GONE else View.VISIBLE
        btnStart.text = if (tester != null) "停止" else "開始測速"
        refreshNetwork()
    }

    private fun refreshNetwork() {
        if (!::netText.isInitialized) return
        val metered = if (NetInfo.isMetered(this)) "（計量）" else ""
        netText.text = "網路：${NetInfo.typeLabel(this)}$metered　測試時間：${if (settings.quickMode) "快速 5 秒" else "標準 10 秒"}"
        refreshSignal()
    }

    private fun refreshSignal() {
        val s = SignalReader.read(this)
        val dbm = s.dbm
        if (dbm == null) {
            signalText.text = "訊號強度：—"
            signalText.setTextColor(getColor(R.color.text_secondary))
            return
        }
        val level = SignalMath.level(s.kind, dbm)
        val extra = listOfNotNull(s.detail, s.linkMbps?.let { "連線速率 $it Mbps" })
        signalText.text = "訊號強度：$dbm dBm（${level.label}）" +
            extra.joinToString("") { "　$it" }
        signalText.setTextColor(
            getColor(
                when (level) {
                    SignalLevel.EXCELLENT, SignalLevel.GOOD -> R.color.signal_good
                    SignalLevel.FAIR -> R.color.focus_ring
                    SignalLevel.WEAK -> R.color.signal_weak
                },
            ),
        )
    }

    private fun renderInfo() {
        val m = meta
        infoText.text = if (m == null) {
            "公網 IP：—　ISP：—\nCloudflare 機房：—"
        } else {
            val colo = if (m.city.isNotEmpty()) "${m.colo}（${m.city}）" else m.colo.ifEmpty { "—" }
            "公網 IP：${m.ip.ifEmpty { "—" }}　ISP：${m.isp.ifEmpty { "—" }}\nCloudflare 機房：$colo"
        }
    }

    // ---- 開始／停止 ----

    private fun onStartStop() {
        val t = tester
        if (t != null) {
            t.cancel()
            return
        }
        if (!NetInfo.isConnected(this)) {
            MaterialAlertDialogBuilder(this)
                .setTitle("沒有網路連線")
                .setMessage("目前沒有可用的網路，請連上 Wi‑Fi、乙太網路或行動數據後再試。")
                .setPositiveButton("確定", null)
                .show()
            return
        }
        if (NetInfo.isMetered(this) && settings.meteredWarning) confirmMetered() else startTest()
    }

    /** 計量網路（行動數據、手機熱點）開始前確認，並寫出預估用量。 */
    private fun confirmMetered() {
        val sec = settings.durationMs / 1000.0
        val last = history.load().firstOrNull()
        val (down, up, basis) = if (last != null && last.downMbps > 0) {
            Triple(last.downMbps, last.upMbps, "依上次結果（下載 ${fmtMbps(last.downMbps)}／上傳 ${fmtMbps(last.upMbps)} Mbps）估算")
        } else {
            Triple(50.0, 20.0, "以下載 50／上傳 20 Mbps 估算")
        }
        val estMb = (down + up) * sec / 8.0
        val per100 = 100.0 * sec * 2 / 8.0
        val dp = resources.displayMetrics.density
        val check = CheckBox(this).apply { text = "不再提醒" }
        val msg = TextView(this).apply {
            text = "目前是計量網路（行動數據或手機熱點），測速會消耗流量。\n\n" +
                "$basis，本次約 ${String.format(Locale.US, "%.0f", estMb)} MB。\n" +
                "網速越快用量越多：下載與上傳各 100 Mbps 時約 ${String.format(Locale.US, "%.0f", per100)} MB。"
            textSize = 16f
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = (24 * dp).toInt()
            setPadding(p, p / 2, p, 0)
            addView(msg)
            addView(check)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("計量網路提醒")
            .setView(box)
            .setPositiveButton("開始測速") { _, _ ->
                if (check.isChecked) settings.meteredWarning = false
                startTest()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun startTest() {
        for (k in values.keys) values[k] = "—"
        meta = null
        status = ""
        gaugeSpeed = 0.0
        gaugeValueText = "—"
        gaugeUnit = "Mbps"
        gaugePhase = "準備中"
        val t = SpeedTester(TestConfig(durationMs = settings.durationMs), this)
        tester = t
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        render()
        val network = NetInfo.typeLabel(this)
        // 歷史紀錄存開始測速當下的訊號強度
        val signalDbm = SignalReader.read(this).dbm
        Thread {
            try {
                val r = t.run()
                runOnUiThread { onFinished(r, network, signalDbm) }
            } catch (_: CancelledException) {
                runOnUiThread { onEnded("已停止測試") }
            } catch (e: Exception) {
                runOnUiThread { onEnded(SpeedTester.describe(e), error = true) }
            } catch (e: Throwable) {
                // 例如記憶體不足：仍不可閃退
                runOnUiThread { onEnded("發生錯誤：${e.javaClass.simpleName}", error = true) }
            }
        }.apply { isDaemon = true; name = "speed-test" }.start()
    }

    private fun onFinished(r: TestResult, network: String, signalDbm: Int?) {
        values[CARD_LATENCY] = fmtMs(r.latencyMs)
        values[CARD_JITTER] = fmtMs(r.jitterMs)
        values[CARD_DOWN] = fmtMbps(r.downMbps)
        values[CARD_UP] = fmtMbps(r.upMbps)
        values[CARD_LOADED] = fmtMs(r.loadedLatencyMs)
        values[CARD_USAGE] = String.format(Locale.US, "%.1f", r.totalBytes / 1e6)
        meta = r.meta
        history.add(
            HistoryEntry(
                time = System.currentTimeMillis(),
                network = network,
                latencyMs = r.latencyMs,
                jitterMs = r.jitterMs,
                downMbps = r.downMbps,
                upMbps = r.upMbps,
                loadedLatencyMs = r.loadedLatencyMs,
                colo = r.meta.colo,
                signalDbm = signalDbm,
            ),
        )
        gaugeColor = COLOR_DOWN
        gaugeSpeed = r.downMbps
        gaugeValueText = fmtMbps(r.downMbps)
        gaugeUnit = "Mbps（下載）"
        gaugePhase = "完成"
        val fail = if (r.latencyFailures > 0) "延遲測試失敗 ${r.latencyFailures} 次。" else ""
        onEnded("測試完成。$fail", keepGauge = true)
    }

    private fun onEnded(message: String, error: Boolean = false, keepGauge: Boolean = false) {
        tester = null
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        status = message
        if (!keepGauge) {
            gaugeSpeed = 0.0
            gaugeValueText = "—"
            gaugeUnit = "Mbps"
            gaugePhase = if (error) "測試失敗" else "已停止"
        }
        if (!isFinishing) {
            render()
            if (error) {
                MaterialAlertDialogBuilder(this)
                    .setTitle("測速失敗")
                    .setMessage(message)
                    .setPositiveButton("確定", null)
                    .show()
            }
        }
    }

    // ---- SpeedTester.Listener（背景執行緒）----

    override fun onPhase(phase: Phase) = runOnUiThread {
        if (tester == null) return@runOnUiThread
        gaugePhase = phase.label
        when (phase) {
            Phase.LATENCY -> { gaugeColor = COLOR_LATENCY; gaugeUnit = "ms" }
            Phase.DOWNLOAD -> { gaugeColor = COLOR_DOWN; gaugeUnit = "Mbps"; gaugeSpeed = 0.0; gaugeValueText = "0" }
            Phase.UPLOAD -> { gaugeColor = COLOR_UP; gaugeUnit = "Mbps"; gaugeSpeed = 0.0; gaugeValueText = "0" }
            else -> Unit
        }
        gauge.accentColor = gaugeColor
        gauge.unitText = gaugeUnit
        gauge.phaseText = gaugePhase
        gauge.valueText = gaugeValueText
        gauge.setSpeed(gaugeSpeed)
    }

    override fun onSpeed(phase: Phase, mbps: Double) = runOnUiThread {
        if (tester == null) return@runOnUiThread
        gaugeSpeed = mbps
        gaugeValueText = fmtMbps(mbps)
        gauge.valueText = gaugeValueText
        gauge.setSpeed(mbps)
    }

    override fun onLatencySample(index: Int, count: Int, ms: Double?) = runOnUiThread {
        if (tester == null) return@runOnUiThread
        gaugePhase = "測量延遲 $index/$count"
        gaugeValueText = if (ms == null) "×" else String.format(Locale.US, "%.0f", ms)
        gauge.phaseText = gaugePhase
        gauge.valueText = gaugeValueText
    }

    override fun onMeta(meta: ServerMeta) = runOnUiThread {
        this.meta = meta
        renderInfo()
    }

    // ---- 歷史紀錄 ----

    private fun showHistory() {
        val entries = history.load()
        if (entries.isEmpty()) {
            MaterialAlertDialogBuilder(this)
                .setTitle("歷史紀錄")
                .setMessage("尚無紀錄。")
                .setPositiveButton("關閉", null)
                .show()
            return
        }
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.TAIWAN)
        val lines = entries.map { e ->
            "${fmt.format(Date(e.time))}　${e.network}　${e.colo.ifEmpty { "—" }}　訊號 ${e.signalDbm?.let { "$it dBm" } ?: "—"}\n" +
                "下載 ${fmtMbps(e.downMbps)}／上傳 ${fmtMbps(e.upMbps)} Mbps\n" +
                "延遲 ${fmtMs(e.latencyMs)} ms　抖動 ${fmtMs(e.jitterMs)} ms　負載延遲 ${fmtMs(e.loadedLatencyMs)} ms"
        }
        val list = ListView(this).apply {
            adapter = ArrayAdapter(this@MainActivity, R.layout.history_item, lines)
            itemsCanFocus = false
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("歷史紀錄（最近 ${entries.size} 筆）")
            .setView(list)
            .setPositiveButton("關閉", null)
            .setNeutralButton("清除全部") { _, _ ->
                MaterialAlertDialogBuilder(this)
                    .setTitle("清除歷史紀錄")
                    .setMessage("確定要刪除全部 ${entries.size} 筆紀錄？")
                    .setPositiveButton("清除") { _, _ -> history.clear() }
                    .setNegativeButton("取消", null)
                    .show()
            }
            .show()
    }

    // ---- 設定 ----

    private fun showSettings() {
        val dp = resources.displayMetrics.density
        val group = RadioGroup(this).apply {
            addView(RadioButton(context).apply { id = View.generateViewId(); text = "標準（每項 10 秒）"; tag = false })
            addView(RadioButton(context).apply { id = View.generateViewId(); text = "快速（每項 5 秒）"; tag = true })
        }
        group.check(group.getChildAt(if (settings.quickMode) 1 else 0).id)
        val metered = CheckBox(this).apply {
            text = "計量網路（行動數據／熱點）開始前先確認"
            isChecked = settings.meteredWarning
        }
        val title = TextView(this).apply { text = "測試時間"; gravity = Gravity.START }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = (24 * dp).toInt()
            setPadding(p, p / 2, p, 0)
            addView(title)
            addView(group)
            addView(metered)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("設定")
            .setView(box)
            .setPositiveButton("儲存") { _, _ ->
                val checked = group.findViewById<RadioButton>(group.checkedRadioButtonId)
                settings.quickMode = checked?.tag == true
                settings.meteredWarning = metered.isChecked
                refreshNetwork()
            }
            .setNegativeButton("取消", null)
            .show()
    }
}
