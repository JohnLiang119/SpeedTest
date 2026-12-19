# 任務清單：網速測試 App 初版（v1.0.0）

- [x] 1. 建立私人倉庫 JohnLiang119/SpeedTest，接上工作階段
- [x] 2. 撰寫 proposal.md 與 tasks.md、CLAUDE.md
- [x] 3. Gradle 專案骨架（Kotlin DSL、AGP 8.13.2、Gradle 8.14.3 wrapper、compileSdk 36、minSdk 24）
- [x] 4. 產生 app/release.keystore（RSA 2048、10000 天、別名 speedtest），記下憑證 SHA-256
- [x] 5. 純邏輯：SpeedMath（中位數、抖動、Mbps、暖身排除、即時窗口）、ServerTiming、Trace、SemVer、ReleaseAssets
- [x] 6. JVM 單元測試（17 項）
- [x] 7. CloudflareClient（meta／trace、延遲量測）、SpeedTestEngine（延遲、下載＋負載延遲、上傳、停止、中文錯誤）
- [x] 8. NetworkInfo（網路類型、計量網路）、Settings、HistoryStore（50 筆）
- [x] 9. GaugeView 自繪儀表；主畫面直向／橫向版面；歷史紀錄畫面；遙控器焦點樣式
- [x] 10. App 內更新：UpdateChecker、UpdateController（下載進度、安裝權限、重新開啟安裝、瀏覽器備援）
- [x] 11. AndroidManifest（LAUNCHER＋LEANBACK_LAUNCHER、banner、uses-feature 非必要、FileProvider）、圖示與 banner
- [x] 12. scripts/bump-version.sh（含 --check、--print）
- [x] 13. .github/workflows/release.yml
- [x] 14. README.md
- [x] 15. 本機單元測試與 assembleRelease 通過；模擬器（API 28、1920x1080）啟動檢查畫面
- [ ] 16. 推送開發分支，手動觸發 workflow 編譯通過
- [ ] 17. 開 PR、合併到 main，確認 v1.0.0 Release 含 SpeedTest_1.0.0.apk
