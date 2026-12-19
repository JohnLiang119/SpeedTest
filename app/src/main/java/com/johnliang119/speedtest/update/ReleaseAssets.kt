package com.johnliang119.speedtest.update

/**
 * GitHub Release 的版本比較與附件挑選 —— 純函式，供 JVM 單元測試釘住（比照 AVD releaseAssets.ts）。
 */
object ReleaseAssets {

    /** Release 附件（名稱與下載網址）。 */
    data class Asset(val name: String, val url: String)

    /** 去掉 tag 前面的非數字（如 v1.0.1 → 1.0.1）。 */
    fun versionFromTag(tag: String?): String = (tag ?: "").replace(Regex("^[^0-9]*"), "")

    /**
     * SemVer 逐段比數字：v1 > v2 回傳 1、相等 0、較舊 -1。
     * 非數字段視為 0（「1.0.0-beta」的「0-beta」取開頭數字）。
     */
    fun compareSemVer(v1: String, v2: String): Int {
        fun parse(v: String) = versionFromTag(v).split('.').map { part ->
            Regex("^\\d+").find(part)?.value?.toLongOrNull() ?: 0L
        }
        val a = parse(v1)
        val b = parse(v2)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0L }
            val y = b.getOrElse(i) { 0L }
            if (x != y) return if (x > y) 1 else -1
        }
        return 0
    }

    /** 只挑 `SpeedTest_` 開頭、`.apk` 結尾（不分大小寫）且有 http 網址的附件。 */
    fun pickApk(assets: List<Asset>): Asset? = assets.firstOrNull {
        val n = it.name.lowercase()
        n.startsWith("speedtest_") && n.endsWith(".apk") && it.url.startsWith("http")
    }
}
