package com.johnliang119.speedtest.speed

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/** 目前網路的類型與是否計量；不需定位權限、不讀 SSID。 */
object NetInfo {

    fun typeLabel(context: Context): String {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return "未知"
        val network = cm.activeNetwork ?: return "未連線"
        val caps = cm.getNetworkCapabilities(network) ?: return "未知"
        val base = when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi‑Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "行動數據"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "乙太網路"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH) -> "藍牙"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> null
            else -> "其他"
        }
        val vpn = caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        return when {
            vpn && base != null -> "VPN（$base）"
            vpn -> "VPN"
            else -> base ?: "其他"
        }
    }

    fun isConnected(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork ?: return false) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /** 手機熱點、行動數據等計量網路回傳 true。 */
    fun isMetered(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        return cm.isActiveNetworkMetered
    }
}
