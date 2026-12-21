# 多帳號切換（Multi-Account Switcher）

> App 顯示名稱：`多帳號切換`
> `applicationId`：`com.yang.multiaccountswitcher`
> 用途：在同一支 Android 手機上同時保持最多 10 個網頁版帳號登入，透過 AndroidX WebKit Multi-Profile 隔離 Cookie、`localStorage`、`IndexedDB` 與快取，快速切換不需反覆登入登出。

---

## 功能摘要

- **10 個獨立帳號槽位**：預設「帳號 1」～「帳號 10」，支援**改名**、**上移／下移排序**與**單帳號專屬起始網址**。
- **真正隔離（非共用 Cookie）**：每個帳號對應獨立的 AndroidX WebKit `Profile`（由穩定 `accountId` 映射，改名不影響 Profile）。裝置不支援 `WebViewFeature.MULTI_PROFILE` 時會顯示明確錯誤畫面，**不會**降級為共用 Cookie 模式。
- **持久登入**：切換帳號銷毀 WebView 前與 `onPause` / `onStop` 時自動呼叫 `profile.cookieManager.flush()`；實機驗證重啟 App 後各帳號登入狀態完整保留。
- **單一帳號清除**：清除前需二次確認；只清除目標帳號的 Cookie、`webStorage`、快取、`lastUrl` 與嘗試刪除 Profile，不影響其他帳號。
- **瀏覽與檔案處理**：
  - 系統返回鍵優先回 WebView 上一頁，無歷史才回帳號列表。
  - 提供「回起始網址」、「重新整理」、「載入進度條」。
  - 外部連結（`tel:`、`mailto:`、`sms:`、`intent:`）交給系統 App；`intent://` 會清除 `component` / `selector` 並支援 `browser_fallback_url`。
  - 阻擋 `javascript:`、`data:`、`file:`、`content:`。
  - SSL 錯誤不會自動忽略，跳出對話框由使用者決定。
  - 檔案上傳（`<input type="file">`）取消時安全回傳 `null`，避免 WebView 上傳卡死。
  - 檔案下載交給系統 `DownloadManager`，帶入該帳號 `Profile` 的 `Cookie`、`User-Agent`、`Referer` 與 `Content-Disposition` 推測檔名。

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

> 版號管理：統一由根目錄 `version.properties` 控制（`VERSION_MAJOR` / `VERSION_MINOR` / `VERSION_PATCH`），Gradle 會自動計算 `versionCode = major * 10000 + minor * 100 + patch` 與 `versionName = major.minor.patch`，並顯示於 App「設定」頁底部。

> Debug 與 Release 差異：Debug APK 使用預設 debug key 簽章，且 `src/debug/AndroidManifest.xml` 額外允許 `127.0.0.1` / `localhost` 的 HTTP cleartext（供本機隔離測試伺服器使用）。Release 版本不包含該 debug cleartext 設定。

---

## 權限與隱私

- **零廣告、零追蹤、零雲端同步**，無任何將 Cookie 或登入資料傳出裝置的邏輯。
- **`android:allowBackup="false"`** 與 `data_extraction_rules.xml` 已排除所有雲端備份與裝置傳輸。
- 權限清單：
  - `android.permission.INTERNET`：載入使用者設定的網頁服務。
  - `android.permission.WRITE_EXTERNAL_STORAGE`（`maxSdkVersion="28"`）：僅供 Android 8～9 透過 `DownloadManager` 寫入 Downloads；Android 10+ 不需此權限。

---

## 已知限制與排錯

1. **System WebView 版本過舊**：`MULTI_PROFILE` 需要較新的 **Android System WebView**（不限於 Android 16，Android 11 以上只要從 Google Play 更新即可）。若出現「裝置尚未支援多帳號隔離」，請至 Google Play 商店更新「Android System WebView」後重開 App。
2. **檔案下載限制**：系統 `DownloadManager` 不會執行網頁 JS。若網站下載走 `POST`、需要額外 Bearer token 或跨網域多次 redirect 驗證，可能會下載失敗。
3. **`setSupportMultipleWindows` / `useWideViewPort`**：為避免部分現代響應式網站（如 `muse.ai`）在 WebView 下排版異常白屏，`WebViewFactory` 預設關閉 `useWideViewPort`、`loadWithOverviewMode` 與 `setSupportMultipleWindows`。
4. **MIUI 實機跑 Compose UI 測試（`AppUiTest`）**：小米 MIUI 預設阻擋測試框架從背景啟動 Activity（`GET_INTENT_SENDER_INTENT`），需在「設定 → 應用程式 → 多帳號切換 → 其他權限」開啟「後台彈出介面」，或改在模擬器／Android 16 裝置執行 `AppUiTest`。
5. **Google OAuth 限制**：部分服務若禁止在 WebView 內使用 Google 登入，本 App **不會**偽造 User-Agent 繞過，請改用該服務的帳號／密碼或信箱登入。
