# 蜘蛛人 3D（Native Google Filament PBR）

純原生 Android 電影寫實級 3D 開放城市蜘蛛人動作遊戲（零 WebView、Java + **Google Filament 1.70.0** C++/Vulkan/OpenGL ES 3.0 PBR 引擎 + 原生 `AudioTrack` 音效引擎）。
內建完整 360° HDRI 環境光源、真實 `.glb` 3D 模型與動作捕捉骨骼動畫，無需連網即可在曼哈頓摩天大樓之間自由射絲擺盪、鎖定屋頂飛躍（Web-Zip）、飛簷走壁，街道上並有真實車流與漫步市民。

## 原生架構（`app/src/main/java/com/jimmy/spider/`）

- `MainActivity.java`：全螢幕橫向沉浸式 Activity，整合 `SurfaceView` + Google Filament `UiHelper` / `Choreographer` 渲染迴圈
- `filament/FilamentCityRenderer.java`：Google Filament 1.70.0 PBR 渲染器：
  - **360° HDRI IBL 與天空盒**（`assets/envs/{day,sunset,night}_{ibl,skybox}.ktx`）
  - **3-Cascade 2048px 動態軟陰影（CSM）** + 螢幕空間接觸陰影
  - **SSAO 環境光遮蔽** + **4x MSAA + FXAA** + **Temporal Dithering** + **HDR Bloom** + **ACES 色調映射** + **高度大氣霧**
  - **動態點光源**：夜間英雄補光與最近 NYPD 警車紅藍閃爍警示燈
- `filament/FilamentMeshBuilder.java`：使用 `MathUtils.packTangentFrame` 封裝 `NORMALIZED SHORT4` 切線四元數的靜態 3D 建築與橋樑網格建立器
- `filament/CityViewport.java`：解耦 `HudOverlayView` 與底層渲染引擎的視口與射線拾取介面
- `game/CityWorld.java`：3D 城市生成、碰撞、鐘擺擺盪、屋頂飛躍、飛簷走壁與 72 輛車流 / 112 位行人物理模擬
- `game/SoundEngine.java`：原生 `AudioTrack` 即時合成風切聲、射絲 *THWIP!*、飛躍與落地音效
- `ui/HudOverlayView.java`：原生硬體加速 Canvas 戰術儀表、3D 屋頂鎖定準星、虛擬類比搖桿與多點觸控

## 自訂著色器與內建 3D 素材（`app/src/main/assets/`）

- **`materials/*.filamat`**（使用 Filament 1.70.0 `matc` 預編譯 OpenGL + Vulkan 手機版著色器）：
  - `skyscraper_interior.filamat`：摩天樓玻璃帷幕 **3D Analytical Ray-Box Interior Mapping** 室內視差深度與夜間燈光
  - `ground_pbr.filamat`：街廓標線結合世界座標重複掃描柏油微細節（`asphalt_02`）與濕地水窪倒影
  - `pbr_standard.filamat`、`water_pbr.filamat`、`emissive_fx.filamat`
- **`models/*.glb`**（預打包自包含二進位 glTF 2.0 模型）：
  - `spiderman.glb`：49k+ 三角面連續蒙皮網格、70 根骨骼、紅藍戰衣與凸起蛛網法線/金粗/Clearcoat 貼圖、立體杏仁眼與 9 套動畫（`idle`/`walk`/`run`/`crouch_hero`/`swing_r`/`swing_l`/`web_zip`/`air_dive`/`flip`），蛛絲即時綁定手腕世界座標
  - `car_{sedan,taxi,suv,police,bus,truck}.glb`：真實 3D Clearcoat 車漆車輛（含旋轉車輪、紐約黃色計程車頂燈、NYPD 紅藍警燈與發光頭尾燈）
  - `ped_{0..3}.glb`：4 款不同服裝的動作捕捉行走平民路人
  - `tree.glb`、`street_lamp.glb`、`hydrant.glb`、`trash_can.glb`、`bench.glb`：都會街道有機路樹與攝影測量街景道具

## 授權與素材來源（100% 免費開源）

- **Google Filament 1.70.0**：Apache-2.0
- **HDRI 天空、`asphalt_02` 柏油貼圖、街景道具（消防栓 / 垃圾桶 / 街燈 / 長椅 / 樹皮葉片貼圖）**：Poly Haven (CC0)
- **3D 車輛基底模型**：`kayquer/scitizia-frota-64` (CC0-1.0)
- **動作捕捉人形基底網格**：`mrdoob/three.js` `Xbot.glb` (MIT) & Khronos `CesiumMan.glb` (CC BY 4.0)

## 發佈新版（build release）

1. 打標籤：`git tag v7.0.0 && git push origin v7.0.0`
2. GitHub Actions 會自動建置簽章 APK、發佈 release，並只保留最新一個版本。
