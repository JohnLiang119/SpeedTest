package com.johnliang119.speedtest.update

import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

/**
 * 查詢 GitHub 最新正式版（與 AVD 的 UpdateService 同一模式）。
 * 倉庫為私人時 API 回 404 —— 啟動時的靜默檢查一律不打擾使用者。
 */
object UpdateChecker {
    const val LATEST_PAGE = "https://github.com/JohnLiang119/SpeedTest/releases/latest"
    private const val LATEST_API = "https://api.github.com/repos/JohnLiang119/SpeedTest/releases/latest"

    sealed class Result {
        data class Available(val version: String, val notes: String, val asset: Asset) : Result()
        data class UpToDate(val latest: String) : Result()
        data class Failed(val reason: String) : Result()
    }

    /** 在背景執行緒呼叫。 */
    fun check(currentVersion: String): Result {
        val c = URL(LATEST_API).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8000
            c.readTimeout = 8000
            c.setRequestProperty("Accept", "application/vnd.github+json")
            c.setRequestProperty("User-Agent", "SpeedTest-App")
            val code = c.responseCode
            when (code) {
                in 200..299 -> {}
                403, 429 -> return Result.Failed("GitHub 暫時拒絕查詢（HTTP $code，可能是查詢次數超過限制，請稍後再試）")
                404 -> return Result.Failed("找不到發布版本（HTTP 404）")
                else -> return Result.Failed("GitHub 回應錯誤（HTTP $code）")
            }
            val j = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            val latest = SemVer.fromTag(j.optString("tag_name"))
            if (latest.isEmpty()) return Result.Failed("無法辨識最新版的版號")
            if (SemVer.compare(latest, currentVersion) <= 0) return Result.UpToDate(latest)
            val arr = j.optJSONArray("assets")
            val assets = (0 until (arr?.length() ?: 0)).mapNotNull { i ->
                arr?.optJSONObject(i)?.let { Asset(it.optString("name"), it.optString("browser_download_url")) }
            }
            val apk = ReleaseAssets.pickApk(assets) ?: return Result.Failed("新版 v$latest 沒有可安裝的 APK")
            val notes = j.optString("body").trim().ifEmpty { "暫無更新說明。" }
            return Result.Available(latest, notes, apk)
        } catch (e: UnknownHostException) {
            return Result.Failed("無法連線到 GitHub，請確認網路")
        } catch (e: SocketTimeoutException) {
            return Result.Failed("連線 GitHub 逾時")
        } catch (e: Exception) {
            return Result.Failed("檢查更新失敗：${e.message ?: e.javaClass.simpleName}")
        } finally {
            c.disconnect()
        }
    }

    /**
     * 下載 APK 到 [dest]（先寫暫存檔，完成才改名）。[onProgress] 參數為百分比（總長未知時為 -1）、已下載位元組。
     * [isCancelled] 為真時中止並拋 [CancelledException]。
     */
    fun download(url: String, dest: File, isCancelled: () -> Boolean, onProgress: (Int, Long) -> Unit) {
        dest.parentFile?.mkdirs()
        val tmp = File(dest.parentFile, dest.name + ".part")
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10000
            c.readTimeout = 20000
            c.instanceFollowRedirects = true
            c.setRequestProperty("User-Agent", "SpeedTest-App")
            val code = c.responseCode
            if (code !in 200..299) throw IOException("下載失敗（HTTP $code）")
            val total = c.contentLengthLong
            var done = 0L
            var lastPct = -2
            c.inputStream.use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        if (isCancelled()) throw CancelledException()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        val pct = if (total > 0) (done * 100 / total).toInt() else -1
                        if (pct != lastPct) { lastPct = pct; onProgress(pct, done) }
                    }
                }
            }
            if (total > 0 && done != total) throw IOException("下載不完整（$done / $total 位元組）")
            dest.delete()
            if (!tmp.renameTo(dest)) throw IOException("無法儲存安裝檔")
        } catch (e: Throwable) {
            tmp.delete()
            throw e
        } finally {
            c.disconnect()
        }
    }

    class CancelledException : IOException("已取消")
}
