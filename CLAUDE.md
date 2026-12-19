# 網速測試（SpeedTest）開發規範

## 核心規則
1. 所有任務必須先在 `proposal.md` 進行提案與詳細計畫，禁止產生 implementation_plan.md。
2. 開始執行任務時，需拆解步驟並記錄到 `tasks.md`；任務狀態隨時同步（完成時務必標記為 [x]）。
3. 語言全面使用繁體中文（程式註解、UI 字串、文件、commit 訊息、PR 標題）。
4. 技術限制：原生 Kotlin＋Android Views；除 androidx core／appcompat（必要時 material）外不加第三方套件；
   網路一律用 `HttpURLConnection`。不可加入 .so 或做 ABI split —— 必須能裝在小米電視
   （Android 9 / API 28、只有 armeabi-v7a）。minSdk 維持 24。
5. 手機與電視共用一個 APK：所有可操作元件都要能用遙控器方向鍵操作，取得焦點時有明顯外框或底色；
   直向（手機）與橫向（電視）版面都要完整顯示。
6. 檔案編碼規範：
   - `.kt`、`.kts`、`.java`、`.xml`、`.json`、`.yml`、`.sh`：UTF-8 **無** BOM
     （javac／kotlinc、JSON 解析器與 shebang 都會被 BOM 弄壞）。
   - 一般 `.md` 文件：UTF-8 with BOM（與 AVD 相同）。
   - git commit 訊息檔：UTF-8 **無** BOM —— 否則 BOM 會混進 commit 標題。
7. 版號只放在 `app/build.gradle.kts`（versionName／versionCode），以 `scripts/bump-version.sh` 修改。
8. 簽章：`app/release.keystore`（別名 speedtest，密碼寫在 `app/build.gradle.kts`），debug 與 release 都用它簽。
   **不可更換**，否則已安裝的使用者無法覆蓋更新。憑證 SHA-256：
   `2435ad99f60a2d41c376be6a9584ec7ea835b71a2f47fb19a61b83ce5fda4db5`（`release.yml` 會驗證）。

## 驗證指令
- 單元測試＋編譯：`./gradlew testDebugUnitTest assembleRelease`
- 本機沒有 Android SDK 時，以開發分支手動觸發 `.github/workflows/release.yml`（`workflow_dispatch`，只編譯）。

## 雲端工作階段的發布規則（比照 AVD，持續有效）

在 Claude 雲端工作階段修改本 App 後，**不必詢問**，依序：
1. 驗證：`./gradlew testDebugUnitTest assembleRelease`（本機可行時）；並以開發分支手動觸發 `release.yml`
   （`workflow_dispatch`，只編譯）確認單元測試與 APK 編譯成功。
2. App 有變更時進版：`scripts/bump-version.sh <版號 patch+1>`，提交訊息 `chore: 版本進版至 v<版號>`。
   只改文件或規格時**不進版**。
3. 推送開發分支，開 PR（標題即 Release 更新說明），以 GitHub API 直接合併到 main。
4. 合併後雲端自動建立標籤 `v<版號>` 與 Release；確認 Release 含 `SpeedTest_<版號>.apk` 後回報版本與連結。
5. 任一驗證或雲端編譯失敗：**不得合併**，如實回報。
