# 任務清單：網速測試 App 初版（v1.0.0）

- [x] 實測 Cloudflare 端點（__down 上限、__up 大小、meta 需 Referer、Server-Timing 格式）
- [x] 建立 Gradle 專案（AGP 8.13.0、Kotlin 2.2.20、wrapper 8.14.3）與 release.keystore
- [x] 純計算模組 SpeedMath（中位數、抖動、Mbps、排除暖身期、Server-Timing 解析）
- [x] 測速引擎 SpeedTester（延遲／下載／上傳／負載延遲、停止、中文錯誤訊息）
- [x] 網路類型與計量判斷 NetInfo
- [x] 歷史紀錄 HistoryStore（最近 50 筆）
- [x] 自繪儀表 GaugeView
- [x] 主畫面（直向／橫向版面、遙控器焦點外框、設定、歷史、計量提醒）
- [x] App 內更新 UpdateManager（比照 AVD UpdateService）
- [x] Manifest：LAUNCHER＋LEANBACK_LAUNCHER、banner、uses-feature 非必要、FileProvider
- [x] JVM 單元測試（SemVer、附件挑選、中位數／抖動、Mbps 與暖身期）
- [x] 本機編譯 APK 並以真實網路跑一次測速引擎
- [x] release.yml 與 scripts/bump-version.sh
- [x] CLAUDE.md、README.md
- [x] 推送開發分支、雲端 workflow（PR 觸發）單元測試與編譯成功、簽章驗證通過
- [x] 開 PR、合併到 main、確認 v1.0.0 Release 含 SpeedTest_1.0.0.apk
- [x] 修正 Release 更新說明：release 工作需 pull-requests: read，且 gh api 失敗時不可採用其輸出

# v1.0.1：修正內容被狀態列／導覽列遮住
- [x] targetSdk 36 強制邊到邊顯示，標題與狀態列重疊、底部按鈕被導覽列遮住 → 在 content 加系統列內距
- [x] 進版至 v1.0.1

# v1.0.2：按鈕固定在底部、HTTP 429 處理
- [x] 直向／橫向版面：按鈕列固定在底部，上方內容獨立捲動（手機上按鈕被截一半）
- [x] 下載遇 HTTP 429：分塊減半（最小 1 MB）並退避 1～2 秒，只要有收到資料就照常計算
- [x] 429 錯誤訊息改為說明原因與建議（稍候再試、改用快速模式）
- [x] 進版至 v1.0.2

# v1.0.3：充電測試
- [x] 新增「充電測試」畫面：即時充電瓦數儀表、電流、電壓、最高值、10 秒平均、電量、溫度、充電來源
- [x] 電流單位自動判斷（µA／mA、正負號），不支援時顯示提示；沒有電池（電視）時顯示說明
- [x] 主畫面按鈕列加「充電測試」（四個一排）
- [x] ChargeMath 單元測試
- [x] 雲端編譯：Gradle 下載遇 Maven Central 429 時退避重試
- [x] 進版至 v1.0.3

# v1.0.4：網路訊號強度
- [x] SignalMath（無效值過濾、分級、頻段、/proc/net/wireless 解析）與單元測試
- [x] SignalReader（Wi‑Fi／行動網路／VPN，不新增權限）
- [x] 直向／橫向版面加訊號強度列，畫面可見時每秒更新
- [x] 歷史紀錄加訊號強度欄位（舊紀錄相容）
- [x] README 更新
- [x] 本機單元測試與編譯、lint 無錯誤
- [x] 進版至 v1.0.4
