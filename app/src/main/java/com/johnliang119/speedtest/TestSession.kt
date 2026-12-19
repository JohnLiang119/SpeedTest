package com.johnliang119.speedtest

import android.content.Context
import com.johnliang119.speedtest.history.HistoryStore
import com.johnliang119.speedtest.net.ConnectionInfo
import com.johnliang119.speedtest.net.Phase
import com.johnliang119.speedtest.net.SpeedTestEngine
import com.johnliang119.speedtest.net.TestConfig
import com.johnliang119.speedtest.net.TestResult

/**
 * 跨 Activity 重建（旋轉螢幕）保存的測試狀態。只在主執行緒存取。
 * 畫面以 [ui] 接收即時事件；畫面不在時事件仍會更新狀態，完成時照樣寫入歷史紀錄。
 */
object TestSession : SpeedTestEngine.Listener {
    enum class State { IDLE, RUNNING, DONE, STOPPED, ERROR }

    var state = State.IDLE; private set
    var phase: Phase? = null; private set
    var live = 0.0; private set
    var result: TestResult? = null; private set
    var info: ConnectionInfo? = null; private set
    var errorMessage: String? = null; private set
    var ui: SpeedTestEngine.Listener? = null

    private var engine: SpeedTestEngine? = null
    private var history: HistoryStore? = null

    val running get() = state == State.RUNNING

    fun start(context: Context, config: TestConfig, networkType: String) {
        if (running) return
        history = HistoryStore(context)
        state = State.RUNNING
        phase = null
        live = 0.0
        info = null
        errorMessage = null
        result = TestResult(System.currentTimeMillis(), networkType)
        engine = SpeedTestEngine(config, networkType, this).also { it.start() }
    }

    fun stop() {
        engine?.stop()
    }

    override fun onPhase(phase: Phase) { this.phase = phase; ui?.onPhase(phase) }
    override fun onInfo(info: ConnectionInfo) { this.info = info; ui?.onInfo(info) }
    override fun onLive(mbps: Double) { live = mbps; ui?.onLive(mbps) }
    override fun onPartial(result: TestResult) { if (running) this.result = result; ui?.onPartial(result) }

    override fun onFinished(result: TestResult) {
        this.result = result
        state = State.DONE
        engine = null
        try { history?.add(result) } catch (_: Exception) {}
        ui?.onFinished(result)
    }

    override fun onStopped(result: TestResult) {
        this.result = result
        state = State.STOPPED
        engine = null
        ui?.onStopped(result)
    }

    override fun onError(message: String, result: TestResult) {
        this.result = result
        errorMessage = message
        state = State.ERROR
        engine = null
        ui?.onError(message, result)
    }
}
