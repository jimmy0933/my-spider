# 蜘蛛人 3D：台北市中山區

原生 Android 3D 擺盪遊戲（Java + Google Filament 1.70.0），給自家小朋友玩，不上架。
場景是真實的整個台北市中山區（約 13.9 平方公里，含圓山、大直、基隆河與松山機場）：建築輪廓、街道、高架路來自 OpenStreetMap，OSM 沒畫的房子用 Overture Maps 的衛星辨識輪廓補上，招牌是 Overture Maps／OSM 上的真實店名，約 1,100 棟的樓高採用臺北市建築執照的樓層數。

連上網路時，屋頂、公園和山坡會貼上內政部國土測繪中心的真實空拍影像（遊戲中即時取得，不包在 App 裡；用行動網路時只抓較粗的層級）。沒有網路時改用畫好的顏色，照樣能玩。

## 程式（`app/src/main/java/com/jimmy/spider/`）

- `MainActivity.java`：載入畫面、分段載入、生命週期
- `game/CityMap.java`：真實地圖資料、碰撞查詢、射線
- `game/CityWorld.java`：擺盪、飛躍、爬牆、光環、車流、行人
- `filament/CityTiles.java`：在背景讀取城市區塊（480 公尺一格，靠近才載入精細版）
- `filament/FilamentCityRenderer.java`：渲染、近距離細節切換、自動降畫質
- `ui/HudOverlayView.java`、`ui/LoadingView.java`：介面、設定畫面

設定（起始位置、畫面品質、聲音、空拍地面）與進度存在手機的 SharedPreferences：遊玩中每 10 秒、暫停、離開時自動存，標題畫面按「繼續上次」接著玩。

## 重新產生城市

```
pip install shapely mapbox_earcut numpy scipy pillow opencv-python-headless pyarrow fonttools
python3 tools/city/build_city.py <資料夾> app/src/main/assets/city
python3 tools/city/make_textures.py app/src/main/assets/textures
python3 tools/city/photo_tex.py app/src/main/assets/textures     # 實拍外牆與店面，要接在上一行後面
python3 tools/city/make_tree.py app/src/main/assets/models/tree.glb      # 行道樹與綠籬葉片
matc -p mobile -a opengl -a vulkan -o app/src/main/assets/materials/<名稱>.filamat tools/materials/<名稱>.mat
```

資料夾裡要有：

- `osm.xml`：Overpass API，範圍 25.036,121.500,25.104,121.574 內的 way、node、multipolygon 與中山區行政界線（`out body qt`）
- `floors.json`（可省略）：真實樓層數，`python3 tools/city/floors.py <執照套繪圖 shp，不含副檔名> <資料夾>/floors.json`
- `places.parquet`、`buildings.parquet`：Overture Maps 2026-12-16.0 同範圍的店家與建築
- `N25E121.hgt.gz`：AWS Terrain Tiles（elevation-tiles-prod）的高程

`streets.py` 放紅綠燈、公車站（OSM 真實站位）、機車停等區、標線型人行道等街道設施。
`signs.py` 負責整理店名、挑掉不適合小朋友的店、把招牌掛到最近的臨街外牆；沒有店家資料的牆面不會編造店名。
產出 `world.bin`（碰撞、路網、地形、河面）、`lod.bin`（全區遠景）、`t_*_*.bin`（精細區塊）、`glyphs.bin`（招牌字）。

`veil.bin` 是空拍影像被打馬賽克（機場、管制區）的範圍，用 `python3 tools/city/veil.py app/src/main/assets/city/veil.bin` 產生；只有 0/1 格子，不含影像。
`matc` 版本要跟 Filament 一樣是 1.70.0。
地圖沒畫到的房子，先用建照套繪圖補（`tools/city/infill.py`），再補上對照空拍找到、地圖卻沒有的屋頂；樓高依隔壁推估，不是實際測繪。`land.json` 是比對結果（方正的房屋輪廓與綠地輪廓，不含影像）。`arcade.py` 做騎樓，`paint.py` 做路面文字與空地圍籬。`landmarks_street.py` 依 OpenStreetMap 的真實位置放 YouBike 站與捷運出入口，並放店門口立牌。`widths.py` 依兩側建築的實際距離推算每段路寬（地圖上的車道數常標錯），`special.py` 是手工加細節的地點。招牌用到思源黑體／宋體、全字庫正楷體與 justfont 粉圓，建城市時以環境變數 `HUNINN=<粉圓字型路徑>` 指定粉圓。

沒有高度資料的建築用樓層數或類型估算；外牆照片取自台北街頭的真實大樓與公寓，但不是每一棟自己的照片；店家位置以地圖資料為準，可能缺漏或過時。

`archive/newyork/` 是 v7 紐約版的素材，不會打包進 App。

## 素材來源

- 地圖資料 © OpenStreetMap contributors（ODbL 1.0，https://www.openstreetmap.org/copyright ）
- 店家與補充建築：Overture Maps Foundation（CDLA-Permissive-2.0、ODbL 等，https://docs.overturemaps.org/attribution/ ）
- 地形：AWS Terrain Tiles（SRTM 等公開高程資料）
- 空拍影像：內政部國土測繪中心「正射影像（通用版）」WMTS（https://maps.nlsc.gov.tw/ ），只在遊戲中連線顯示；repo 與 APK 都不含影像
- 樓層數：臺北市建築管理工程處「臺北市建築執照套繪圖」（https://data.gov.tw/dataset/151936 ，政府資料開放授權條款第1版）
- 街景照片（Wikimedia Commons，已裁切、校正透視與調整明暗，裁切後的圖在 `tools/city/src/photo/`）：
  - Supanut Arunoprayote，[Buildings in Zhongshan District 07.23 (2)](https://commons.wikimedia.org/wiki/File:Buildings_in_Zhongshan_District_07.23_(2).jpg)，[CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)（`mustard`、`grey` 兩面外牆）
  - Supanut Arunoprayote，[Buildings in Zhongshan District 07.23](https://commons.wikimedia.org/wiki/File:Buildings_in_Zhongshan_District_07.23.jpg)，[CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)（`hotel0` 褐磚外牆）
  - DONGIE 829 EFUOA，`TW 台灣 Taiwan 台北 Taipei 中山區 Zhongshan 建國北路 Jianguo North Road March 2024 R12S 03.jpg`，CC0
  - DONGIE 829 EFUOA，`TW 台灣 Taiwan 台北 Taipei 中山區 Zhongshan 建國北路 Jianguo North Road March 2024 R12S 25 Helix 合聯汽車服務中心.jpg`，CC0
  - DONGIE 829 EFUOA，`TW 台灣 Taiwan 台北 Taipei 中山區 Zhongshan 松江路 Songjiang Road March 2024 R12S 39.jpg`，CC0
  - DONGIE 829 EFUOA，`TW 台灣 Taiwan 台北 Taipei 中山區 Zhongshan 南京東路 Nanjing East Road morning March 2024 R12S 115.jpg`，CC0
  - DONGIE 829 EFUOA，`TW 台灣 Taiwan 台北 Taipei 中山區 Zhongshan 建國北路 Jianguo North Road March 2024 R12S 22.jpg`，CC0
  - DONGIE 829 EFUOA，`TW 台灣 Taiwan 台北 Taipei 中山區 Zhongshan 松江路 Songjiang Road March 2024 R12S 14.jpg`，CC0
  - DONGIE 829 EFUOA，`TW 台灣 Taiwan 台北 Taipei 中山區 Zhongshan 松江路 Songjiang Road March 2024 R12S 19.jpg`，CC0
  - DONGIE 829 EFUOA，`TW 台灣 Taiwan 台北 Taipei 中山區 Zhongshan 松江路 Songjiang Road March 2024 R12S 25.jpg`，CC0
  - Ounfs Robmmy 238，`TW 台灣 Taiwan 台北 Taipei 遼寧街 Liaoning Street shop beverage March 2024 R12S 10.jpg`，CC0
  - MAm ROFOW 022，`TW 台灣 Taiwan 台北 Taipei 大安區 Da'An 永康街 Yongkang Street March 2024 R12S 629.jpg`，CC0
  - MAm ROFOW 022，`TW 台灣 Taiwan 台北 Taipei 大安區 Da'An 永康街 Yongkang Street clothing shop March 2024 R12S 600.jpg`，CC0
  - MAm ROFOW 022，`TW 台灣 Taiwan 台北 Taipei 大安區 Da'An 永康街 Yongkang Street clothing shop March 2024 R12S 610.jpg`，CC0
  - MAm ROFOW 022，`TW 台灣 Taiwan 台北 Taipei 大安區 Da'An 永康街 Yongkang Street morning March 2024 R12S 107.jpg`，CC0
  - MAm ROFOW 022，`TW 台灣 Taiwan 台北 Taipei 大安區 Da'An 永康街 Yongkang Street morning March 2024 R12S 110.jpg`，CC0
  - MAm ROFOW 022，`TW 台灣 Taiwan 台北 Taipei 大安區 Da'An 永康街 Yongkang Street morning March 2024 R12S 112.jpg`，CC0
  - MAm ROFOW 022，`TW 台灣 Taiwan 台北 Taipei 大安區 Da'An 麗水街 Lishui Street shop 東門西服店 Tailor March 2024 R12S 01.jpg`，CC0
  - MAm ROFOW 022，`TW 台灣 Taiwan 台北 Taipei 永康街 YongKang Street shop 富麗華不動產 real estate agent March 2024 R12S 01.jpg`，CC0
  - MAm ROFOW 022，`TW 台灣 Taiwan 台北 Taipei 永康街 YongKang Street shop 蝦皮店 March 2024 R12S.jpg`，CC0
  - 新增店面（同系列台北街頭照片，CC0，檔名含 `R12S`）：永康街 `台灣一品 noodle shop`、`shop 蝦皮店`、`Yongkang Street morning` 系列、遼寧街 `bakery shop morning`與 `s_*.jpg` 其餘裁切，由 `tools/city/src/shops_crop.py` 產生
- 招牌字型：Noto Sans/Serif CJK（SIL OFL 1.1）、全字庫正楷體（政府資料開放授權條款／OFL）、jf open 粉圓（SIL OFL 1.1）
- 店名與品牌屬於各店家所有，招牌只用文字與配色表現，位置依地圖資料
- 行人：Microsoft Rocketbox Avatar Library（MIT，© 2020 Microsoft，授權全文在 `tools/people/LICENSE-rocketbox.txt`），由 `tools/people/convert.js` 減面與合併貼圖
- 水泥、柏油、樹皮、葉片：ambientCG Concrete034、Asphalt031、Asphalt026C、Bark007、LeafSet005、LeafSet023（CC0）
- Google Filament 1.70.0：Apache-2.0
- HDRI 天空：Poly Haven (CC0)
- 車輛基底模型：`kayquer/scitizia-frota-64` (CC0-1.0)，`tools/vehicles/civil.py` 改成一般市區車輛，公車為自製
- 人形基底網格：three.js `Xbot.glb` (MIT)、Khronos `CesiumMan.glb` (CC BY 4.0)

## 發佈新版

1. 先確認 repo 已設定 4 個簽章 secrets（缺少時 workflow 會停下並提醒）。
2. 在 GitHub Actions 執行 release workflow，輸入版號（例如 `v8.10.0`）；只會保留最新的 release。
