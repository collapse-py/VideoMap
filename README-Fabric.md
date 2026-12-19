# VideoMap — Fabric 模組

把 `VideoMap` 資料夾裡的影片解碼後，**在玩家正前方用 30 × 17 = 510 個展示框
（每格一張 128 × 128 像素的地圖）拼出 3840 × 2160（4K）畫面**並即時播放。

## 編譯

目標：**Minecraft 26.4** + Fabric Loader 0.20.1 + Fabric API 0.169.4+26.4。
需要 **Java 25+**（26.4 要求 Java 25）與 Gradle 9.8+（專案附 wrapper）。

```bat
gradlew.bat build
```

輸出：`build/libs/videomap-1.0.0.jar`

## 安裝

1. 伺服器安裝 Fabric Loader（0.20.1+）與 Fabric API（0.169.4+26.4）。
2. 把 `build/libs/videomap-1.0.0.jar` 放進伺服器的 `mods/`。
3. 把 `VideoMap` 資料夾放在伺服器根目錄（和 `server.jar` 同層）。
4. 開機後在遊戲內輸入 `/VMap list` 確認檔案有被抓到。

## 指令

| 指令 | 說明 |
|---|---|
| `/VMap <檔名>` | 在施法者正前方架設地圖牆並播放（檔名不含副檔名） |
| `/VMap stop` | 停止自己的畫面，並把被覆蓋的方塊還原、移除展示框 |
| `/VMap clean` | 清除附近舊版本留下的地圖展示框 |
| `/VMap list` | 列出 `VideoMap` 裡可用的檔案 |
| `/VMap reload` | 停止所有畫面並重新載入 `config.properties` |

## 影片來源

- MP4 / MOV / WebM / MKV / AVI / M2TS / GIF / PNG / JPG / BMP 皆可（由 ffmpeg 解碼）。
- 也可建立子資料夾 `VideoMap/demo/`，放入 `0001.png`、`0002.png` …，再輸入 `/VMap demo`。
- `ffmpeg.exe` 可放在 `VideoMap` 資料夾，或安裝到系統 PATH，
  也可在 `config.properties` 用 `ffmpeg=` 指定絕對路徑。

## 設定檔（`VideoMap/config.properties`）

沿用原有設定，並新增：

```properties
map-columns=30        # 地圖欄數（30 × 128 = 3840）
map-rows=17           # 地圖列數（17 × 128 = 2176 格，對應 4K 的 2160 像素）
backing-block=air              # floating-frames=false 時才會用到的背板方塊
invisible-frames=true  # true = 隱形展示框（只顯示地圖，看不到框邊）
floating-frames=true   # true = 固定展示框，不需要背板也不會掉落（浮空）
dither-strength=12     # 抖色強度（0=關閉，建議 12～40；暗部自動不抖色以免噪點）
ffmpeg=               # 留空 = 自動尋找
```

> ffmpeg 會先把影片縮放到精確的 3840 × 2160，再依地圖網格取樣；
> 即使 `map-columns` / `map-rows` 改了，來源仍是 4K。

## 效能提醒

- 每張 128 × 128 地圖每幀都要送一個約 16 KB 的封包；510 張 × 10 fps ≈ **85 MB/s**。
- 建議先從 `fps=2` 或 `fps=4` 試起，確認客戶端與網路順暢後再提高。
- 地圖牆高 17 格，建議把 `distance` 提高到 20 以上並往後退，才能一次看完整面牆。
- 播放時會暫時覆蓋 510 個方塊並生成 510 個展示框；`/VMap stop` 或伺服器關閉時會自動還原。
