# Fitness Hooks

繁體中文 | [English](README.en.md)

**Pikmin Bloom** 的 LSPosed 模組與設定 App。讓 Pikmin 在原本不肯使用 Health Connect 的裝置上讀取步數，也可以自己寫入或覆寫步數。

| 首頁 | 步數 | 走路 |
| :---: | :---: | :---: |
| <img src="docs/images/home.png" width="250" alt="首頁"> | <img src="docs/images/steps.png" width="250" alt="步數"> | <img src="docs/images/walk.png" width="250" alt="走路"> |

## 功能

- **Android 13 也能用 Health Connect**：Pikmin 只在 Android 14 以上使用 Health Connect。相容 hook 讓它在 Android 13 以下改用獨立版 Health Connect App，而且不必偽造 Android 版本。
- **寫入步數到 Health Connect**：寫入目前這一小時的步數總數，來源是 Fitness Hooks，並標記為手動輸入。不需要 LSPosed。
- **自動走路**：在背景依走路速度持續增加步數，可以一直走，也可以設定目標。不需要 LSPosed。
- **覆寫手機測量步數**：Pikmin 用手機測量步數（Recording API）時，替換它收到的步數。不會寫入任何地方。
- **Android 14 以上改用獨立版 Health Connect**（實驗性）：讓 Pikmin、Google Fit 和 Fitness Hooks 改用另外安裝的 Health Connect App，而不是 Android 內建的版本。

## 需求

- Android 9 以上。
- Pikmin Bloom。hook 是依 153.0 版撰寫，Health Connect 檢查則依 156.0 版。之後的 Pikmin 版本可能改動被 hook 的程式而失效。
- hook 功能需要 LSPosed 或相容的 Xposed 框架；寫入步數和自動走路不需要。
- Android 13 以下需要從 Google Play 安裝 [Health Connect App](https://play.google.com/store/apps/details?id=com.google.android.apps.healthdata)。Android 14 以上已內建 Health Connect。

## 安裝

1. 從 [Releases](https://github.com/lokey0905/Fitness-Hooks/releases) 下載 APK 並安裝。如果裝過套件名稱為 `com.lokey.pikminhca13` 或 `com.lokey0905.pikminfixhca13` 的舊版，請先解除安裝，以免 hook 重複執行。
2. 在 LSPosed 啟用 **Fitness Hooks**，並確認作用域包含 **Pikmin Bloom** 和 **Fitness Hooks**。Fitness Hooks 會 hook 自己，用來顯示模組是否已啟用，並執行相容性檢查。
3. 開啟 Fitness Hooks，在「步數」頁選擇步數模式，做法見下方說明。
4. 強制停止並重新開啟 Pikmin，把它的步數來源設成對應的模式。

設定是依 Android 使用者分開儲存的，請在執行 Pikmin 的同一個使用者或設定檔中設定本模組。

## 使用方式

App 有三個頁面：「首頁」、「步數」、「走路」；工具列有三個按鈕：「開啟 Health Connect」、「設定」、「關於此 App」。

**首頁**顯示 Android 版本、這支手機能否通過 Pikmin 的 Health Connect 檢查，以及 Google Fit、Health Connect、Pikmin Bloom 是否已安裝。這些檢查是在 Fitness Hooks 自己的程序裡執行，無法確認 Pikmin 本身是否已被 hook，或是否已取得權限。

### Health Connect 模式

Fitness Hooks 把步數寫入 Health Connect，Pikmin 再從 Health Connect 讀取。

1. 在 Pikmin 把步數來源設為 Health Connect，並在 Health Connect 允許 Pikmin 讀取步數。
2. Android 13 以下，請開啟模式選擇下方的「Android 14 SDK 相容模式」。這需要 LSPosed。Health Connect 可以使用時預設為開啟；Android 14 以上不需要。
3. 輸入步數後按「寫入步數」。第一次使用時，Fitness Hooks 會要求寫入步數的權限。

這個數字是 Fitness Hooks 自己在目前這一小時的總數，不是當天的總步數。同一小時再次寫入會取代原本的數字，寫入 0 則會刪除；到了新的小時會從 0 開始。其他 App 的紀錄不會被更動。輸入超過 50,000 步時 App 會要求確認，因為依 [Pikmin 的花苗常見問題](https://niantic.helpshift.com/hc/zh-hant/23-pikmin-bloom/faq/3343-faq-about-seedlings/)，盆栽背包花苗每天最多採計 50,000 步。

寫入成功只代表紀錄已經存進 Health Connect。Pikmin 需要有自己的讀取權限，也會依自己的時程同步；Health Connect 合併資料時，也可能優先採用其他來源。

### Recording API 模式

Pikmin 透過 Google Play 服務用手機測量步數，Fitness Hooks 則替換它拿到的步數。這需要 LSPosed。

1. 在 Pikmin 把步數來源設為手機測量。
2. 開啟「覆寫手機測量步數」，輸入步數後按「儲存步數」。

每當 Pikmin 查詢步數紀錄，就會收到一筆目前這一小時、步數為設定值的資料。這個數字是該小時的總數，不會每查詢一次就增加。步數不會寫入 Google Play 服務或 Health Connect；Pikmin 的伺服器是否採計，則不是本模組能確認的。

兩種模式各自保存步數。切換到 Health Connect 模式時，會關閉 Pikmin 裡的覆寫。

### 自動走路

「走路」頁會在你玩遊戲時，自動把步數加進 Health Connect。只能在 Health Connect 模式下使用。

- 「持續增步」會一直走到你停止為止；「定量任務」走到指定的步數或距離後會自動停止。
- 用拉桿設定速度（2–8 km/h），再以 0.70 公尺的步幅換算成每分鐘步數。在「設定」開啟「走路進階模式」後，可以直接輸入速度和步幅。只會寫入步數，不會寫入速度或距離。
- 每分鐘依走路時間計算步數，加到目前這一小時的總數，也就是「步數」頁寫入的同一筆紀錄。暫停或停止時，會先寫入不滿一分鐘的步數。
- 走路時會顯示通知，上面有已寫入的步數、走路時間，以及暫停、繼續、停止按鈕。Android 13 以上會詢問通知權限；拒絕也照樣會走，只是看不到通知。
- 「走路」頁開著時，步數會一步一步即時跳動；通知只在寫入步數時更新。
- 走路時會讓 CPU 保持喚醒，螢幕關閉也能繼續寫入，因此會多耗一些電。
- 走路中或暫停時，走路設定、步數模式和「步數」頁的輸入都會鎖定。
- 如果寫入權限被撤銷，或 Health Connect 無法使用，走路會暫停，頁面上會說明原因；其他寫入失敗會在下一分鐘重試。如果 Android 結束了 App，走路也會跟著停止，已寫入的步數會保留。

### Android 14 以上改用獨立版 Health Connect（實驗性）

這個選項會讓 Pikmin、Google Fit 和 Fitness Hooks 改用另外安裝的 Health Connect App，而不是 Android 內建的版本。目前還沒有在實機上完整驗證過。

1. 在「設定」開啟「啟用實驗性功能」，然後在 Health Connect 模式下，開啟模式選擇下方的「使用獨立版 Health Connect（實驗性）」。
2. 在與 Pikmin 相同的 Android 使用者中安裝 Health Connect App。
3. 在 LSPosed 將 **Health Connect**（`com.google.android.apps.healthdata`）和 **Google Fit**（`com.google.android.apps.fitness`）加入模組的作用域。
4. 強制停止並重新開啟 Health Connect、Google Fit 和 Pikmin。之後每次切換這個選項，都要再做一次。
5. 在 Android 的「使用情況存取權」設定中允許 Health Connect。在獨立版 Health Connect 中，允許 Fitness Hooks 寫入步數，並允許 Pikmin 讀取步數和在背景讀取。
6. 在 Google Fit 重新開啟 Health Connect 同步，並完成授權。

內建版 Health Connect 的紀錄和權限不會轉移過來。如果獨立版 App 不存在或發生錯誤，操作會直接停止，不會改用內建版。運作方式和限制請見 [docs/STANDALONE_HEALTH_CONNECT.md](docs/STANDALONE_HEALTH_CONNECT.md)（英文）。

「開啟 Health Connect」會開啟已安裝的 Health Connect。Android 14 以上兩種都有時，可以選擇要開哪一個，Pikmin 正在使用的那個會標示「使用中」。開啟其中一個，不會改變實際使用的是哪一個。

## 更新檢查

開啟 App 時會檢查 GitHub 上最新的正式版。如果有較新的版本，會顯示更新說明和前往下載頁的連結；App 不會自己下載或安裝任何東西。這個請求只會連到公開的 GitHub API，不會帶上步數、健康紀錄或裝置識別資訊。

## 權限與隱私

| 權限 | 用途 |
| --- | --- |
| Health Connect：寫入步數 | 寫入步數、自動走路 |
| 傳送通知 | 自動走路的通知 |
| 前景服務、喚醒鎖定 | 螢幕關閉時讓自動走路繼續執行 |
| 網路 | 更新檢查 |

Fitness Hooks 不會讀取任何健康紀錄，也不會上傳任何資料。你隨時可以在 Health Connect 撤銷它的權限，或刪除它寫入的資料。

## 疑難排解

- **App 顯示「LSPosed 模組尚未啟用」**：在 LSPosed 啟用本模組並檢查作用域，再強制停止並重新開啟 Fitness Hooks。
- **Pikmin 沒有顯示步數**：檢查 Pikmin 的步數來源，以及它在 Health Connect 的讀取權限。Pikmin 會依自己的時程同步。
- **工作資料夾和雙開空間**：Health Connect 不支援工作資料夾。XSpace 等雙開空間尚未測試。
- **記錄檔**：在 LSPosed 的記錄中，本模組的訊息以 `FitnessHooks:` 開頭。在 Android 13 開啟 SDK 相容模式和手機測量覆寫時，大致如下：

  ```text
  FitnessHooks: target loaded; configBridgeHooks=1; sdkHooks=2; standaloneHcHooks=0; stepHooks=1
  FitnessHooks: target config received; saved=true; sdk=true; standaloneHc=false; steps=true; count=6000
  FitnessHooks: config loaded from target storage; sdk=true; standaloneHc=false; steps=true; count=6000
  FitnessHooks: Recording step override active; steps=6000
  ```

## 運作原理

- **SDK 相容模式**在 Android 13 以下讓 `FitnessClientHealthConnect.isSupported()` 和 `FitnessManager.osSupportsHealthConnect()` 回傳 true，但保留真正的 `Build.VERSION.SDK_INT`，讓 AndroidX Health Connect 繼續使用獨立版 App。如果直接偽造 SDK 版本，反而會讓它走 Android 14 的路徑。
- **手機測量覆寫**會在 Pikmin 向 Google Play 服務查詢之前，先回應 `FitnessClientRecordingApi.queryStepCounts(int hours, int startTimeSec)`，傳回一個 `HourlyStepCountCollectionProto`，內含一筆目前這一小時、來源為 `RECORDING_API_ON_MOBILE` 的資料。
- **設定傳到 Pikmin** 的方式：透過 Pikmin 程序內、受簽章權限保護的接收器，由 Pikmin 存在自己的私有儲存空間。Pikmin 啟動時也會主動要求設定；在收到驗證過的設定之前，hook 都保持關閉。
- **寫入 Health Connect** 使用 AndroidX 用戶端。每小時只有一筆紀錄，使用固定的用戶端 ID 和遞增的版本號，並標記為手動輸入。

hook 的依據請見 [docs/STATIC_ANALYSIS.md](docs/STATIC_ANALYSIS.md)（英文），版本歷史請見 [CHANGELOG.md](CHANGELOG.md)（英文）。

## 建置

建置 debug APK：

```powershell
.\gradlew.bat clean assembleDebug
```

執行單元測試和 lint：

```powershell
.\gradlew.bat testDebugUnitTest lintDebug
```

建置 release APK：

```powershell
.\gradlew.bat clean assembleRelease
```

release 版預設不簽署，除非在使用者層級的 Gradle 設定檔（例如 `%USERPROFILE%\.gradle\gradle.properties`）中設定以下四個簽署屬性：

```properties
RELEASE_STORE_FILE=C:/path/to/release.jks
RELEASE_STORE_PASSWORD=your-password
RELEASE_KEY_ALIAS=your-alias
RELEASE_KEY_PASSWORD=your-password
```

`app/libs/xposed-api-stubs.jar` 是 `compileOnly` 相依項目，不會打包進 APK。公開這個存放庫之前，請先確認它的來源和授權。相依套件的版本記錄在[相依套件稽核](docs/dependency-audit-2026-11-23.md)（英文）。

## 免責聲明

本 App 為第三方獨立專案，與 Google、Health Connect、Pikmin Bloom 及其權利人無隸屬或官方授權關係。相關名稱及商標屬各自權利人所有。使用者須自行承擔使用風險。
