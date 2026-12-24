# 蠶寶大冒險

給小朋友玩的原創動作遊戲。蠶蛾寶寶在布料做成的小鎮吐絲黏住房子盪來盪去，
包住打結的毛線怪，再拉抱枕丟牠們。共三關，最後一關有毛線大王。
遊戲本體是 `app/src/main/assets/index.html`，Android 版用 WebView 包起來。

## 發佈新版（build release）

1. **先放 key**：Settings → Secrets and variables → Actions，需要這 4 個：
   `KEYSTORE_BASE64`、`KEYSTORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD`
   （沒放的話，workflow 第一步就會停下來並提醒你）
2. 打標籤：`git tag v1.0.1 && git push origin v1.0.1`
3. Actions 會建置簽章 APK、發佈 release，並**自動刪除所有舊 release 與舊 tag，只留最新一個**。
