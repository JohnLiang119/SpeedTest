package com.johnliang119.speedtest.update

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.LayoutInflater
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import com.johnliang119.speedtest.BuildConfig
import com.johnliang119.speedtest.R
import java.io.File

/**
 * App 內更新的整個使用者流程（比照 AVD）：
 * 檢查 → 對話框（版號＋更新說明）→ 下載（百分比、可取消）→ 允許安裝未知應用程式（必要時）→ 系統安裝畫面。
 * 下載完成後保留「重新開啟安裝」（小米 HyperOS 的安裝畫面可能被壓在後面）。
 */
class UpdateController(private val activity: AppCompatActivity) {
    private val main = Handler(Looper.getMainLooper())
    private var checking = false
    @Volatile private var cancelDownload = false
    /** 等待使用者在設定中允許安裝未知應用程式，回到 App 後接續安裝的 APK。 */
    private var pendingInstall: File? = null

    private val alive get() = !activity.isFinishing && !activity.isDestroyed

    /** [manual] 為 false 時（啟動檢查）完全靜默，只有新版才顯示對話框。 */
    fun check(manual: Boolean) {
        if (checking) return
        checking = true
        if (manual) Toast.makeText(activity, R.string.update_checking, Toast.LENGTH_SHORT).show()
        Thread {
            val r = UpdateChecker.check(BuildConfig.VERSION_NAME)
            main.post {
                checking = false
                if (!alive) return@post
                when (r) {
                    is UpdateChecker.Result.Available -> showAvailable(r)
                    is UpdateChecker.Result.UpToDate -> if (manual) {
                        AlertDialog.Builder(activity)
                            .setTitle(R.string.update_title)
                            .setMessage(activity.getString(R.string.update_latest, BuildConfig.VERSION_NAME))
                            .setPositiveButton(R.string.ok, null)
                            .show()
                    }
                    is UpdateChecker.Result.Failed -> if (manual) {
                        AlertDialog.Builder(activity)
                            .setTitle(R.string.update_check_failed)
                            .setMessage(r.reason)
                            .setPositiveButton(R.string.ok, null)
                            .show()
                    }
                }
            }
        }.start()
    }

    private fun showAvailable(r: UpdateChecker.Result.Available) {
        AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.update_available, r.version))
            .setMessage(activity.getString(R.string.update_current, BuildConfig.VERSION_NAME) + "\n\n" + r.notes)
            .setPositiveButton(R.string.update_now) { _, _ -> startDownload(r) }
            .setNegativeButton(R.string.later, null)
            .show()
    }

    private fun startDownload(r: UpdateChecker.Result.Available) {
        val view = LayoutInflater.from(activity).inflate(R.layout.dialog_progress, null)
        val bar = view.findViewById<ProgressBar>(R.id.progress)
        val text = view.findViewById<TextView>(R.id.progress_text)
        cancelDownload = false
        val dialog = AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.update_downloading, r.version))
            .setView(view)
            .setCancelable(false)
            .setNegativeButton(R.string.cancel) { _, _ -> cancelDownload = true }
            .show()
        val dest = File(File(activity.filesDir, "updates"), r.asset.name)
        Thread {
            try {
                UpdateChecker.download(r.asset.url, dest, { cancelDownload }) { pct, bytes ->
                    main.post {
                        if (pct >= 0) {
                            bar.isIndeterminate = false
                            bar.progress = pct
                            text.text = "$pct%"
                        } else {
                            bar.isIndeterminate = true
                            text.text = String.format("%.1f MB", bytes / 1e6)
                        }
                    }
                }
                main.post {
                    if (dialog.isShowing) dialog.dismiss()
                    if (alive) showReadyToInstall(r.version, dest)
                }
            } catch (_: UpdateChecker.CancelledException) {
                main.post { if (dialog.isShowing) dialog.dismiss() }
            } catch (e: Exception) {
                main.post {
                    if (dialog.isShowing) dialog.dismiss()
                    if (alive) showFailure(e.message ?: e.javaClass.simpleName)
                }
            }
        }.start()
    }

    /** 下載完成：「安裝」按了不關閉對話框，改名為「重新開啟安裝」可重複叫起安裝畫面。 */
    private fun showReadyToInstall(version: String, apk: File) {
        val dialog = AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.update_ready, version))
            .setMessage(R.string.update_ready_msg)
            .setPositiveButton(R.string.install, null)
            .setNegativeButton(R.string.close, null)
            .create()
        dialog.setOnShowListener {
            val btn = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            btn.setOnClickListener {
                install(apk)
                btn.setText(R.string.reinstall)
            }
            btn.requestFocus()
        }
        dialog.show()
    }

    private fun install(apk: File) {
        if (!apk.exists()) {
            showFailure(activity.getString(R.string.update_file_missing))
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !activity.packageManager.canRequestPackageInstalls()) {
            pendingInstall = apk
            AlertDialog.Builder(activity)
                .setTitle(R.string.update_permission_title)
                .setMessage(R.string.update_permission_msg)
                .setPositiveButton(R.string.go_settings) { _, _ -> openInstallPermissionSettings() }
                .setNegativeButton(R.string.cancel) { _, _ -> pendingInstall = null }
                .show()
            return
        }
        launchInstaller(apk)
    }

    private fun openInstallPermissionSettings() {
        val pkg = Uri.parse("package:" + activity.packageName)
        try {
            activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, pkg))
        } catch (_: ActivityNotFoundException) {
            // 電視常沒有這個頁面，退回安全性設定
            try {
                activity.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
            } catch (_: ActivityNotFoundException) {
                pendingInstall = null
                showFailure(activity.getString(R.string.update_no_settings))
            }
        }
    }

    /** 由 Activity.onResume 呼叫：從設定回來且已允許時接續安裝。 */
    fun onResume() {
        val apk = pendingInstall ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !activity.packageManager.canRequestPackageInstalls()) return
        pendingInstall = null
        launchInstaller(apk)
    }

    private fun launchInstaller(apk: File) {
        try {
            val uri = FileProvider.getUriForFile(activity, activity.packageName + ".fileprovider", apk)
            val intent = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            activity.startActivity(intent)
        } catch (e: Exception) {
            showFailure(activity.getString(R.string.update_install_failed, e.message ?: e.javaClass.simpleName))
        }
    }

    /** 完全失敗：提供用瀏覽器開啟發布頁；電視沒有瀏覽器時把網址顯示出來。 */
    private fun showFailure(reason: String) {
        if (!alive) return
        AlertDialog.Builder(activity)
            .setTitle(R.string.update_failed)
            .setMessage(reason)
            .setPositiveButton(R.string.open_browser) { _, _ -> openBrowser() }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    private fun openBrowser() {
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(UpdateChecker.LATEST_PAGE)))
        } catch (_: ActivityNotFoundException) {
            AlertDialog.Builder(activity)
                .setTitle(R.string.no_browser)
                .setMessage(activity.getString(R.string.no_browser_msg, UpdateChecker.LATEST_PAGE))
                .setPositiveButton(R.string.ok, null)
                .show()
        }
    }
}
