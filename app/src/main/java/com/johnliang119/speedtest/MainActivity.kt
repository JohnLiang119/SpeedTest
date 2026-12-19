package com.johnliang119.speedtest

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.johnliang119.speedtest.net.ConnectionInfo
import com.johnliang119.speedtest.net.NetworkInfo
import com.johnliang119.speedtest.net.Phase
import com.johnliang119.speedtest.net.SpeedTestEngine
import com.johnliang119.speedtest.net.TestConfig
import com.johnliang119.speedtest.net.TestResult
import com.johnliang119.speedtest.history.HistoryStore
import com.johnliang119.speedtest.ui.GaugeView
import com.johnliang119.speedtest.update.UpdateController

/** 主畫面：儀表、連線資訊、結果卡片與操作按鈕。手機與電視共用。 */
class MainActivity : AppCompatActivity(), SpeedTestEngine.Listener {

    private lateinit var gauge: GaugeView
    private lateinit var status: TextView
    private lateinit var startBtn: Button
    private lateinit var infoNetwork: TextView
    private lateinit var infoColo: TextView
    private lateinit var infoIp: TextView
    private lateinit var infoIsp: TextView
    private lateinit var vLatency: TextView
    private lateinit var vJitter: TextView
    private lateinit var vLoaded: TextView
    private lateinit var vDownload: TextView
    private lateinit var vUpload: TextView
    private lateinit var vUsage: TextView

    private lateinit var settings: Settings
    private lateinit var updater: UpdateController

    private val colorDownload = Color.parseColor("#3DDC97")
    private val colorUpload = Color.parseColor("#A78BFA")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        settings = Settings(this)
        updater = UpdateController(this)

        gauge = findViewById(R.id.gauge)
        status = findViewById(R.id.status)
        startBtn = findViewById(R.id.btn_start)
        infoNetwork = info(R.id.info_network, R.string.info_network)
        infoColo = info(R.id.info_colo, R.string.info_colo)
        infoIp = info(R.id.info_ip, R.string.info_ip)
        infoIsp = info(R.id.info_isp, R.string.info_isp)
        vDownload = cell(R.id.cell_download, R.string.label_download)
        vUpload = cell(R.id.cell_upload, R.string.label_upload)
        vUsage = cell(R.id.cell_usage, R.string.label_usage)
        vLatency = cell(R.id.cell_latency, R.string.label_latency)
        vJitter = cell(R.id.cell_jitter, R.string.label_jitter)
        vLoaded = cell(R.id.cell_loaded, R.string.label_loaded)
        findViewById<TextView>(R.id.version).text = getString(R.string.version_fmt, BuildConfig.VERSION_NAME)

        startBtn.setOnClickListener { if (TestSession.running) TestSession.stop() else onStartClicked() }
        findViewById<Button>(R.id.btn_history).setOnClickListener {
            startActivity(Intent(this, HistoryActivity::class.java))
        }
        findViewById<Button>(R.id.btn_update).setOnClickListener { updater.check(manual = true) }
        findViewById<Button>(R.id.btn_settings).setOnClickListener { showSettings() }
        startBtn.requestFocus()

        if (savedInstanceState == null) updater.check(manual = false)
    }

    private fun info(id: Int, label: Int): TextView {
        val v = findViewById<View>(id)
        v.findViewById<TextView>(R.id.label).setText(label)
        return v.findViewById(R.id.value)
    }

    private fun cell(id: Int, label: Int): TextView {
        val v = findViewById<View>(id)
        v.findViewById<TextView>(R.id.label).setText(label)
        return v.findViewById(R.id.value)
    }

    override fun onStart() {
        super.onStart()
        TestSession.ui = this
        renderAll()
    }

    override fun onResume() {
        super.onResume()
        updater.onResume()
        if (!TestSession.running) infoNetwork.text = NetworkInfo.type(this)
    }

    override fun onStop() {
        if (TestSession.ui === this) TestSession.ui = null
        super.onStop()
    }

    override fun onDestroy() {
        // 使用者離開 App（非旋轉）時停止測試，避免在背景持續耗用流量
        if (isFinishing && TestSession.running) TestSession.stop()
        super.onDestroy()
    }

    // ---- 開始測試 ----

    private fun onStartClicked() {
        if (!NetworkInfo.isConnected(this)) {
            showStatus(getString(R.string.status_no_network), error = true)
            return
        }
        if (NetworkInfo.isMetered(this) && !settings.skipMeteredWarning) {
            showMeteredWarning()
        } else {
            startTest()
        }
    }

    /** 計量網路確認框：以上一次結果（沒有就假設下載 100／上傳 50 Mbps）估計用量。 */
    private fun showMeteredWarning() {
        val sec = settings.durationSec
        val last = try { HistoryStore(this).latest() } catch (_: Exception) { null }
        val dl = last?.downloadMbps?.takeUnless { it.isNaN() } ?: 100.0
        val ul = last?.uploadMbps?.takeUnless { it.isNaN() } ?: 50.0
        val bytes = ((dl + ul) * 1e6 / 8 * sec).toLong()
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_metered, null)
        view.findViewById<TextView>(R.id.message).text = getString(R.string.metered_msg, sec, Format.megabytes(bytes))
        val dontAsk = view.findViewById<CheckBox>(R.id.dont_ask)
        AlertDialog.Builder(this)
            .setTitle(R.string.metered_title)
            .setView(view)
            .setPositiveButton(R.string.metered_start) { _, _ ->
                if (dontAsk.isChecked) settings.skipMeteredWarning = true
                startTest()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun startTest() {
        val config = TestConfig(durationMs = settings.durationSec * 1000L)
        val type = NetworkInfo.type(this)
        TestSession.start(applicationContext, config, type)
        renderAll()
    }

    private fun showSettings() {
        val items = arrayOf(getString(R.string.settings_standard), getString(R.string.settings_quick))
        val b = AlertDialog.Builder(this)
            .setTitle(R.string.settings_title)
            .setSingleChoiceItems(items, if (settings.quickMode) 1 else 0) { d, which ->
                settings.quickMode = which == 1
                d.dismiss()
            }
            .setNegativeButton(R.string.close, null)
        if (settings.skipMeteredWarning) {
            b.setNeutralButton(R.string.settings_reset_metered) { _, _ ->
                settings.skipMeteredWarning = false
                Toast.makeText(this, R.string.settings_reset_done, Toast.LENGTH_SHORT).show()
            }
        }
        b.show()
    }

    // ---- 畫面更新 ----

    private fun renderAll() {
        val s = TestSession
        val r = s.result
        infoNetwork.text = r?.networkType ?: NetworkInfo.type(this)
        renderInfo(s.info ?: r?.info)
        if (r != null) renderResult(r) else clearResult()
        when (s.state) {
            TestSession.State.IDLE -> {
                gauge.phase = getString(R.string.phase_idle)
                gauge.setValue(0.0)
                showStatus(getString(R.string.status_idle))
            }
            TestSession.State.RUNNING -> {
                s.phase?.let { onPhase(it) }
                gauge.setValue(s.live)
                showStatus(getString(R.string.status_running))
            }
            TestSession.State.DONE -> r?.let { onFinished(it) }
            TestSession.State.STOPPED -> r?.let { onStopped(it) }
            TestSession.State.ERROR -> r?.let { onError(s.errorMessage.orEmpty(), it) }
        }
        updateButtons()
    }

    private fun updateButtons() {
        val running = TestSession.running
        startBtn.setText(if (running) R.string.stop else R.string.start)
        if (running) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun showStatus(text: String, error: Boolean = false) {
        status.text = text
        status.setTextColor(if (error) getColor(R.color.error) else getColor(R.color.text_dim))
    }

    private fun renderInfo(info: ConnectionInfo?) {
        if (info == null) {
            infoColo.text = "—"; infoIp.text = "—"; infoIsp.text = "—"
            return
        }
        infoColo.text = when {
            info.colo.isEmpty() -> "—"
            info.coloCity.isNotEmpty() -> "${info.colo}（${info.coloCity}）"
            else -> info.colo
        }
        infoIp.text = info.ip.ifEmpty { "—" }
        infoIsp.text = info.isp.ifEmpty { "—" }
    }

    private fun clearResult() {
        listOf(vLatency, vJitter, vLoaded, vDownload, vUpload).forEach { it.text = "—" }
        vUsage.text = "—"
    }

    private fun renderResult(r: TestResult) {
        vLatency.text = msText(r.latencyMs)
        vJitter.text = msText(r.jitterMs)
        vLoaded.text = msText(r.loadedLatencyMs)
        vDownload.text = mbpsText(r.downloadMbps)
        vUpload.text = mbpsText(r.uploadMbps)
        vUsage.text = if (r.totalBytes > 0) Format.megabytes(r.totalBytes) else "—"
    }

    private fun msText(v: Double) = if (v.isNaN()) "—" else Format.ms(v) + " ms"
    private fun mbpsText(v: Double) = if (v.isNaN()) "—" else Format.mbps(v) + " Mbps"

    // ---- SpeedTestEngine.Listener（經 TestSession 轉來，皆在主執行緒）----

    override fun onPhase(phase: Phase) {
        gauge.phase = phase.label
        gauge.setAccent(if (phase == Phase.UPLOAD) colorUpload else colorDownload)
        if (phase == Phase.LATENCY || phase == Phase.INFO) gauge.setValue(0.0)
        updateButtons()
    }

    override fun onInfo(info: ConnectionInfo) = renderInfo(info)

    override fun onLive(mbps: Double) {
        gauge.setValue(mbps)
        if (TestSession.phase == Phase.DOWNLOAD) vDownload.text = mbpsText(mbps)
        if (TestSession.phase == Phase.UPLOAD) vUpload.text = mbpsText(mbps)
    }

    override fun onPartial(result: TestResult) {
        vLatency.text = msText(result.latencyMs)
        vJitter.text = msText(result.jitterMs)
        vLoaded.text = msText(result.loadedLatencyMs)
        if (!result.downloadMbps.isNaN()) vDownload.text = mbpsText(result.downloadMbps)
        if (!result.uploadMbps.isNaN()) vUpload.text = mbpsText(result.uploadMbps)
        if (result.totalBytes > 0) vUsage.text = Format.megabytes(result.totalBytes)
    }

    override fun onFinished(result: TestResult) {
        renderResult(result)
        gauge.phase = Phase.DONE.label
        gauge.setAccent(colorDownload)
        gauge.setValue(result.downloadMbps)
        var msg = getString(R.string.status_done)
        if (result.latencyFailures > 0) msg += getString(R.string.status_latency_failures, result.latencyFailures)
        showStatus(msg)
        updateButtons()
    }

    override fun onStopped(result: TestResult) {
        renderResult(result)
        gauge.phase = getString(R.string.phase_stopped)
        gauge.setValue(0.0)
        showStatus(getString(R.string.status_stopped))
        updateButtons()
    }

    override fun onError(message: String, result: TestResult) {
        renderResult(result)
        gauge.phase = getString(R.string.phase_error)
        gauge.setValue(0.0)
        showStatus(message, error = true)
        updateButtons()
    }
}
