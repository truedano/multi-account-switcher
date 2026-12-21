# Android 多帳號快速切換 App：TDD 製作規格（修正版 v2）

> App 顯示名稱：`多帳號切換`
> `applicationId`：`com.yang.multiaccountswitcher`
> 目標裝置：Xiaomi／Redmi／POCO Android 手機，側載自用，不上架 Play 商店。
> 重要：服務名稱與網址不寫死在程式中，由使用者在 App 內自行設定。

---

## 1. 開發原則

1. **TDD 流程**：每個功能先寫失敗的測試（Red），確認測試因正確原因失敗，再寫最小實作讓它通過（Green），最後重構（Refactor）並重跑全部測試。
2. **每個里程碑回報**：新增測試清單、Red 失敗證據、Green 通過／失敗數、執行指令、已知限制。未執行的測試不得宣稱通過。
3. **API 查證**：不確定 API（尤其 AndroidX WebKit Multi-Profile API）時先查官方文件。
4. **隱私與最小權限**：無廣告、無分析追蹤、無雲端同步、不將 Cookie／登入資料傳出裝置。`android:allowBackup="false"`，並設定 `data_extraction_rules.xml` 禁止雲端備份與裝置傳輸。
5. **不繞過網站安全機制**：不偽造指紋／UA、不繞過 CAPTCHA、不自動填入 OTP。
6. **不默默降級**：裝置不支援 `WebViewFeature.MULTI_PROFILE` 時顯示明確錯誤畫面，禁止退回共用 Cookie 模式。

---

## 2. 產品需求

### 2.1 核心情境
使用者有同一個網路服務的約 10 個帳號（網頁版），需要在同一支 Android 手機上同時保持登入並快速切換。**即時通知不是需求**，不需背景常駐與推播。

### 2.2 功能需求（MVP）
- **F1 帳號列表與排序**：預設建立 10 個帳號槽位（「帳號 1」～「帳號 10」），支援**改名**與**排序**（上移／下移調整 `sortOrder`，並持久化）。
- **F2 起始網址設定**：全域設定一個服務起始網址；可允許每個帳號覆寫自己的起始網址。
  - 優先序規則：單帳號 `startUrl`（非空）→ 全域 `startUrl`。
  - 當使用者**修改某帳號的 `startUrl`** 時，清空該帳號的 `lastUrl`；當使用者**修改全域 `startUrl`** 時，清空所有「未覆寫單帳號 `startUrl`」帳號的 `lastUrl`，避免下次開啟仍跳回舊網址。
- **F3 隔離瀏覽**：每個帳號對應獨立的 AndroidX WebKit `Profile`，Cookie、localStorage、IndexedDB、快取彼此隔離。
- **F4 快速切換與狀態保存**：從帳號列表點選進入；瀏覽中可一鍵回到列表切換其他帳號；切換回來保留該帳號最後停留的 `http/https` 網址。
  - `activeAccountId` 以 `SavedStateHandle` / `rememberSaveable` 保存（防止系統回收後遺失）。
  - `lastUrl` 於 `onPageFinished` 與 `onPause` 時即時寫入 DataStore（只存合法 `http/https` URL）。
  - 瀏覽畫面提供「回起始網址」按鈕，避免使用者卡在失效的 redirect／token URL。
- **F5 持久登入**：App 被系統回收、手機重開機後，各帳號登入狀態仍保留（只要網站 Cookie 未過期）。切換帳號銷毀舊 WebView 前與 `onPause()` / `onStop()` 時，必須呼叫 `profile.cookieManager.flush()`。
- **F6 清除單一帳號**：可清除指定帳號的全部瀏覽資料，不影響其他帳號；清除前需二次確認。清除後一併清空該帳號的 `lastUrl` 並回到起始網址。
- **F7 基本瀏覽操作**：上一頁（系統返回鍵優先處理 WebView 歷史）、重新整理、回起始網址、顯示目前帳號名稱與網址、載入進度。
- **F8 外部連結與新視窗處理**：
  - 非 `http/https` 連結（`tel:`、`mailto:`、`sms:`、`intent:` 等）交給系統 App；`intent:` 必須以 `Intent.parseUri(..., URI_INTENT_SCHEME)` 解析，清除 `component` 與 `selector`，並處理 `browser_fallback_url`。
  - Manifest 加入必要的 `<queries>`（Android 11+ Package Visibility）。
  - `target="_blank"` / `window.open`（`WebChromeClient.onCreateWindow`）：攔截目標 URL，若為 `http/https` 則在目前帳號的 WebView 內開啟（保持同 Profile 隔離），非 `http/https` 則交給 F8 外部連結處理。
- **F9 檔案上傳與下載**：
  - **上傳**：支援 `<input type="file">` 透過 `WebChromeClient.onShowFileChooser` 開啟系統檔案選擇器；若使用者取消，必須呼叫 `filePathCallback.onReceiveValue(null)` 避免 WebView 上傳永久卡死。
  - **下載**：實作 `DownloadListener`，交給系統 `DownloadManager` 下載至 `Downloads` 目錄，並帶入該 `Profile` 的 `cookieManager.getCookie(url)`、`User-Agent`、`Referer` 與 `Content-Disposition` 推測檔名。
  - 已知限制：`POST` 下載、需要額外 JS Bearer token、或跨網域多次 redirect 的私有檔案，系統 `DownloadManager` 仍可能下載失敗（會提示使用者）。

### 2.3 非功能需求
- **N1** 免費、離線可建置執行（除載入目標網站外不需外部網路服務）。
- **N2** 不收集、不傳輸使用者資料；除 AndroidX、DataStore、測試函式庫外不引入追蹤或廣告 SDK。
- **N3** 記憶體合理：同時只保留目前帳號的 WebView 為作用中；切換時先 `flush()` Cookie 再銷毀舊 WebView。
- **N4** 相容性：`minSdk = 26`、`compileSdk = 36`、`targetSdk = 36`（釘死版本以確保重現性）。
- **N5** 介面語言：繁體中文。

### 2.4 預期權限清單（最小化）
- `android.permission.INTERNET`：載入使用者設定的網頁。
- `android.permission.WRITE_EXTERNAL_STORAGE`（`android:maxSdkVersion="28"`）：僅供 Android 8～9 透過 `DownloadManager` 寫入公開 Downloads 目錄；Android 10+ 不需要。

### 2.5 明確不做
- 推播通知、背景同步、自動登入、密碼管理、指紋偽裝、代理／VPN、多裝置同步、Play 商店上架。

---

## 3. 技術架構與關鍵實作規範

### 3.1 釘死版本（對齊本機快取）
- Gradle：`9.3.1`
- AGP：`9.1.1`
- Kotlin：`2.2.10`
- Compose BOM：`2024.09.00`
- `androidx.webkit:webkit`：`1.18.0`
- `androidx.datastore:datastore-preferences`：`1.1.7`
- `robolectric`：`4.16.1`
- JUnit：`4.13.2`、AndroidX JUnit：`1.3.0`、Espresso：`3.7.0`

### 3.2 帳號隔離與生命週期（核心，不可寫錯）
- 建立 WebView 後，**在任何 `loadUrl` / `loadData` / `evaluateJavascript` / `getProfile` 呼叫之前**，先呼叫 `WebViewCompat.setProfile(webView, profileName)`。
- 絕對不要在 `setProfile` 之前存取全域 `CookieManager.getInstance()`。
- Compose UI 必須使用 `key(account.id)` 包住 `AndroidView`，禁止在既有 WebView 實例上動態切換 Profile。
- `profileName` 由純函式 `ProfileNameMapper` 從穩定 `account.id` 映射（如 `account_01`～`account_10`），不得使用可改名的 `displayName`，也不得使用保留名稱 `"Default"`。
- 呼叫 `ProfileStore.getInstance()`、`getOrCreateProfile`、`deleteProfile` 前必須確認 `WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)`，且在主執行緒執行。
- **清除帳號資料順序**：
  1. 若目前 WebView 正使用該 Profile，先呼叫 `clearCache(true)` 與 `clearHistory()`，並銷毀該 WebView。
  2. 取得該 `Profile` 的 `cookieManager.removeAllCookies` 並 `flush()`，以及 `webStorage.deleteAllData()`。
  3. 嘗試呼叫 `ProfileStore.getInstance().deleteProfile(profileName)`；若因 Chromium 尚未釋放參照而拋 `IllegalStateException`，不崩潰，記錄清除結果狀態並重建可用狀態。
- **第三方 Cookie**：對每個已綁定 Profile 的 WebView 明確呼叫 `profile.cookieManager.setAcceptThirdPartyCookies(webView, true)`（不可漏掉，因為 Android 5.0+ WebView 預設為 `false`）。

### 3.3 模組切分
- `data/`：`Account`、`AppSettings`、`AccountRepository`（介面 + DataStore 實作）。
- `domain/`：`ProfileNameMapper`、`UrlPolicy`、`AccountOrderer`。
- `web/`：`ProfileManager`、`WebViewFactory`、`DownloadHelper`。
- `ui/`：`AccountListScreen`（含改名與上移／下移排序）、`BrowserScreen`（含回起始網址、清除確認）、`SettingsScreen`、`UnsupportedScreen`。

### 3.4 WebView 安全設定（預設值）
- `javaScriptEnabled = true`、`domStorageEnabled = true`。
- `allowFileAccess = false`、`allowContentAccess = false`（檔案上傳走 `onShowFileChooser`）。
- `mixedContentMode = MIXED_CONTENT_NEVER_ALLOW`。
- `setSupportMultipleWindows(true)`（搭配 `onCreateWindow` 導回目前 WebView 或交給外部）。
- 不加入 `addJavascriptInterface`。
- SSL 錯誤：不得自動忽略，顯示對話框提示使用者決定。

---

## 4. TDD 開發計畫

- **里程碑 0**：專案骨架、釘死版本、測試依賴、smoke test（Red → Green），驗證 `./gradlew test`。
- **里程碑 1**：`Account`、`AccountRepository`（含 DataStore）、`ProfileNameMapper`、`AccountOrderer`（單元測試）。
  - 覆蓋：10 個預設帳號、改名不變 id/profileName、空白名稱防呆、上移／下移排序與持久化、修改 `startUrl` 重置對應 `lastUrl`、跨實例持久化。
- **里程碑 2**：`UrlPolicy`（單元測試）。
  - 覆蓋：`http/https` 內開、起始網址正規化、`tel:`/`mailto:`/`sms:`/`intent:` 外部開啟、阻擋 `javascript:`/`data:`/`file:`、`intent://` fallback URL 解析、下載檔名推測。
- **里程碑 3**：Profile 隔離（儀器測試，使用本機 HTTP `ServerSocket` 測試伺服器）。
  - 覆蓋：`MULTI_PROFILE` 不支援畫面、HTTP `Set-Cookie`（含 `HttpOnly`）隔離、`document.cookie` 隔離、`localStorage` 隔離、`IndexedDB` 隔離、銷毀重建 WebView 後持久性（含 `flush()`）、清除 A 不影響 B、10 個 Profile 同時寫讀互不污染。
- **里程碑 4**：瀏覽畫面、切換與排序（Compose UI / 儀器測試）。
  - 覆蓋：10 個帳號顯示、改名、排序後重啟保留順序、切換保留 `lastUrl`、系統返回鍵優先上一頁、重新整理、回起始網址、清除二次確認。
- **里程碑 5**：設定與邊界。
  - 覆蓋：全域／單帳號 `startUrl` 驗證、`intent://` 外部跳轉、檔案上傳取消回傳 `null`、下載請求帶入對應 Profile Cookie、螢幕旋轉／重建狀態保存、`target="_blank"` 處理。
- **里程碑 6**：打包與交付（APK、`README.md`、完整測試報告與已知限制）。

---

## 5. 本機隔離測試伺服器（里程碑 3）

在 `androidTest` 中實作輕量本機 HTTP `ServerSocket`（綁定 `127.0.0.1:0`）：
- `GET /set?val=X`：回傳 `Set-Cookie: account_httponly=X; HttpOnly; Path=/` 與 `Set-Cookie: account_js=X; Path=/`。
- `GET /check`：回傳 JSON／HTML 顯示伺服器實際收到的 `Cookie` header，並提供頁面 JS 函式讀寫 `localStorage` 與 `IndexedDB`。
- 不依賴外部網路，也不需要額外導入 `MockWebServer` 依賴，可直接驗證真實 `HttpOnly` / `Set-Cookie` header 隔離。

---

## 6. 驗收標準

1. `./gradlew test` 全數通過。
2. `./gradlew connectedAndroidTest` 在模擬器或實機全數通過（附輸出）。
3. 10 個帳號的 Cookie（含 `HttpOnly`）／`localStorage`／`IndexedDB` 隔離測試通過。
4. 實機 Xiaomi 手動驗收：真實服務登入 3+ 個帳號來回切換 5+ 次不登出；殺程序重開保留登入；清除單一帳號僅該帳號登出。
5. `allowBackup="false"`、最小權限、完整 `README.md`。
