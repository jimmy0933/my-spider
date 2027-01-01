# 蜘蛛人 3D（Native OpenGL ES 3.0）

純原生 Android 寫實 3D 開放城市蜘蛛人動作遊戲（零 WebView、純 Java + OpenGL ES 3.0 + 原生 `AudioTrack` 音效引擎）。
在摩天大樓林立的寫實都市中，自由對不同建築物射絲擺盪、鎖定高樓屋頂射絲飛躍（Web-Zip）、沿著玻璃帷幕飛簷走壁，街道上並有行駛中的寫實車流（含紐約計程車）與漫步人行道的市民路人。

## 原生架構（`app/src/main/java/com/jimmy/spider/`）

- `MainActivity.java`：全螢幕橫向沉浸式 Activity，啟用 4x MSAA 硬體抗鋸齒 OpenGL ES 3.0 `GLSurfaceView`
- `gl/ShaderProgram.java`：GLSL 300 es PBR 菲涅爾天空反射、2048px PCF 軟陰影貼圖、ACES 色調映射、高度大氣霧與動態雲層星空 Shader
- `gl/TextureFactory.java`：原生高解析（512×512）程式化 PBR 貼圖（玻璃帷幕與夜間發光窗、石材/紅磚立面、柏油路面與斑馬線、經典紅藍蜘蛛人放射狀面罩與前後蜘蛛戰衣）
- `gl/Mesh.java`：OpenGL ES 3.0 VAO/VBO 幾何模型建構器（真實比例 UV 建築、雕塑人頭、V 型運動員軀幹、立體杏仁眼與五指手掌）
- `gl/SpiderManRig.java`：經典蜘蛛人關節骨架與平滑阻尼混合動畫系統（落地緩衝、奔跑過彎傾角、流暢鐘擺擺盪與空翻）
- `gl/CityRenderer.java`：雙 Pass（陰影貼圖 + PBR 主場景）原生 3D 渲染器，繪製百棟摩天大樓、64 輛多部件車輛與 96 位行走路人
- `game/CityWorld.java`：3D 城市生成、碰撞、鐘擺擺盪、屋頂飛躍、飛簷走壁與車流/行人模擬
- `game/SoundEngine.java`：原生 `AudioTrack` 即時合成風切聲、射絲 *THWIP!*、飛躍與落地音效
- `ui/HudOverlayView.java`：原生硬體加速 Canvas 戰術儀表、3D 屋頂鎖定準星、虛擬類比搖桿與多點觸控

## 發佈新版（build release）

1. 打標籤：`git tag v5.0.0 && git push origin v5.0.0`
2. GitHub Actions 會自動建置簽章 APK、發佈 release，並只保留最新一個版本。
