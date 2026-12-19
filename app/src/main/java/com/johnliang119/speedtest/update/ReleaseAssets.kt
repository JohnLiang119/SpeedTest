package com.johnliang119.speedtest.update

/** Release 附件（名稱與 browser_download_url）。 */
data class Asset(val name: String, val url: String)

/**
 * 從 GitHub Release 的附件中挑出本 App 的安裝檔：名稱以 `SpeedTest_` 開頭、`.apk` 結尾
 * （皆不分大小寫），且下載網址為 http(s)。沒有符合者回傳 null —— 寧可不更新也不能下載錯檔。
 */
object ReleaseAssets {
    fun pickApk(assets: List<Asset>): Asset? = assets.firstOrNull { a ->
        val n = a.name.lowercase()
        n.startsWith("speedtest_") && n.endsWith(".apk") && a.url.startsWith("http")
    }
}
