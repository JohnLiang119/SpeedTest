package com.johnliang119.speedtest.net

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/** 目前網路狀態（不需定位權限、不讀 SSID）。 */
object NetworkInfo {
    fun type(context: Context): String {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return "未知"
        val caps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) } ?: return "未連線"
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi‑Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "行動數據"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "乙太網路"
            else -> "其他"
        }
    }

    fun isConnected(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
        val caps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) } ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun isMetered(context: Context): Boolean =
        context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered ?: false
}
