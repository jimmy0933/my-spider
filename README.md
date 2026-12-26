# 蠶寶大冒險

給小朋友玩的原創動作遊戲。蠶蛾寶寶在布料做成的小鎮吐絲黏住房子盪來盪去，
包住打結的毛線怪，再拉抱枕丟牠們。共三關，最後一關有毛線大王。
畫面用 three.js 即時 3D 繪製，全部檔案都包在 APK 裡，不需要網路。

遊戲在 `app/src/main/assets/`，Android 版用 WebView 包起來：

- `index.html` 選單、按鈕和樣式；`main.js` 輸入和主迴圈
- `logic.js` 關卡、物理、怪獸、聲音；`view.js` 3D 畫面
- `font.css` 只含遊戲用到的字，改了文字要重新產生（字型 Huninn，OFL-1.1）
- `three.min.js` three.js r159（MIT，授權見 `three.LICENSE.txt`）

## 發佈新版（build release）

1. **先放 key**：Settings → Secrets and variables → Actions，需要這 4 個：
   `KEYSTORE_BASE64`、`KEYSTORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD`
   （沒放的話，workflow 第一步就會停下來並提醒你）
2. 打標籤：`git tag v1.0.1 && git push origin v1.0.1`
3. Actions 會建置簽章 APK、發佈 release，並**自動刪除所有舊 release 與舊 tag，只留最新一個**。
