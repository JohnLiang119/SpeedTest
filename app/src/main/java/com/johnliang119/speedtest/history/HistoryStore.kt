package com.johnliang119.speedtest.history

import android.content.Context
import com.johnliang119.speedtest.net.TestResult
import org.json.JSONArray
import org.json.JSONObject

/** 一筆歷史紀錄；未測到的數值為 NaN。 */
data class HistoryEntry(
    val timeMillis: Long,
    val networkType: String,
    val latencyMs: Double,
    val jitterMs: Double,
    val downloadMbps: Double,
    val uploadMbps: Double,
    val loadedLatencyMs: Double,
    val colo: String,
)

/** 本機保存最近 50 筆測速結果（SharedPreferences 內的 JSON 陣列，新的在前）。 */
class HistoryStore(context: Context) {
    companion object {
        const val MAX = 50
        private const val KEY = "entries"
    }

    private val prefs = context.applicationContext.getSharedPreferences("history", Context.MODE_PRIVATE)

    fun load(): List<HistoryEntry> = try {
        val arr = JSONArray(prefs.getString(KEY, "[]"))
        (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let(::fromJson) }
    } catch (_: Exception) {
        emptyList()
    }

    fun add(r: TestResult) {
        val e = HistoryEntry(
            r.timeMillis, r.networkType, r.latencyMs, r.jitterMs,
            r.downloadMbps, r.uploadMbps, r.loadedLatencyMs, r.info.colo,
        )
        val list = (listOf(e) + load()).take(MAX)
        val arr = JSONArray()
        list.forEach { arr.put(toJson(it)) }
        prefs.edit().putString(KEY, arr.toString()).apply()
    }

    fun clear() {
        prefs.edit().remove(KEY).apply()
    }

    /** 最近一筆（用於估計計量網路的用量）。 */
    fun latest(): HistoryEntry? = load().firstOrNull()

    private fun num(v: Double): Any = if (v.isNaN() || v.isInfinite()) JSONObject.NULL else v

    private fun toJson(e: HistoryEntry) = JSONObject().apply {
        put("t", e.timeMillis)
        put("net", e.networkType)
        put("lat", num(e.latencyMs))
        put("jit", num(e.jitterMs))
        put("dl", num(e.downloadMbps))
        put("ul", num(e.uploadMbps))
        put("llat", num(e.loadedLatencyMs))
        put("colo", e.colo)
    }

    private fun fromJson(j: JSONObject) = HistoryEntry(
        timeMillis = j.optLong("t"),
        networkType = j.optString("net"),
        latencyMs = j.optDouble("lat", Double.NaN),
        jitterMs = j.optDouble("jit", Double.NaN),
        downloadMbps = j.optDouble("dl", Double.NaN),
        uploadMbps = j.optDouble("ul", Double.NaN),
        loadedLatencyMs = j.optDouble("llat", Double.NaN),
        colo = j.optString("colo"),
    )
}
