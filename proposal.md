# 提案：網速測試 App 初版（v1.0.0）

## 目標
做一個測網速的 Android App，手機與小米電視（Android 9 / API 28、armeabi-v7a、1920x1080）共用同一個 APK；
有 App 內版本更新；原始碼放在 GitHub，編譯與發布全部在雲端（GitHub Actions），流程比照 AVD。

## 技術選擇
- 原生 Kotlin＋Android Views；只用 androidx core-ktx 與 appcompat，不加其他第三方套件。
- 網路用 `HttpURLConnection`（HTTP/1.1），每條並行串流是獨立的 TCP 連線。
- applicationId `com.johnliang119.speedtest`、App 名稱「網速測試」、minSdk 24、compileSdk／targetSdk 36
  （AGP 8.13.2 支援的最新穩定 API）、Kotlin 2.2.21、Gradle 8.14.3。
- 不做 ABI split、不帶 .so，所以 32 位元的電視也能裝。

## 測速端點（speed.cloudflare.com，實測於台灣行動網路、TPE 機房）
| 用途 | 端點 | 備註 |
|---|---|---|
| 連線資訊 | `GET /meta` | 必須帶 `Referer: https://speed.cloudflare.com/`，否則回 `{}`；`colo` 是物件 |
| 備援資訊 | `GET /cdn-cgi/trace` | 純文字 key=value（ip、colo、loc） |
| 延遲 | `GET /__down?bytes=0` | Server-Timing：`cfSpeedEdge;dur`、`cfSpeedWorker;dur`、`cfL4;desc="?...rtt=微秒"` |
| 下載 | `GET /__down?bytes=25000000` | 25MB／50MB 回 200，100MB 以上 403 |
| 上傳 | `POST /__up` | `application/octet-stream`，2MB 分塊、固定長度串流 |

## 測速方法
1. **延遲**：keep-alive 暖身一次，再連續 20 次 `__down?bytes=0`。單次延遲 = 熱連線 TTFB −
   (cfSpeedEdge + cfSpeedWorker 的 dur)；缺欄位用原始 TTFB；扣完至少 1ms。結果為中位數、抖動
   （相鄰樣本差絕對值平均）與失敗次數。
2. **下載**：6 條並行、10 秒（快速模式 5 秒），每條反覆抓 25MB 到時間到就中斷；每 200ms 取樣累計位元組；
   前 2 秒不計入最終結果；畫面即時顯示最近 1 秒速度。
3. **負載下延遲**：下載進行中每 500ms 量一次延遲，取中位數。
4. **上傳**：4 條並行、同樣時間與暖身規則，`setFixedLengthStreamingMode` 送預先產生的隨機資料，計算已寫出的位元組。
5. 速度單位 Mbps（位元 / 1e6 / 秒）；顯示本次總用量（MB = 位元組 / 1e6）。

## 介面
- 主畫面：自繪 `GaugeView`（對數刻度 0–1000 Mbps、目前階段）、資訊列（網路類型、公網 IP、ISP、機房）、
  結果卡片（下載、上傳、用量、延遲、抖動、負載下延遲）、按鈕「開始／停止」「歷史紀錄」「檢查更新」「設定」、目前版本。
- 直向：儀表在上、其餘在下（可捲動）；橫向（電視）：左儀表、右資訊與按鈕。
- 遙控器：所有按鈕可聚焦，焦點有黃色粗外框；啟動時焦點在「開始測試」。
- 網路類型用 `ConnectivityManager`（不需定位權限、不讀 SSID）。
- 計量網路（`isActiveNetworkMetered`）開始前確認框顯示預估用量（依上一次結果估，沒有就假設 100／50 Mbps），可勾「不再提醒」；
  設定可選「標準（10 秒）／快速（5 秒）」，並可恢復提醒。
- 測試中可隨時停止；所有錯誤轉成中文訊息顯示在狀態列，不閃退。測試狀態存在 `TestSession`，旋轉螢幕不中斷。
- 歷史紀錄：SharedPreferences 保存最近 50 筆，可清除。

## App 內更新（比照 AVD 的 UpdateService）
- 啟動時靜默檢查＋「檢查更新」按鈕。GET `https://api.github.com/repos/JohnLiang119/SpeedTest/releases/latest`
  （`Accept: application/vnd.github+json`、`User-Agent: SpeedTest-App`），SemVer 逐段比數字，挑 `SpeedTest_*.apk`。
- 逾時／離線／403／404 在啟動檢查時一律靜默；手動檢查顯示簡短中文原因，已最新時顯示「已是最新版 vX」。
- 有新版 → 對話框（版號、更新說明）→ 下載到 `filesDir/updates/`（百分比、可取消）→
  `canRequestPackageInstalls()` 為 false 時開 `ACTION_MANAGE_UNKNOWN_APP_SOURCES`（找不到退回 `ACTION_SECURITY_SETTINGS`），
  回到 App 後接續安裝 → FileProvider＋`ACTION_VIEW` 叫起系統安裝。完成後保留「重新開啟安裝」。
- 完全失敗時可用瀏覽器開 releases/latest；沒有瀏覽器（電視）時把網址顯示出來。
- 權限只有 INTERNET、ACCESS_NETWORK_STATE、REQUEST_INSTALL_PACKAGES。

## 雲端編譯與發布（比照 AVD 的 release.yml）
- push 到 main → 版號檢查（`scripts/bump-version.sh --check`，以 `gh api repos/$REPO/git/ref/tags/v$VER`
  判斷，只有 404 算未發布）→ `./gradlew testDebugUnitTest assembleRelease` → 改名 `SpeedTest_<版號>.apk` →
  apksigner 驗證憑證 SHA-256 → 建立標籤 `v<版號>` 與 Release（標題「v<版號> 官方發布」、更新說明取合併 PR 標題、--latest）。
- workflow_dispatch 只編譯，APK 存成產物 7 天。
- 簽章：`app/release.keystore`（RSA 2048、10000 天、別名 speedtest），debug 與 release 共用。

## 單元測試（JVM）
SemVer 比較、附件挑選、Server-Timing 解析（以實測 header 為測資）、trace 解析、中位數／抖動、
位元組→Mbps、排除暖身期、即時一秒窗口。

## 風險與限制
- 開發環境的網路擋 speed.cloudflare.com，實際測速無法在雲端驗證，需在真機確認。
- 倉庫在使用者改為 Public 之前，App 查更新會得到 404（靜默處理）。
