package com.johnliang119.speedtest.signal

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.os.Build
import android.telephony.CellSignalStrength
import android.telephony.CellSignalStrengthGsm
import android.telephony.CellSignalStrengthLte
import android.telephony.CellSignalStrengthNr
import android.telephony.CellSignalStrengthTdscdma
import android.telephony.CellSignalStrengthWcdma
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.annotation.RequiresApi
import java.io.File

/** 一次讀值；取不到的欄位為 null。 */
data class SignalReading(
    val dbm: Int? = null,
    val kind: SignalKind = SignalKind.WIFI,
    /** Wi‑Fi 頻段（2.4／5／6 GHz）或行動網路世代（4G／5G…）。 */
    val detail: String? = null,
    val linkMbps: Int? = null,
)

/**
 * 讀取目前連線的訊號強度。只用既有的 ACCESS_NETWORK_STATE，不需定位、電話或 Wi‑Fi 權限。
 * - Wi‑Fi：Android 10 起由 NetworkCapabilities 取得；更舊版本嘗試讀 /proc/net/wireless。
 * - 行動網路：Android 10 起由 TelephonyManager.getSignalStrength() 取得。
 * - 乙太網路或取不到：dbm 為 null。
 */
object SignalReader {

    fun read(context: Context): SignalReading = try {
        readActive(context)
    } catch (_: Exception) {
        // 各廠牌實作不一，任何例外都當作取不到
        SignalReading()
    }

    @Suppress("DEPRECATION")
    private fun readActive(context: Context): SignalReading {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return SignalReading()
        val network = cm.activeNetwork ?: return SignalReading()
        var caps = cm.getNetworkCapabilities(network) ?: return SignalReading()
        // VPN 本身沒有訊號值，改看底層的實體網路
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        ) {
            caps = cm.allNetworks.mapNotNull { cm.getNetworkCapabilities(it) }.firstOrNull {
                it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                    !it.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            } ?: caps
        }
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) wifi(caps) else wifiLegacy()
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> cellular(context)
            else -> SignalReading()
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun wifi(caps: NetworkCapabilities): SignalReading {
        val info = caps.transportInfo as? WifiInfo
        val dbm = SignalMath.validDbm(SignalKind.WIFI, info?.rssi)
            ?: SignalMath.validDbm(SignalKind.WIFI, caps.signalStrength)
        return SignalReading(
            dbm = dbm,
            kind = SignalKind.WIFI,
            detail = info?.let { SignalMath.band(it.frequency) },
            linkMbps = info?.linkSpeed?.takeIf { it > 0 },
        )
    }

    private fun wifiLegacy(): SignalReading {
        // Android 9 以下要 ACCESS_WIFI_STATE 才能用 WifiManager；本 App 不加權限，改讀核心資訊
        val dbm = try {
            SignalMath.parseProcWireless(File("/proc/net/wireless").readText())
        } catch (_: Exception) {
            null
        }
        return SignalReading(dbm = dbm, kind = SignalKind.WIFI)
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun cellular(context: Context): SignalReading {
        var tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            ?: return SignalReading()
        // 雙卡手機：讀行動數據那張卡
        val subId = SubscriptionManager.getDefaultDataSubscriptionId()
        if (subId != SubscriptionManager.INVALID_SUBSCRIPTION_ID) tm = tm.createForSubscriptionId(subId)
        val cells = tm.signalStrength?.cellSignalStrengths.orEmpty()
        val readings = cells.mapNotNull { toReading(it) }
        // 5G 非獨立組網時會同時回報 4G 與 5G，以 5G 為準
        return readings.firstOrNull { it.detail == "5G" }
            ?: readings.firstOrNull()
            ?: SignalReading(kind = SignalKind.CELL_LTE_NR)
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun toReading(cell: CellSignalStrength): SignalReading? {
        val (kind, generation) = when (cell) {
            is CellSignalStrengthNr -> SignalKind.CELL_LTE_NR to "5G"
            is CellSignalStrengthLte -> SignalKind.CELL_LTE_NR to "4G"
            is CellSignalStrengthWcdma, is CellSignalStrengthTdscdma -> SignalKind.CELL_LEGACY to "3G"
            is CellSignalStrengthGsm -> SignalKind.CELL_LEGACY to "2G"
            else -> SignalKind.CELL_LEGACY to null
        }
        val dbm = SignalMath.validDbm(kind, cell.dbm) ?: return null
        return SignalReading(dbm = dbm, kind = kind, detail = generation)
    }
}
