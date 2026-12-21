# 多帳號切換（Multi-Account Switcher）

> App 顯示名稱：`多帳號切換`（英文：`Multi-Account Switcher`）
> `applicationId`：`com.yang.multiaccountswitcher`
> GitHub：`https://github.com/truedano/multi-account-switcher`
> 用途：在同一支 Android 手機上同時保持多個網頁版帳號登入，透過 AndroidX WebKit Multi-Profile 隔離 Cookie、`localStorage`、`IndexedDB` 與快取，快速切換不需反覆登入登出。

---

## 功能摘要

- **動態多帳號槽位**：首次啟動預設建立 10 個帳號（「帳號 1」～「帳號 10」），可透過右下角 **`＋` 按鈕**自由新增，無硬性 10 個上限。
- **真正隔離（非共用 Cookie）**：每個帳號對應獨立的 AndroidX WebKit `Profile`（由穩定 `accountId` 映射，改名不影響 Profile）。裝置不支援 `WebViewFeature.MULTI_PROFILE` 時顯示明確錯誤畫面，**不會**降級為共用 Cookie 模式。
- **LRU WebView 快取池（秒切）**：記憶體保留最近使用過的 **3 個**帳號 WebView；切到背景自動 `flushCookies()` + `onPause()`，切回免重建免重載。系統低記憶體時透過 `onTrimMemory()` 釋放背景 WebView。快取中的帳號會在列表標示綠色圓點與「**秒切**」。
- **帳號分群與管理**：
  - **分群篩選**：每個帳號可指定分群（選填），列表上方自動顯示群組篩選標籤（`全部` + 各群組與數量）。
  - **長按拖曳排序**：長按任一帳號卡片上下拖曳即可即時換位（無多餘按鈕），放開自動儲存；分群篩選下拖曳也會正確同步回總清單。
  - **左右滑動操作**：**右滑**編輯帳號、**左滑**刪除帳號槽位（自動彈回並跳出二次確認）。
  - **`⋮` 更多選單**：包含「編輯帳號」、「清除登入資料（登出、保留槽位）」、「刪除帳號槽位（移除槽位＋資料）」。
- **多組常用服務起始網址**：設定頁可儲存多個常用網址範本並指定「預設」；新增／編輯帳號時可一鍵套用常用網址或手動覆寫。
- **瀏覽畫面快速切換**：點擊頂部帳號名稱可開啟底部 `ModalBottomSheet` 直接切換其他帳號，免先回列表。
- **多國語言與深淺色主題**：支援**繁體中文**與**英文**（Per-App Language 切換），配色跟隨系統淺色／深色模式。
- **瀏覽與檔案處理**：
  - 系統返回鍵優先回 WebView 上一頁，無歷史才回帳號列表；提供「回起始網址」、「重新整理」、「載入進度條」。
  - 外部連結（`tel:`、`mailto:`、`sms:`、`intent:`）交給系統 App；`intent://` 會清除 `component` / `selector` 並支援 `browser_fallback_url`。
  - 放行 `blob:http(s)`、`about:blank`、`about:srcdoc`（僅 App 內開啟、不存入 `lastUrl`），並以 `isForMainFrame` 避免子框架預覽誤跳阻擋提示；維持阻擋 `javascript:`、`file:`、`content:`。
  - SSL 錯誤不會自動忽略，跳出對話框由使用者決定。
  - 支援網頁麥克風／相機權限請求（`onPermissionRequest`，僅限 `https` 或本機測試來源）。
  - 檔案上傳（`<input type="file">`）取消時安全回傳 `null`，避免 WebView 上傳卡死。
  - 檔案下載：`http/https` 交給系統 `DownloadManager`（帶入該帳號 `Profile` 的 `Cookie`、`User-Agent`、`Referer`）；`blob:` / `data:` 檔案透過單次 token 保護的 `MasBlobDownloader` 寫入系統 `Downloads`（Android 10+ 走 `MediaStore.Downloads`）。
- **版號管理與 GitHub Releases 自動更新**：
  - 集中由根目錄 `version.properties` 管理版號（自動計算 `versionCode` 與 `versionName`），顯示於首頁標題旁與設定頁底部。
  - 內建零額外依賴的 `AppUpdateManager`（`HttpURLConnection` + `org.json`）：啟動時靜默檢查，設定頁提供「檢查更新」按鈕；偵測到新版 APK 後支援進度條下載、`FileProvider` 安裝與 Android 8+ 未知來源權限引導。

---

## 環境與釘死版本

- Gradle `9.3.1` / AGP `9.1.1` / Kotlin `2.2.10` / Java `17`
- `minSdk = 26`（Android 8.0）、`compileSdk = 36`、`targetSdk = 36`
- `androidx.webkit:webkit:1.18.0`
- `androidx.datastore:datastore-preferences:1.1.7`
- Compose BOM `2024.09.00`

---

## 建置、測試與安裝指令

在專案根目錄（Windows PowerShell）：

```powershell
# 執行單元測試（JUnit + Robolectric）
.\gradlew.bat testDebugUnitTest --no-daemon

# 執行實機／模擬器儀器測試（需連線裝置並開啟 USB 偵錯）
.\gradlew.bat connectedDebugAndroidTest --no-daemon

# 只跑核心隔離測試
adb shell am instrument -w -e class com.yang.multiaccountswitcher.web.ProfileIsolationTest com.yang.multiaccountswitcher.test/androidx.test.runner.AndroidJUnitRunner

# 建置可側載的 Debug APK
.\gradlew.bat assembleDebug --no-daemon

# 安裝到已連線手機
.\gradlew.bat installDebug --no-daemon
```

APK 輸出位置：
- Debug APK：`app/build/outputs/apk/debug/app-debug.apk`

> Debug 與 Release 差異：Debug APK 使用預設 debug key 簽章，且 `src/debug/AndroidManifest.xml` 額外允許 `127.0.0.1` / `localhost` 的 HTTP cleartext（供本機隔離測試伺服器使用）。Release 版本不包含該 debug cleartext 設定。

---

## 版號管理與自動發版（CI/CD）

1. 修改根目錄 `version.properties`：
   ```properties
   VERSION_MAJOR=1
   VERSION_MINOR=0
   VERSION_PATCH=1
   ```
   Gradle 會自動計算 `versionCode = major * 10000 + minor * 100 + patch` 與 `versionName = major.minor.patch`。
2. Commit 並推送 `v*` tag：
   ```powershell
   git tag v1.0.1
   git push origin v1.0.1
   ```
3. GitHub Actions（`.github/workflows/release.yml`）會自動建置 `assembleRelease`、重新命名 APK（`multiAccountSwitcher-v*.apk`）並發布至 GitHub Releases。
4. 建議在 GitHub repo **Settings → Secrets and variables → Actions** 設定 `RELEASE_KEYSTORE_BASE64`、`STORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD`，確保每次覆蓋安裝的簽章一致。

---

## 權限與隱私

- **零廣告、零追蹤、零雲端同步**，無任何將 Cookie 或登入資料傳出裝置的邏輯。
- **`android:allowBackup="false"`** 與 `data_extraction_rules.xml` 已排除所有雲端備份與裝置傳輸。
- 權限清單：
  - `android.permission.INTERNET`：載入使用者設定的網頁服務與檢查 GitHub Releases 更新。
  - `android.permission.REQUEST_INSTALL_PACKAGES`：供 App 內下載新版本 APK 後呼叫系統安裝器。
  - `android.permission.RECORD_AUDIO` / `android.permission.CAMERA`：供網頁語音輸入或拍照功能（僅在可信任 `https` 網頁請求時跳系統詢問，且裝置無麥克風／相機仍可安裝）。
  - `android.permission.WRITE_EXTERNAL_STORAGE`（`maxSdkVersion="28"`）：僅供 Android 8～9 透過 `DownloadManager` 寫入 Downloads；Android 10+ 不需此權限。

---

## 已知限制與排錯

1. **System WebView 版本過舊**：`MULTI_PROFILE` 需要較新的 **Android System WebView**（Android 11 以上只要從 Google Play 更新即可）。若出現「裝置尚未支援多帳號隔離」，請至 Google Play 商店更新「Android System WebView」後重開 App。
2. **檔案下載限制**：系統 `DownloadManager` 不會執行網頁 JS。若網站下載走 `POST`、需要額外 Bearer token 或跨網域多次 redirect 驗證，可能會下載失敗。
3. **`useWideViewPort` / `loadWithOverviewMode`**：為避免部分現代響應式網站（如 `muse.ai`）在 WebView 下排版異常白屏，`WebViewFactory` 預設關閉 `useWideViewPort` 與 `loadWithOverviewMode`，但已開啟 `setSupportMultipleWindows(true)` 支援 `target="_blank"` / `window.open()` 導流。
4. **MIUI 實機跑 Compose UI 測試（`AppUiTest`）**：小米 MIUI 預設阻擋測試框架從背景啟動 Activity（`GET_INTENT_SENDER_INTENT`），需在「設定 → 應用程式 → 多帳號切換 → 其他權限」開啟「後台彈出介面」，或改在模擬器／Android 16 裝置執行 `AppUiTest`。
5. **Google OAuth 限制**：部分服務若禁止在 WebView 內使用 Google 登入，本 App **不會**偽造 User-Agent 繞過，請改用該服務的帳號／密碼或信箱登入。
6. **GitHub 自動更新限制**：`/releases/latest` 免 token API 僅支援 **Public** repository。若 repo 為 Private 或尚未發布任何 Release，檢查更新會回報 404 提示。
