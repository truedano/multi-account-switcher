# 多帳號切換 / Multi-Account Switcher

> **最新版本 / Latest Release**: `v1.2.0` — 新增獨立「下載」頁面查看即時下載進度、開啟已完成檔案與清除已完成紀錄，並移除瀏覽頁底部遮擋輸入框的大型完成 Snackbar（改用短 Toast 提示）。 / Add a dedicated Downloads screen for live progress, opening completed files, and clearing finished items, replacing the large bottom completion Snackbar with a lightweight Toast.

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
  - **右滑卡片**：編輯帳號（改名／分群／專屬網址／備註）。
  - **左滑卡片**：刪除帳號槽位（會先跳出二次確認）。
- **更多選單（`⋮`）**：
  - **編輯帳號**：修改名稱、分群、備註（請勿存明文密碼），或一鍵套用常用網址作為專屬網址。
  - **清除登入資料**：登出該帳號，但保留槽位。
  - **刪除帳號槽位**：移除整個槽位與該帳號所有資料。
- **搜尋與分群檢視**：點擊右上角放大鏡可即時搜尋名稱、群組、網址與備註；首頁可切換 **「平鋪／按性質／按網站」** 檢視，自動依網址歸類 IG、Threads、FB、YT 等並支援收合區段。

### 4. 瀏覽與工具列
- **返回鍵**：有上一頁時先回網頁上一頁，沒有才回到帳號列表。
- **房子圖示**：回到該帳號的起始網址。
- **重新整理**：重新載入目前網頁。
- **更多選單（`⋮`）**：可切換 **電腦版／手機版網頁**、進入獨立 **「下載」** 頁面（查看即時進度與開啟檔案）、**用外部瀏覽器開啟**，或 **清除此帳號資料**（登出）。
- 支援雙指縮放與標準 viewport 排版（隱藏預設縮放浮動鈕），以及摺疊機內外螢幕切換時保持畫面不重建。
- 支援檔案上傳、圖片貼上、檔案下載，以及網頁語音／相機權限詢問。

### 5. 效能、安全、備份與自動更新
- 在 **「設定 → 效能與安全」** 可調整 **秒切快取上限（2–5 個）**，並可啟用 **生物辨識／裝置鎖**（啟動或離開超過 3 分鐘回來時需驗證）。
- 在 **「設定」** 頁可 **匯出／匯入設定**（`.json`，可透過系統檔案選擇器存取本機或 Google 雲端硬碟）；僅包含帳號名稱、分群、備註、順序與常用網址，**不包含**登入狀態、Cookie 或密碼。
- 在 **「設定」** 頁可切換 **繁體中文／英文**（或跟隨系統）。
- App 啟動時會自動檢查新版；也可在 **「設定」** 頁底部點選 **「檢查更新」**。
- 下載完成後點選 **「立即安裝」**（首次需允許「安裝未知應用程式」），即可原地更新且保留所有登入狀態。

> **提醒**：若畫面顯示「裝置尚未支援多帳號隔離」，請至 Google Play 商店更新 **Android System WebView** 後重開 App。
>
> **隔離邊界說明**：本 App 透過 `ProfileStore` 隔離各帳號的 Cookie、WebStorage 與快取，**不等於防關聯／防多開偵測**；IP、螢幕參數、WebGL／Canvas 指紋、User-Agent、時區與系統字體仍為共用。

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
  - **Swipe right**: Edit account (name, group, custom start URL, note).
  - **Swipe left**: Delete account slot (with confirmation).
- **More Menu (`⋮`)**:
  - **Edit account**: Rename, assign a group, add a note (do not store plaintext passwords), or tap a saved URL preset as its start page.
  - **Clear login data**: Sign out while keeping the slot.
  - **Delete account slot**: Remove the slot and all of its data.
- **Search & Grouping Views**: Tap the search icon to filter by name, group, URL, or note. Switch between **Flat / By group / By site** views with collapsible sections and automatic detection for IG, Threads, FB, YT, and more.

### 4. Browsing Controls
- **Back button**: Goes back in web history first; returns to the account list when at the first page.
- **Home icon**: Returns to the account's start URL.
- **Reload icon**: Reloads the current page.
- **More Menu (`⋮`)**: Toggle **Desktop / Mobile site**, open the dedicated **Downloads** screen (live progress and file opening), **Open in external browser**, or **Clear this account's data** (sign out).
- Supports pinch-to-zoom with standard viewport scaling (without floating zoom controls) and keeps the current state when switching between foldable inner/outer screens.
- Supports file upload, image pasting, file downloads, and microphone/camera prompts for trusted HTTPS sites.

### 5. Performance, Security, Backup & Auto-Update
- Under **Settings → Performance & Security**, adjust the **cached tabs limit (2–5)** and toggle **Biometric / device lock** (requires unlock on launch or after 3 minutes in the background).
- **Export / Import settings** in **Settings** (`.json` via the system file picker, works with local storage and Google Drive). Only account names, groups, notes, order, and saved URLs are included—**no** login sessions, cookies, or passwords.
- Switch between **Traditional Chinese / English** (or follow system) in **Settings**.
- The app checks for updates on launch; you can also tap **Check for updates** at the bottom of **Settings**.
- After downloading, tap **Install now** (allow "Install unknown apps" on first use) to update in place while keeping all logins intact.

> **Note**: If the app says multi-profile isolation is unsupported, update **Android System WebView** from the Google Play Store and reopen the app.
>
> **Isolation Scope**: Multi-profile isolation separates cookies, WebStorage, and cache per account via `ProfileStore`, but it **does not prevent account association or fingerprinting**. IP address, screen metrics, WebGL/Canvas fingerprints, User-Agent, timezone, and system fonts remain shared across accounts.
