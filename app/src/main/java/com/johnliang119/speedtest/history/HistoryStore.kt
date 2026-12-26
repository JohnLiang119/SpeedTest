package com.johnliang119.speedtest.history

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** 一筆歷史紀錄；數值取不到時為 null。 */
data class HistoryEntry(
    val time: Long,
    val network: String,
    val latencyMs: Double?,
    val jitterMs: Double?,
    val downMbps: Double,
    val upMbps: Double,
    val loadedLatencyMs: Double?,
    val colo: String,
    /** 開始測速時的訊號強度；舊紀錄或取不到時為 null。 */
    val signalDbm: Int? = null,
)

/** 本機保存最近 50 筆測速結果（SharedPreferences 內的 JSON 陣列）。 */
class HistoryStore(context: Context) {
    private val prefs = context.getSharedPreferences("history", Context.MODE_PRIVATE)

    companion object {
        const val MAX = 50
        private const val KEY = "entries"
    }

    fun load(): List<HistoryEntry> {
        val text = prefs.getString(KEY, null) ?: return emptyList()
        return try {
            val arr = JSONArray(text)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                HistoryEntry(
                    time = o.optLong("t"),
                    network = o.optString("net"),
                    latencyMs = o.optNullableDouble("lat"),
                    jitterMs = o.optNullableDouble("jit"),
                    downMbps = o.optDouble("down", 0.0),
                    upMbps = o.optDouble("up", 0.0),
                    loadedLatencyMs = o.optNullableDouble("loaded"),
                    colo = o.optString("colo"),
                    signalDbm = if (o.has("sig")) o.optInt("sig") else null,
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** 新的放最前面，超過 50 筆捨棄最舊的。 */
    fun add(e: HistoryEntry) {
        val list = (listOf(e) + load()).take(MAX)
        val arr = JSONArray()
        for (x in list) {
            arr.put(JSONObject().apply {
                put("t", x.time)
                put("net", x.network)
                x.latencyMs?.let { put("lat", it) }
                x.jitterMs?.let { put("jit", it) }
                put("down", x.downMbps)
                put("up", x.upMbps)
                x.loadedLatencyMs?.let { put("loaded", it) }
                put("colo", x.colo)
                x.signalDbm?.let { put("sig", it) }
            })
        }
        prefs.edit().putString(KEY, arr.toString()).apply()
    }

    fun clear() {
        prefs.edit().remove(KEY).apply()
    }

    private fun JSONObject.optNullableDouble(key: String): Double? =
        if (has(key) && !isNull(key)) optDouble(key).takeIf { !it.isNaN() } else null
}
