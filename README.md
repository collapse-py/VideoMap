# VideoMap

[![Release](https://img.shields.io/github/v/release/collapse-py/VideoMap)](https://github.com/collapse-py/VideoMap/releases)

一個 Fabric 模組：把 `VideoMap` 資料夾裡的影片解碼後，在玩家正前方用
**30 × 17 = 510 個隱形、浮空的展示框**（每格一張 128 × 128 像素的地圖）
拼出 **3840 × 2160（4K）** 畫面並即時播放。

- **Minecraft**：26.1 ～ 26.4.1（每個版本各有對應的 jar）
- **Fabric Loader**：0.20.1+
- **Fabric API**：對應各 Minecraft 版本
- **Java**：25+
- **伺服器端模組**；**客戶端可選安裝**：
  - 客戶端**沒裝**：正常顯示標準 64 色地圖（不崩潰、免安裝）
  - 客戶端**有裝**：24-bit 全彩渲染（突破 Minecraft 地圖 64 色調色盤限制）

---

## 下載

到 [GitHub Releases](https://github.com/collapse-py/VideoMap/releases) 下載對應 Minecraft 版本的 jar：

| Minecraft | 檔案 |
|---|---|
| 26.1 | [`videomap-1.0.0-mc26.1.jar`](https://github.com/collapse-py/VideoMap/releases/download/v1.0.0/videomap-1.0.0-mc26.1.jar) |
| 26.1.1 | [`videomap-1.0.0-mc26.1.1.jar`](https://github.com/collapse-py/VideoMap/releases/download/v1.0.0/videomap-1.0.0-mc26.1.1.jar) |
| 26.1.2 | [`videomap-1.0.0-mc26.1.2.jar`](https://github.com/collapse-py/VideoMap/releases/download/v1.0.0/videomap-1.0.0-mc26.1.2.jar) |
| 26.2 | [`videomap-1.0.0-mc26.2.jar`](https://github.com/collapse-py/VideoMap/releases/download/v1.0.0/videomap-1.0.0-mc26.2.jar) |
| 26.3 | [`videomap-1.0.0-mc26.3.jar`](https://github.com/collapse-py/VideoMap/releases/download/v1.0.0/videomap-1.0.0-mc26.3.jar) |
| 26.4 | [`videomap-1.0.0-mc26.4.jar`](https://github.com/collapse-py/VideoMap/releases/download/v1.0.0/videomap-1.0.0-mc26.4.jar) |
| 26.4.1 | [`videomap-1.0.0-mc26.4.1.jar`](https://github.com/collapse-py/VideoMap/releases/download/v1.0.0/videomap-1.0.0-mc26.4.1.jar) |

---

## 目錄結構

```
VideoMap/
├── build.gradle
├── build-all.ps1                 # 多版本打包（26.1 ～ 26.4.1）
├── gradle.properties
├── settings.gradle
├── gradlew / gradlew.bat         # Gradle 9.9.4 wrapper
├── README.md                     # 本文件
├── README-Fabric.md              # 早期設定說明
├── src/
│   ├── main/java/com/videomap/
│   │   ├── VideoMapMod.java          # 入口點與指令註冊
│   │   ├── ScreenManager.java        # 工作階段管理與清理
│   │   ├── ScreenSession.java        # 單一玩家的地圖牆與播放
│   │   ├── VideoDecoder.java         # ffmpeg 解碼（960×540 pipe）
│   │   ├── VideoSource.java          # 檔案/圖片序列解析
│   │   ├── MapColorPalette.java      # 8-bit RGB → 地圖色查找表
│   │   ├── ModConfig.java            # 設定載入
│   │   ├── FixedFrameAccess.java     # 展示框固定介面
│   │   ├── FullFramePayload.java     # 全彩畫面自訂 payload
│   │   ├── VideoMapNetwork.java      # payload 註冊與傳送
│   │   └── mixin/ItemFrameMixin.java
│   ├── main/resources/
│   │   ├── fabric.mod.json
│   │   └── videomap.mixins.json
│   └── client/
│       ├── java/com/videomap/client/
│       │   ├── VideoMapClient.java           # 客戶端入口（接收全彩 payload）
│       │   ├── FullColorCache.java           # 背景取樣 + 雙緩衝 RGBA 快取
│       │   ├── MapTextureUploader.java       # 跨版本紋理上傳（reflection）
│       │   └── mixin/MapTextureManagerMixin.java  # 全彩地圖紋理上傳
│       └── resources/
│           └── videomap.client.mixins.json
└── run/VideoMap/                 # 遊戲執行目錄
    ├── config.properties
    ├── demo.mp4
    └── .cache/
```

---

## 編譯

```bat
gradlew.bat build
```

輸出：`build/libs/videomap-1.0.0.jar`

多版本打包（26.1 / 26.1.1 / 26.1.2 / 26.2 / 26.3 / 26.4 / 26.4.1）：

```powershell
pwsh -File .\build-all.ps1
```

輸出：`build/libs/all/videomap-1.0.0-mc<版本>.jar`
（`build-all.ps1` 會暫時切換 `gradle.properties` 的版本並在結束時還原。）

---

## 安裝

### 伺服器端（必要）

1. 伺服器安裝 Fabric Loader 0.20.1+ 與對應版本的 Fabric API。
2. 把對應 Minecraft 版本的 `videomap-1.0.0-mc<版本>.jar` 放進伺服器的 `mods/`。
3. 確認 `ffmpeg` 在系統 PATH，或放在 `VideoMap/ffmpeg.exe`（或 `VideoMap/ffmpeg`），
   或在 `config.properties` 用 `ffmpeg=` 指定絕對路徑。
4. 把影片放進 `VideoMap/`（相對於伺服器根目錄）。
5. 啟動伺服器，玩家進遊戲輸入 `/VMap list` 確認檔案。

### 客戶端（可選，啟用全彩）

把**同一個 jar** 放進客戶端的 `mods/` 即可。伺服器會自動偵測
（`ServerPlayNetworking.canSend`）：

| 客戶端 | 顯示效果 |
|---|---|
| 有裝 VideoMap | 24-bit 全彩（每幀傳一張 960×540 RGB 畫面） |
| 沒裝 VideoMap | 標準 64 色地圖（只收標準地圖封包，不崩潰） |

> 伺服器與客戶端的 VideoMap 版本需一致（自訂 payload 協定）。

---

## 指令

| 指令 | 說明 |
|---|---|
| `/VMap <檔名>` | 在施法者正前方架設地圖牆並播放（檔名不含副檔名） |
| `/VMap stop` | 停止自己的畫面，移除展示框 |
| `/VMap clean` | 清除附近舊版本留下的地圖展示框 |
| `/VMap list` | 列出 `VideoMap` 裡可用的檔案 |
| `/VMap reload` | 停止所有畫面並重新載入 `config.properties` |

別名：`/vmap`（大小寫皆可）。

範例：
```
/VMap demo        → 播放 demo.mp4
/VMap YourName    → 播放 YourName.m2ts
```

> 指令由伺服器端註冊，原版（無 mod）客戶端也能使用。

---

## 影片來源

- 支援：MP4 / MOV / M2TS / TS / WebM / MKV / AVI / GIF / PNG / JPG / JPEG / BMP（由 ffmpeg 解碼）。
- 圖片序列：建立子資料夾 `demo/`，放入 `0001.png`、`0002.png` …，再輸入 `/VMap demo`。
- 軟連結（symbolic link）可正常播放（ffmpeg 會解析到目標檔案）。

---

## 設定檔（`run/VideoMap/config.properties`）

修改後在遊戲內 `/VMap reload` 即可生效，不必重開伺服器。
設定檔支援行內 `#` 註解。

| 設定 | 預設 | 說明 |
|---|---|---|
| `fps` | `20` | 每秒幀數（1～20）；建議 `10` 兼顧流暢與頻寬 |
| `loop` | `true` | 是否循環播放 |
| `max-frames` | `0` | 最多播放幀數（`0` = 無限） |
| `distance` | `3.0` | 牆離玩家的距離（格） |
| `brightness` | `1.0` | 亮度倍率（0.5～2.0） |
| `min-brightness` | `0.04` | 低於此亮度視為黑色（0～0.9） |
| `saturation` | `0.8` | 飽和度（0.0～3.0）；降低可避免鮮色跳色 |
| `map-columns` | `30` | 欄數（30 × 128 = 3840） |
| `map-rows` | `17` | 列數（17 × 128 = 2176 ≈ 2160） |
| `invisible-frames` | `true` | 隱形展示框（只顯示地圖） |
| `floating-frames` | `true` | 浮空固定框（不需背板、不掉落） |
| `backing-block` | `air` | `floating-frames=false` 時的背板方塊 |
| `dither-strength` | `12` | 抖色強度（0～128，0=關閉）；建議 `2` 較柔和 |
| `max-screens` | `4` | 同時最多畫面數（超過時會停止其中一個既有畫面） |
| `ffmpeg` | 空 | 留空 = 自動尋找 |

---

## 實作原理

1. **解碼**：ffmpeg 將影片縮放到 960 × 540 的 RGB24，透過 pipe 輸出
   （使用 960 × 540 是因為實測 Windows 從 pipe 讀 4K 幀 25 MB 很慢，
   1.5 MB 的幀讀取飛快；Java 端再放大到 4K 地圖網格）。
   支援 CUDA 硬體解碼（`-hwaccel cuda`），緩衝區重複使用避免 GC 停頓。
2. **地圖牆**：用 Mixin 把展示框設為 `fixed`（浮空不掉落）與 invisible，
   並用 `GlowItemFrame` 讓地圖全亮度渲染（不受環境光影響）。
3. **標準 64 色路徑**：8-bit/通道查找表將 RGB 轉成最接近的地圖色碼
   （線性光感知距離），加上抖色與飽和度調整；每格透過
   `ClientboundMapItemDataPacket` 傳送 128 × 128 地圖資料（只送有變化的格子）。
4. **全彩路徑（客戶端有裝 mod）**：
   - 伺服器每幀額外送一個自訂 payload `videomap:fullframe`
     （`baseMapId`、欄列數、960 × 540 RGB24，約 1.5 MB，`registerLarge`），
     只送給有裝 mod 的玩家，**不再對他們送 64 色地圖封包**。
   - 客戶端在背景執行緒取樣成 510 張 128 × 128 RGBA（direct ByteBuffer、
     雙緩衝、只重算來源區域有變化的地圖），主執行緒只對變化的地圖呼叫
     `MapTextureManager.update()`。
   - Mixin 攔截 `MapTextureManager$MapInstance.updateTextureIfNeeded()`，
     直接上傳 RGBA 紋理並略過 vanilla 的 64 色轉換與 `NativeImage`/`setPixel`：
     - 26.4+：`TextureResources` → `CommandEncoder.writeToTexture`
     - 26.1～26.3：`DynamicTexture` → 直接寫入 `NativeImage` 記憶體後 `upload()`
     - 版本差異以 reflection 處理，沒有全彩資料時自動 fallback 回 vanilla。

---

## 疑難排解

### 畫面沒出現
- 確認影片不是 0 KB（軟連結本身顯示 0 KB 是正常的，用 `/VMap list` 看得到即可）。
- 執行 `/VMap demo` 測試內附的計時器影片。
- 檢查伺服器 console 有沒有 ffmpeg 錯誤。

### 顏色只有 64 色
- 客戶端沒有安裝 VideoMap，或伺服器與客戶端版本不一致。
- 把對應版本的 jar 放進客戶端 `mods/` 後重新啟動遊戲。

### 播放約 1～2 分鐘就中斷（`Timed out`）
- 通常是頻寬或客戶端主執行緒過載，keep-alive 來不及回應。
- 降低 `fps`（例如 10 → 5）、確認伺服器上傳頻寬足夠
  （全彩每幀約 1.5 MB，10 fps ≈ 15 MB/s）。
- 客戶端可在 JVM 參數加 `-XX:+UseZGC` 減少 GC 停頓。

### 颜色偏暗/偏亮
- 使用 `GlowItemFrame`，地圖應全亮度；若仍偏色，檢查客戶端 shader
  （Euphoria Patcher 需要 ComplementaryShaders r5.10.1）。

### 地圖牆是斜的
- 請朝正北/南/東/西（而非对角）再下 `/VMap`，展示框只能四個方向。

### 舊框沒清除
- 執行 `/VMap clean` 清除附近殘留的地圖展示框。

---

## 授權

MIT
