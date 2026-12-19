# 網速測試（SpeedTest）

以 Cloudflare 測速伺服器（speed.cloudflare.com）量測網路速度的 Android App，手機與 Android TV（含小米電視）共用同一個 APK。

## 功能
- **延遲**：暖身後連續 20 次，顯示中位數、抖動與失敗次數（已扣除 Cloudflare 伺服器處理時間）。
- **下載**：6 條並行連線、10 秒，排除前 2 秒慢啟動，儀表即時顯示最近 1 秒速度。
- **上傳**：4 條並行連線、10 秒，同樣排除前 2 秒。
- **負載下延遲**：下載進行中每 0.5 秒量一次延遲（bufferbloat 指標）。
- 顯示網路類型（Wi‑Fi／行動數據／乙太網路／VPN）、公網 IP、ISP、Cloudflare 機房與本次用量。
- 計量網路（行動數據、手機熱點）開始前提醒預估用量，可勾「不再提醒」；設定可選標準（10 秒）或快速（5 秒）。
- 測試中可隨時停止；歷史紀錄保存最近 50 筆，可清除。
- 支援遙控器操作，直向與橫向版面皆可完整顯示。

## 下載
最新版：<https://github.com/JohnLiang119/SpeedTest/releases/latest>（檔名 `SpeedTest_<版號>.apk`）

系統需求：Android 7.0（API 24）以上，32／64 位元皆可。

## App 內更新
App 啟動時會靜默查詢 GitHub 最新正式版，也可按「檢查更新」手動查詢。有新版時顯示更新說明，
按「更新」即在 App 內下載並叫起系統安裝畫面；第一次需要允許「安裝未知應用程式」。
若安裝畫面沒有出現（例如小米 HyperOS 被壓在後面），可按「重新開啟安裝」；下載失敗時可改用瀏覽器下載。

> 倉庫必須是公開的，App 才能不帶權杖查詢 releases/latest；私人倉庫期間查詢會得到 404，App 會靜默略過。

## 如何發版
編譯與發布全部在 GitHub Actions（`.github/workflows/release.yml`）：
1. 在開發分支修改並驗證（`./gradlew testDebugUnitTest assembleRelease`，或在 Actions 頁面手動 Run workflow 只編譯）。
2. 進版：`scripts/bump-version.sh 1.0.1`（改 versionName、versionCode +1），提交「chore: 版本進版至 v1.0.1」。
3. 開 PR，**PR 標題就是 Release 的更新說明**，合併到 main。
4. Actions 自動執行單元測試、編譯、驗證簽章，建立標籤 `v1.0.1` 與 Release，附上 `SpeedTest_1.0.1.apk`。

版號沒變（只改文件）時合併不會發布。APK 以倉庫內的 `app/release.keystore` 簽章，請勿更換，否則已安裝的使用者無法覆蓋更新。

## 開發
- Kotlin＋Android Views，只依賴 androidx core-ktx 與 appcompat；網路用 `HttpURLConnection`。
- 單元測試：`./gradlew testDebugUnitTest`
- 規範見 `CLAUDE.md`，計畫見 `proposal.md`，進度見 `tasks.md`。
