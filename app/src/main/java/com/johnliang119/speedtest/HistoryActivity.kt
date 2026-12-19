package com.johnliang119.speedtest

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.ListView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.johnliang119.speedtest.history.HistoryEntry
import com.johnliang119.speedtest.history.HistoryStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 歷史紀錄：最近 50 筆，可清除。清單可用遙控器上下捲動。 */
class HistoryActivity : AppCompatActivity() {
    private lateinit var store: HistoryStore
    private lateinit var list: ListView
    private lateinit var empty: TextView
    private lateinit var clearBtn: Button
    private var entries: List<HistoryEntry> = emptyList()
    private val fmt = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.TAIWAN)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_history)
        store = HistoryStore(this)
        list = findViewById(R.id.list)
        empty = findViewById(R.id.empty)
        clearBtn = findViewById(R.id.btn_clear)
        list.adapter = adapter
        clearBtn.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle(R.string.history_clear)
                .setMessage(R.string.history_clear_confirm)
                .setPositiveButton(R.string.history_clear) { _, _ -> store.clear(); reload() }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }
        reload()
    }

    private fun reload() {
        entries = store.load()
        adapter.notifyDataSetChanged()
        val none = entries.isEmpty()
        empty.visibility = if (none) View.VISIBLE else View.GONE
        list.visibility = if (none) View.GONE else View.VISIBLE
        clearBtn.isEnabled = !none
        if (none) clearBtn.isFocusable = false else list.requestFocus()
    }

    private fun mbps(v: Double) = if (v.isNaN()) "—" else Format.mbps(v)
    private fun ms(v: Double) = if (v.isNaN()) "—" else Format.ms(v)

    private val adapter = object : BaseAdapter() {
        override fun getCount() = entries.size
        override fun getItem(position: Int) = entries[position]
        override fun getItemId(position: Int) = entries[position].timeMillis

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val v = convertView ?: LayoutInflater.from(parent.context).inflate(R.layout.item_history, parent, false)
            val e = entries[position]
            val colo = if (e.colo.isEmpty()) "" else "　機房 ${e.colo}"
            v.findViewById<TextView>(R.id.line1).text = "${fmt.format(Date(e.timeMillis))}　${e.networkType}$colo"
            v.findViewById<TextView>(R.id.line2).text = "下載 ${mbps(e.downloadMbps)}　上傳 ${mbps(e.uploadMbps)} Mbps"
            v.findViewById<TextView>(R.id.line3).text =
                "延遲 ${ms(e.latencyMs)} ms　抖動 ${ms(e.jitterMs)} ms　負載下延遲 ${ms(e.loadedLatencyMs)} ms"
            return v
        }
    }
}
