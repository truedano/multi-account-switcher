# 多帳號切換 / Multi-Account Switcher

> **最新版本 / Latest Release**: `v1.0.8` — 新增帳號設定匯出／匯入功能（僅含名稱、分群、順序與常用網址，不含登入狀態）。 / Add settings-only export/import (names, groups, order, and saved URLs; excludes login sessions).

---

## 繁體中文使用說明

### 1. 初次設定網址
1. 開啟 App，點選右上角 **「設定」（齒輪圖示）**。
2. 在 **「新增服務網址」** 輸入你要登入的網站（例如 `muse.ai` 或 `https://example.com`），點選 **「加入常用網址」**。
3. 可儲存多個常用網址，點選 **「設為預設」** 指定預設開啟的網站。

### 2. 登入與切換帳號
- 首次開啟預設建立 **10 個帳號槽位**，各自獨立登入、互不干擾。
- 點選任一帳號卡片即可進入網頁並登入。
- **快速切換**：在瀏覽畫面點擊頂部 **「帳號名稱 ▾」**，即可直接從底部選單切換其他帳號，不必先回列表。
- **秒切標記**：最近使用過的 3 個帳號會自動常駐於快取（標示綠點與「**秒切**」），切換免重新載入。

### 3. 管理帳號
- **新增帳號**：點擊首頁右下角 **「＋」** 按鈕（無 10 個上限）。
- **重新排序**：**長按**任一帳號卡片（震動一下後），直接上下拖曳即可調整順序。
- **快速操作（左右滑動）**：
  - **右滑卡片**：編輯帳號（改名／分群／專屬網址）。
  - **左滑卡片**：刪除帳號槽位（會先跳出二次確認）。
- **更多選單（`⋮`）**：
  - **編輯帳號**：修改名稱、分群，或一鍵套用常用網址作為專屬網址。
  - **清除登入資料**：登出該帳號，但保留槽位。
  - **刪除帳號槽位**：移除整個槽位與該帳號所有資料。
- **分群篩選**：為帳號設定分群後，首頁上方會出現群組標籤，點選即可只看該群組的帳號。

### 4. 瀏覽與工具列
- **返回鍵**：有上一頁時先回網頁上一頁，沒有才回到帳號列表。
- **房子圖示**：回到該帳號的起始網址。
- **重新整理**：重新載入目前網頁。
- **垃圾桶圖示**：清除目前帳號的登入資料（登出）。
- 支援檔案上傳、圖片貼上、檔案下載，以及網頁語音／相機權限詢問。

### 5. 備份設定、語言與自動更新
- 在 **「設定」** 頁可 **匯出／匯入設定**（`.json`，可透過系統檔案選擇器存取本機或 Google 雲端硬碟）；僅包含帳號名稱、分群、順序與常用網址，**不包含**登入狀態、Cookie 或密碼。
- 在 **「設定」** 頁可切換 **繁體中文／英文**（或跟隨系統）。
- App 啟動時會自動檢查新版；也可在 **「設定」** 頁底部點選 **「檢查更新」**。
- 下載完成後點選 **「立即安裝」**（首次需允許「安裝未知應用程式」），即可原地更新且保留所有登入狀態。

> **提醒**：若畫面顯示「裝置尚未支援多帳號隔離」，請至 Google Play 商店更新 **Android System WebView** 後重開 App。

---

## English User Guide

### 1. Initial URL Setup
1. Open the app and tap **Settings (gear icon)** in the top-right corner.
2. Enter the website you want to use (e.g., `muse.ai` or `https://example.com`) and tap **Add saved URL**.
3. You can save multiple URLs and tap **Set as default** to choose the default start page.

### 2. Sign In & Switch Accounts
- The app starts with **10 isolated account slots**. Each slot keeps its own independent login session.
- Tap any account card to open the web page and sign in.
- **Quick Switch**: While browsing, tap the **account name (▾)** in the top bar to switch directly from the bottom sheet without going back to the list.
- **Instant Switch Badge**: The 3 most recently used accounts stay cached (marked with a green dot) for instant switching without reloading.

### 3. Manage Accounts
- **Add Account**: Tap the **＋** button at the bottom-right corner (no 10-account limit).
- **Reorder**: **Long-press** any account card and drag up or down to change its order.
- **Swipe Gestures**:
  - **Swipe right**: Edit account (name, group, custom start URL).
  - **Swipe left**: Delete account slot (with confirmation).
- **More Menu (`⋮`)**:
  - **Edit account**: Rename, assign a group, or tap a saved URL preset as its start page.
  - **Clear login data**: Sign out while keeping the slot.
  - **Delete account slot**: Remove the slot and all of its data.
- **Groups**: Assign a group name to any account to show filter chips at the top of the list.

### 4. Browsing Controls
- **Back button**: Goes back in web history first; returns to the account list when at the first page.
- **Home icon**: Returns to the account's start URL.
- **Reload icon**: Reloads the current page.
- **Trash icon**: Clears the current account's login data (signs out).
- Supports file upload, image pasting, file downloads, and microphone/camera prompts for trusted HTTPS sites.

### 5. Settings Backup, Language & Auto-Update
- **Export / Import settings** in **Settings** (`.json` via the system file picker, works with local storage and Google Drive). Only account names, groups, order, and saved URLs are included—**no** login sessions, cookies, or passwords.
- Switch between **Traditional Chinese / English** (or follow system) in **Settings**.
- The app checks for updates on launch; you can also tap **Check for updates** at the bottom of **Settings**.
- After downloading, tap **Install now** (allow "Install unknown apps" on first use) to update in place while keeping all logins intact.

> **Note**: If the app says multi-profile isolation is unsupported, update **Android System WebView** from the Google Play Store and reopen the app.
