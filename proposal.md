# 提案：網速測試 App 初版（v1.0.0）

## 目標
做一個可同時在手機與 Android TV（小米電視 Android 9、armeabi-v7a）使用的網速測試 App，
原始碼與 Releases 放在同一個公開倉庫，編譯全部在 GitHub Actions，App 內可自動更新（比照 AVD）。

## 技術選擇
- 原生 Kotlin＋Android Views，套件只用 androidx core／appcompat／material。
- 網路用 `HttpURLConnection`：每條並行串流是獨立的 HTTP/1.1 TCP 連線。
- 測速伺服器：Cloudflare（免金鑰）。
- AGP 8.13.0、Gradle 8.14.3、Kotlin 2.2.20、compileSdk／targetSdk 36、minSdk 24、JDK 21（CI）。

## 端點實測（2026-12-19，雲端機器 curl）
| 端點 | 結果 | 決定 |
|---|---|---|
| `__down?bytes=N` | N ≤ 99,999,999 回 200；≥ 100,000,000 回 403 | 下載分塊 25 MB |
| `__up`（POST） | 1／10／30／60 MB 皆回 200 | 上傳分塊 8 MB |
| `meta` | 不帶 Referer 回 `{}`；帶 `Referer: https://speed.cloudflare.com/` 才有 IP、ISP、機房 | 帶 Referer；失敗退回 `/cdn-cgi/trace`（只有 IP 與機房） |
| `Server-Timing` | 已無 `cfRequestDuration`，改為 `cfSpeedEdge;dur=` 與 `cfSpeedWorker;dur=`；後者偶爾達數百 ms 且確實拉長回應時間 | 優先扣 `cfRequestDuration`，沒有就扣 `cfSpeedWorker` |

## 測速流程
1. 連線資訊：meta → 公網 IP、ISP、Cloudflare 機房。
2. 延遲：keep-alive 暖身 1 次，再 20 次 `__down?bytes=0`，扣伺服器處理時間；中位數、抖動（相鄰差絕對值平均）、失敗次數。
3. 下載：6 條並行、10 秒（快速模式 5 秒），每 200ms 取樣，前 2 秒不計，畫面顯示最近 1 秒速度。
4. 負載延遲：下載期間每 500ms 量一次（暖身期後的樣本），取中位數。
5. 上傳：4 條並行，固定長度串流送預先產生的隨機資料，同樣排除前 2 秒。
6. 計量網路（`isActiveNetworkMetered`）開始前確認並寫出預估用量，可勾「不再提醒」。
7. 歷史紀錄：SharedPreferences 保存最近 50 筆，可清除。

## 版本更新
啟動時靜默檢查＋「檢查更新」按鈕；查 `releases/latest`，挑 `SpeedTest_*.apk`，
下載到私有目錄（百分比進度、可取消）→ FileProvider 叫起安裝；缺安裝權限時先開
`ACTION_MANAGE_UNKNOWN_APP_SOURCES`（找不到退回 `ACTION_SECURITY_SETTINGS`），回來後接續安裝；
提供「重新開啟安裝」；失敗時開瀏覽器，沒有瀏覽器就顯示網址。

## 雲端編譯發布
`.github/workflows/release.yml`：push 到 main → 版號檢查 → 單元測試＋assembleRelease →
改名 `SpeedTest_<版號>.apk` → 驗證憑證 SHA-256 → 建立標籤與 Release（標題「v<版號> 官方發布」、說明取 PR 標題）。
手動觸發只編譯並存 7 天產物。

# 提案：顯示網路訊號強度（v1.0.4）

## 目標
使用者要求「增加網路的 dB 數，就是強度」：主畫面即時顯示訊號強度（dBm）與等級，每秒更新，並存入歷史紀錄。

## 限制與做法
不新增任何權限（沿用 ACCESS_NETWORK_STATE）。

| 連線 | Android 10 以上 | Android 9 以下（含小米電視） |
|---|---|---|
| Wi‑Fi | `NetworkCapabilities` 的 `WifiInfo`（RSSI、頻段、連線速率） | 嘗試讀 `/proc/net/wireless`（只有 RSSI，視核心而定） |
| 行動網路 | `TelephonyManager.getSignalStrength()`（免權限） | 顯示「—」 |
| 乙太網路 | 顯示「—」 | 顯示「—」 |

`WifiManager` 需要 `ACCESS_WIFI_STATE`（一般權限，不跳授權），但不在 CLAUDE.md 允許清單內，故不採用。
