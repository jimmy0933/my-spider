# 蜘蛛人 3D：台北市中山區

原生 Android 3D 擺盪遊戲（Java + Google Filament 1.70.0），給自家小朋友玩，不上架。
場景是真實的台北市中山區（約 1.44 公里見方）：建築輪廓、街道、高架路都來自 OpenStreetMap，遠景有台北 101、圓山大飯店、美麗華摩天輪與陽明山。

## 程式（`app/src/main/java/com/jimmy/spider/`）

- `MainActivity.java`：載入畫面、分段載入、生命週期
- `game/CityMap.java`：真實地圖資料、碰撞查詢、射線
- `game/CityWorld.java`：擺盪、飛躍、爬牆、光環、車流、行人
- `filament/FilamentCityRenderer.java`：渲染、近距離細節切換、自動降畫質
- `ui/HudOverlayView.java`、`ui/LoadingView.java`：介面

## 重新產生城市

```
pip install shapely mapbox_earcut numpy pillow
python3 tools/city/build_city.py <放 OSM *.xml 的資料夾> app/src/main/assets/city
python3 tools/city/make_textures.py app/src/main/assets/textures
matc -p mobile -a opengl -a vulkan -o app/src/main/assets/materials/<名稱>.filamat tools/materials/<名稱>.mat
```

`*.xml` 從 OpenStreetMap API 的 `/api/0.6/map?bbox=` 下載，範圍 121.5200,25.0490 到 121.5372,25.0646（切成 3x3 塊）。`matc` 版本要跟 Filament 一樣是 1.70.0。
沒有高度資料的建築用樓層數或類型估算；外牆與店名是示意，不是實景。

`archive/newyork/` 是 v7 紐約版的素材，不會打包進 App。

## 素材來源

- 地圖資料 © OpenStreetMap contributors（ODbL 1.0，https://www.openstreetmap.org/copyright ）
- Google Filament 1.70.0：Apache-2.0
- HDRI 天空、柏油貼圖、樹皮葉片貼圖：Poly Haven (CC0)
- 車輛基底模型：`kayquer/scitizia-frota-64` (CC0-1.0)
- 人形基底網格：three.js `Xbot.glb` (MIT)、Khronos `CesiumMan.glb` (CC BY 4.0)

## 發佈新版

1. 先確認 repo 已設定 4 個簽章 secrets（缺少時 workflow 會停下並提醒）。
2. 在 GitHub Actions 執行 release workflow，輸入版號（例如 `v8.0.0`）；只會保留最新的 release。
