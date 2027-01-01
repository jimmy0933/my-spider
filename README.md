# 蜘蛛人 3D（Skyline Web-Swinger）

寫實風格 3D 開放城市蜘蛛人動作遊戲。在摩天大樓林立的 3D 寫實都市中，自由向不同建築物發射蛛絲擺盪、鎖定高樓屋頂射絲飛躍（Web-Zip）、沿著玻璃帷幕飛簷走壁，穿梭於晨光、夕陽與霓虹夜城。

畫面使用 three.js r159 即時 3D PBR 渲染（即時陰影、環境反射貼圖、程式化高解析建築與戰衣貼圖），全部檔案內建於 APK 裡，無須網路即可遊玩。

## 專案結構

遊戲位於 `app/src/main/assets/`，Android 版以全螢幕橫向 WebView 封裝：

- `index.html`：寫實戰術風格選單、3D 鎖定準星、速度/高度儀表 HUD 與觸控操作介面
- `logic.js`：全 3D 城市區塊生成、建築碰撞、3D 鐘擺射絲擺盪物理、屋頂鎖定飛躍、飛簷走壁、任務檢查點與程式化音效
- `view.js`：Three.js r159 寫實 3D 渲染引擎（摩天大樓 PBR 材質、關節骨架蜘蛛人角色、動態天空與環境反光、車流、蛛絲與風速特效）
- `main.js`：攝影機軌道控制、觸控搖桿、點擊建物直接射絲、鍵盤/滑鼠輸入與主迴圈
- `three.min.js`：three.js r159（MIT 授權，見 `three.LICENSE.txt`）

## 操作方式

- **手機觸控**：左側虛擬搖桿移動、拖曳畫面旋轉視角、**按住建築物**直接對該點射絲擺盪，或使用右側「擺盪」、「飛躍」、「跳躍」按鈕。
- **電腦鍵盤 / 滑鼠**：`WASD` / 方向鍵移動、滑鼠拖曳旋轉視角、**左鍵按住建築物**射絲擺盪、`Shift` / 右鍵自動對前方高樓射絲擺盪、`E` / `K` 鎖定屋頂射絲飛躍、`Space` 跳躍 / 擺盪加速彈射、`P` / `Esc` 暫停。

## 發佈新版（build release）

1. **先放 key**：Settings → Secrets and variables → Actions，需要這 4 個：
   `KEYSTORE_BASE64`、`KEYSTORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD`
2. 打標籤：`git tag v2.0.0 && git push origin v2.0.0`
3. Actions 會建置簽章 APK、發佈 release，並自動刪除所有舊 release 與舊 tag，只留最新一個。
