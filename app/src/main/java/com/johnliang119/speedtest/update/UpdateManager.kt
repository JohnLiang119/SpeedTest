package com.johnliang119.speedtest.update

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity

import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import com.johnliang119.speedtest.BuildConfig
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * App 內版本更新（比照 AVD 的 UpdateService）：
 * 查 GitHub releases/latest → 有新版就顯示版號與更新說明 → 下載 SpeedTest_*.apk 到私有目錄
 * → FileProvider 叫起系統安裝。查詢時的逾時／離線／403 限流一律靜默。
 */
class UpdateManager(private val activity: Activity) {

    companion object {
        const val REPO = "JohnLiang119/SpeedTest"
        const val API_URL = "https://api.github.com/repos/$REPO/releases/latest"
        const val RELEASES_URL = "https://github.com/$REPO/releases/latest"
        private const val USER_AGENT = "SpeedTest-App"
    }

    data class ReleaseInfo(val version: String, val notes: String, val asset: ReleaseAssets.Asset)

    private val main = Handler(Looper.getMainLooper())
    @Volatile private var downloadCancelled = false
    @Volatile private var downloadConn: HttpURLConnection? = null
    private var checking = false

    /** 已下載、等待安裝權限的 APK；回到 App（onResume）時接續安裝。 */
    private var pendingInstall: File? = null
    private var doneDialog: AlertDialog? = null

    /**
     * 檢查更新。[manual]＝true 時（按「檢查更新」）已是最新版或查不到也會告知；
     * 啟動時的靜默檢查則只在有新版時打擾使用者。
     */
    fun check(manual: Boolean) {
        if (checking) return
        checking = true
        Thread {
            val result = runCatching { fetchLatest() }
            main.post {
                checking = false
                if (activity.isFinishing) return@post
                val info = result.getOrNull()
                when {
                    info != null && ReleaseAssets.compareSemVer(info.version, BuildConfig.VERSION_NAME) > 0 ->
                        showUpdateDialog(info)
                    !manual -> Unit
                    result.isSuccess ->
                        message("檢查更新", "已是最新版 v${BuildConfig.VERSION_NAME}")
                    else ->
                        message("檢查更新", "無法檢查更新（${result.exceptionOrNull()?.message ?: "網路錯誤"}）。\n目前版本 v${BuildConfig.VERSION_NAME}")
                }
            }
        }.apply { isDaemon = true }.start()
    }

    /** 回傳最新版資訊；最新版沒有可用 APK 時回傳 null（視為無更新）。 */
    private fun fetchLatest(): ReleaseInfo? {
        val conn = URL(API_URL).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 6000
            conn.readTimeout = 8000
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.setRequestProperty("User-Agent", USER_AGENT)
            val code = conn.responseCode
            if (code == 403 || code == 429) throw IOException("GitHub 暫時限制查詢次數，請稍後再試")
            if (code == 404) throw IOException("尚無正式發布版")
            if (code != 200) throw IOException("HTTP $code")
            val o = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val version = ReleaseAssets.versionFromTag(o.optString("tag_name"))
            if (version.isEmpty()) return null
            val arr = o.optJSONArray("assets")
            val assets = (0 until (arr?.length() ?: 0)).mapNotNull { i ->
                arr!!.optJSONObject(i)?.let {
                    ReleaseAssets.Asset(it.optString("name"), it.optString("browser_download_url"))
                }
            }
            val apk = ReleaseAssets.pickApk(assets) ?: return null
            val notes = o.optString("body").ifBlank { "（無更新說明）" }
            return ReleaseInfo(version, notes, apk)
        } finally {
            conn.disconnect()
        }
    }

    private fun showUpdateDialog(info: ReleaseInfo) {
        MaterialAlertDialogBuilder(activity)
            .setTitle("發現新版 v${info.version}")
            .setMessage("目前版本 v${BuildConfig.VERSION_NAME}\n\n更新說明：\n${info.notes}")
            .setPositiveButton("更新") { _, _ -> startDownload(info) }
            .setNegativeButton("稍後", null)
            .show()
    }

    // ---- 下載 ----

    private fun startDownload(info: ReleaseInfo) {
        val dp = activity.resources.displayMetrics.density
        val bar = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            isIndeterminate = true
        }
        val label = TextView(activity).apply {
            text = "準備下載…"
            gravity = Gravity.CENTER
            setPadding(0, (8 * dp).toInt(), 0, 0)
        }
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val p = (24 * dp).toInt()
            setPadding(p, p / 2, p, 0)
            addView(bar)
            addView(label)
        }
        downloadCancelled = false
        val dialog = MaterialAlertDialogBuilder(activity)
            .setTitle("下載 v${info.version}")
            .setView(box)
            .setCancelable(false)
            .setNegativeButton("取消") { _, _ ->
                downloadCancelled = true
                downloadConn?.disconnect()
            }
            .show()

        Thread {
            val result = runCatching { download(info) { done, total ->
                main.post {
                    if (total > 0) {
                        val pct = (done * 100 / total).toInt()
                        bar.isIndeterminate = false
                        bar.progress = pct
                        label.text = "$pct%（${mb(done)} / ${mb(total)} MB）"
                    } else {
                        label.text = "${mb(done)} MB"
                    }
                }
            } }
            main.post {
                if (dialog.isShowing) runCatching { dialog.dismiss() }
                if (activity.isFinishing || downloadCancelled) return@post
                result.onSuccess { file -> onDownloaded(info, file) }
                    .onFailure { e -> showFailure("下載失敗：${e.message ?: e.javaClass.simpleName}") }
            }
        }.apply { isDaemon = true }.start()
    }

    private fun mb(bytes: Long) = String.format("%.1f", bytes / 1e6)

    private fun download(info: ReleaseInfo, progress: (Long, Long) -> Unit): File {
        val dir = File(activity.filesDir, "updates").apply { mkdirs() }
        // 清掉舊的安裝檔，避免私有空間累積
        dir.listFiles()?.forEach { it.delete() }
        val target = File(dir, info.asset.name)
        val part = File(dir, info.asset.name + ".part")
        var url = URL(info.asset.url)
        // GitHub 附件會轉址到另一個網域，手動跟隨以防跨網域轉址未自動處理
        var conn: HttpURLConnection
        var redirects = 0
        while (true) {
            conn = url.openConnection() as HttpURLConnection
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 10_000
            conn.readTimeout = 20_000
            conn.setRequestProperty("User-Agent", USER_AGENT)
            downloadConn = conn
            val code = conn.responseCode
            if (code in 300..399 && redirects < 5) {
                val loc = conn.getHeaderField("Location") ?: throw IOException("轉址缺少 Location")
                url = URL(url, loc)
                conn.disconnect()
                redirects++
                continue
            }
            if (code != 200) throw IOException("HTTP $code")
            break
        }
        try {
            val total = conn.contentLengthLong
            var done = 0L
            var lastReport = 0L
            conn.inputStream.use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        if (downloadCancelled) throw IOException("已取消")
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        val now = System.currentTimeMillis()
                        if (now - lastReport > 150) {
                            lastReport = now
                            progress(done, total)
                        }
                    }
                }
            }
            if (total > 0 && done != total) throw IOException("檔案不完整（$done / $total）")
            progress(done, if (total > 0) total else done)
            if (!part.renameTo(target)) throw IOException("無法儲存安裝檔")
            return target
        } finally {
            conn.disconnect()
            downloadConn = null
        }
    }

    // ---- 安裝 ----

    private fun onDownloaded(info: ReleaseInfo, file: File) {
        // 小米 HyperOS 的安裝畫面可能被壓在後面，提供「重新開啟安裝」而不必重新下載
        doneDialog?.dismiss()
        val d = MaterialAlertDialogBuilder(activity)
            .setTitle("v${info.version} 下載完成")
            .setMessage("若系統安裝畫面沒有出現（或被壓在後面），請按「重新開啟安裝」。")
            .setPositiveButton("重新開啟安裝", null)
            .setNegativeButton("關閉", null)
            .create()
        d.setOnShowListener {
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { install(file) }
        }
        doneDialog = d
        d.show()
        install(file)
    }

    private fun canInstall(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || activity.packageManager.canRequestPackageInstalls()

    private fun install(file: File) {
        if (!file.exists()) {
            showFailure("找不到已下載的安裝檔，請重新檢查更新。")
            return
        }
        if (!canInstall()) {
            pendingInstall = file
            MaterialAlertDialogBuilder(activity)
                .setTitle("需要安裝權限")
                .setMessage("請在接下來的設定頁允許「網速測試」安裝不明來源的應用程式，返回後會自動繼續安裝。")
                .setPositiveButton("前往設定") { _, _ -> openInstallPermissionSettings() }
                .setNegativeButton("取消") { _, _ -> pendingInstall = null }
                .show()
            return
        }
        pendingInstall = null
        try {
            val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            activity.startActivity(intent)
        } catch (e: Exception) {
            showFailure("無法開啟系統安裝程式：${e.message ?: e.javaClass.simpleName}")
        }
    }

    private fun openInstallPermissionSettings() {
        val pkgUri = Uri.parse("package:${activity.packageName}")
        try {
            activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, pkgUri))
            return
        } catch (_: ActivityNotFoundException) {
            // 電視上常見沒有這個設定頁
        } catch (_: SecurityException) {
        }
        try {
            activity.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
        } catch (_: Exception) {
            pendingInstall = null
            showFailure("找不到「安裝不明應用程式」的設定頁，請到系統設定手動允許本 App 安裝應用程式。")
        }
    }

    /** 由 Activity.onResume 呼叫：從設定頁返回後接續安裝。 */
    fun onResume() {
        val f = pendingInstall ?: return
        if (canInstall()) install(f)
    }

    // ---- 失敗與備援 ----

    private fun showFailure(msg: String) {
        if (activity.isFinishing) return
        MaterialAlertDialogBuilder(activity)
            .setTitle("更新失敗")
            .setMessage("$msg\n\n也可以用瀏覽器到發布頁手動下載。")
            .setPositiveButton("開啟瀏覽器") { _, _ -> openBrowser() }
            .setNegativeButton("關閉", null)
            .show()
    }

    private fun openBrowser() {
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(RELEASES_URL)))
        } catch (_: ActivityNotFoundException) {
            // 電視上常沒有瀏覽器：把網址顯示出來讓使用者用其他裝置下載
            val tv = TextView(activity).apply {
                text = RELEASES_URL
                setTextIsSelectable(true)
                textSize = 18f
                val p = (24 * activity.resources.displayMetrics.density).toInt()
                setPadding(p, p / 2, p, 0)
            }
            MaterialAlertDialogBuilder(activity)
                .setTitle("找不到瀏覽器")
                .setMessage("請用手機或電腦開啟以下網址下載最新版：")
                .setView(tv)
                .setPositiveButton("確定", null)
                .show()
        }
    }

    private fun message(title: String, msg: String) {
        MaterialAlertDialogBuilder(activity)
            .setTitle(title)
            .setMessage(msg)
            .setPositiveButton("確定", null)
            .show()
    }
}
