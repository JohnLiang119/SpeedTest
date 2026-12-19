# 網速測試（SpeedTest）開發規範

## 核心規則
1. 全面使用**繁體中文**：程式註解、UI 文字、文件、commit 訊息、PR 標題。
2. 每個任務先在 `proposal.md` 寫提案與計畫，執行時把步驟記到 `tasks.md`，完成就標 `[x]`。
3. 技術限制：原生 Kotlin＋Android Views；除 androidx core／appcompat／material 外不加第三方套件；網路一律用 `HttpURLConnection`。
4. 必須能裝在小米電視（Android 9／API 28、只有 armeabi-v7a、1920x1080）：minSdk 24、不做 ABI split、不帶 `.so`；所有按鈕要能用遙控器方向鍵操作，取得焦點時有明顯外框。
5. 權限只用 INTERNET、ACCESS_NETWORK_STATE、REQUEST_INSTALL_PACKAGES。不要定位權限、不讀 SSID。

## 檔案編碼
- `.kt`、`.kts`、`.java`、`.xml`、`.json`、`.yml`、`.sh`、`.properties`：UTF-8 **無** BOM（BOM 會讓 javac／kotlinc／aapt／bash 失敗）。
- `.md`：UTF-8 無 BOM。
- git commit 訊息檔：UTF-8 無 BOM（否則 BOM 會混進 commit 標題）。

## 版號
- 版號只放在 `app/build.gradle.kts`（`versionName`、`versionCode`）。
- 進版一律用 `scripts/bump-version.sh <新版號>`（versionName 改為新版號、versionCode 自動 +1）。

## 簽章
- `app/release.keystore`（別名 `speedtest`，密碼寫在 `app/build.gradle.kts`），debug 與 release 都用它簽。
- 憑證 SHA-256：`1940b9d39cc9d25f0cd7c5398cc3205ccd5ed4d713c6e64e7a4b204b6218c1b3`。
  `release.yml` 會驗證，不同就失敗。**絕不可更換 keystore**，否則已安裝的使用者無法覆蓋更新。

## 雲端工作階段的發布規則（比照 AVD，持續有效）

在 Claude 雲端工作階段修改本 App 後，**不必詢問**，依序：
1. 驗證：本機可編譯時執行 `./gradlew testDebugUnitTest assembleRelease`；並確認雲端 `release.yml` 只編譯的執行成功
   （開 PR 會自動觸發；或以開發分支手動觸發 `workflow_dispatch`），單元測試與 APK 編譯皆通過。
2. App 有變更時進版：`scripts/bump-version.sh <版號 patch+1>`，提交訊息 `chore: 版本進版至 v<版號>`。
   只改文件或規格時**不進版**。
3. 推送開發分支，開 PR（標題即 Release 更新說明），以 GitHub API 直接合併到 main。
4. 合併後雲端自動建立標籤 `v<版號>` 與 Release；確認 Release 含 `SpeedTest_<版號>.apk` 後回報版本與連結。
5. 任一驗證或雲端編譯失敗：**不得合併**，如實回報。
