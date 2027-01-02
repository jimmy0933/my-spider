package com.jimmy.spider.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

import com.jimmy.spider.filament.CityViewport;
import com.jimmy.spider.game.CityWorld;

import java.io.InputStream;

/**
 * 原生 Android 硬體加速 Canvas HUD 與多點觸控介面：
 * 標題主選單（三時段實景卡片）、戰術儀表板、3D 屋頂鎖定準星、虛擬搖桿、動作按鈕與直覺點擊大樓射絲。
 */
public final class HudOverlayView extends View {
    public interface Actions {
        void onStartLevel(int lv);
        void onGoHome();
        void onToggleMute();
        void onPauseGame();
        void onResumeGame();
        boolean isMuted();
        /** 標題畫面「繼續上次」下方的說明；沒有存檔時是 null */
        String continueLabel();
        void onContinue();
        /** 設定：每一列是 {名稱, 目前的值} */
        String[][] settings();
        void changeSetting(int row, int dir);
        /** 把現在的位置設成出發地點 */
        void onSetStartHere();
        /** 清除存檔與最高分 */
        void onClearSave();
    }

    private final CityWorld world;
    private final CityViewport renderer;
    private final Actions actions;
    private final float dp;

    private final Bitmap[] lvThumbs = new Bitmap[3];
    private final Paint pFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pText = new Paint(Paint.ANTI_ALIAS_FLAG);

    // 即時 HUD 狀態
    private volatile int speedKmh, altM, ringsGot, goal = 8, score, combo;
    private volatile boolean hasZip;
    private volatile float zipX, zipY;
    private final android.graphics.Path arrow = new android.graphics.Path();
    private String toastMsg = "";
    private long toastUntil = 0L;
    private boolean showHelp = false, showSettings = false, confirmClear = false;

    // 介面按鈕熱區
    private final RectF[] lvCardRects = {new RectF(), new RectF(), new RectF()};
    private final RectF btnMuteRect = new RectF();
    private final RectF btnHelpRect = new RectF();
    private final RectF btnPauseRect = new RectF();
    private final RectF modalBtn1 = new RectF();
    private final RectF modalBtn2 = new RectF();
    private final RectF modalBtn3 = new RectF();
    private final RectF btnContinueRect = new RectF();
    private final RectF[] setPrev = {new RectF(), new RectF(), new RectF(), new RectF()}, setNext = {new RectF(), new RectF(), new RectF(), new RectF()};

    // 遊戲操控熱區
    private float joyCx, joyCy, joyR, joyKnobX, joyKnobY;
    private int joyPtrId = -1;
    private float swingCx, swingCy, swingR;
    private float zipCx, zipCy, zipR;
    private float jumpCx, jumpCy, jumpR;
    private int swingBtnPtrId = -1;
    private boolean zipBtnPressed, jumpBtnPressed;

    // 畫布拖曳轉視角 / 直接點擊大樓射絲
    private int camPtrId = -1;
    private float camLastX, camLastY;
    private boolean camSwung = false;

    public HudOverlayView(Context ctx, CityWorld world, CityViewport renderer, Actions actions) {
        super(ctx);
        this.world = world;
        this.renderer = renderer;
        this.actions = actions;
        this.dp = ctx.getResources().getDisplayMetrics().density;

        pStroke.setStyle(Paint.Style.STROKE);
        pText.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));

        for (int i = 0; i < 3; i++) {
            try (InputStream is = ctx.getAssets().open("lv" + i + ".jpg")) {
                lvThumbs[i] = BitmapFactory.decodeStream(is);
            } catch (Throwable ignored) {}
        }
    }

    public void updateTelemetry(int spd, int alt, int rings, int goal, int score, int combo,
                                boolean hasZip, float zx, float zy) {
        this.speedKmh = spd;
        this.altM = alt;
        this.ringsGot = rings;
        this.goal = goal;
        this.score = score;
        this.combo = combo;
        this.hasZip = hasZip;
        this.zipX = zx;
        this.zipY = zy;
        postInvalidate();
    }

    public void showToast(String msg, int ms) {
        this.toastMsg = msg;
        this.toastUntil = System.currentTimeMillis() + ms;
        postInvalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        layoutHotspots(w, h);
    }

    private void layoutHotspots(int w, int h) {
        float pad = 18f * dp;
        float btnSz = 42f * dp;
        btnPauseRect.set(w - pad - btnSz, pad, w - pad, pad + btnSz);
        btnHelpRect.set(btnPauseRect.left - 10f * dp - btnSz, pad, btnPauseRect.left - 10f * dp, pad + btnSz);
        btnMuteRect.set(btnHelpRect.left - 10f * dp - btnSz, pad, btnHelpRect.left - 10f * dp, pad + btnSz);

        // 虛擬搖桿（左下）
        joyR = 54f * dp;
        joyCx = 28f * dp + joyR;
        joyCy = h - 24f * dp - joyR;

        // 右下動作按鍵
        jumpR = 32f * dp;
        swingR = 42f * dp;
        zipR = 32f * dp;
        jumpCx = w - 26f * dp - jumpR;
        jumpCy = h - 24f * dp - jumpR;
        swingCx = jumpCx - jumpR - 14f * dp - swingR;
        swingCy = h - 24f * dp - swingR;
        zipCx = swingCx - swingR - 14f * dp - zipR;
        zipCy = h - 24f * dp - zipR;

        // 標題畫面三張時段卡片
        float cardGap = 12f * dp;
        float maxRowW = Math.min(w * 0.64f, 560f * dp);
        float cardW = (maxRowW - cardGap * 2f) / 3f;
        float cardH = cardW * 0.78f;
        float startX = 28f * dp;
        float startY = h - 24f * dp - cardH;
        for (int i = 0; i < 3; i++) {
            float cx = startX + i * (cardW + cardGap);
            lvCardRects[i].set(cx, startY, cx + cardW, startY + cardH);
        }
        float bx = lvCardRects[2].right + 16f * dp;
        btnContinueRect.set(Math.max(bx, w - pad - 230f * dp), h - 24f * dp - 62f * dp, w - pad, h - 24f * dp);
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;

        int mode = world.mode;
        if (mode == CityWorld.MODE_TITLE) {
            drawTitleScreen(c, w, h);
        } else {
            drawPlayHud(c, w, h);
            if (mode == CityWorld.MODE_PAUSE) {
                drawModal(c, w, h, "巡邏暫停", "進度已經存好了，下次可以按「繼續上次」", "繼續擺盪", "回主選單", "設定");
            } else if (mode == CityWorld.MODE_END) {
                int kmh = Math.round(world.maxSpeed * 3.6f);
                drawModal(c, w, h, "中山區巡邏完成！",
                    "光環 " + ringsGot + " 個，總分 " + score + "，最高時速 " + kmh + " km/h！",
                    "繼續自由擺盪", "回主選單", null);
            }
        }
        if (showSettings) drawSettings(c, w, h);
        if (showHelp) drawHelpModal(c, w, h);
    }

    private void drawTitleScreen(Canvas c, int w, int h) {
        // 電影級暗部漸層遮罩，保留右側蜘蛛人與摩天大樓清晰可見
        pFill.setShader(new LinearGradient(0, 0, w * 0.72f, 0, 0xCC060A12, 0x00060A12, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, pFill);
        pFill.setShader(new LinearGradient(0, h, 0, h * 0.42f, 0xDD060A12, 0x00060A12, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, pFill);
        pFill.setShader(null);

        // 右上角音效與說明按鈕
        drawIconButton(c, btnMuteRect, actions.isMuted() ? "🔇" : "🔊", actions.isMuted() ? 0.5f : 1f);
        drawIconButton(c, btnHelpRect, "?", 1f);
        drawIconButton(c, btnPauseRect, "⚙", 1f);

        String cont = actions.continueLabel();
        if (cont != null) {
            RectF r = btnContinueRect;
            pFill.setColor(0xFFD91D2B);
            c.drawRoundRect(r, 14f * dp, 14f * dp, pFill);
            pText.setTextAlign(Paint.Align.CENTER);
            pText.setTextSize(18f * dp);
            pText.setColor(Color.WHITE);
            c.drawText("▶ 繼續上次", r.centerX(), r.top + 27f * dp, pText);
            pText.setTextSize(11.5f * dp);
            pText.setColor(0xFFFFE4E6);
            c.drawText(fit(cont, r.width() - 16f * dp), r.centerX(), r.bottom - 14f * dp, pText);
        }

        float left = 28f * dp;
        float topCards = lvCardRects[0].top;

        // 標題字標
        pFill.setColor(0xFFE11D2E);
        c.drawRect(left, topCards - 108f * dp, left + 26f * dp, topCards - 105.5f * dp, pFill);
        pText.setTextAlign(Paint.Align.LEFT);
        pText.setTextSize(11.5f * dp);
        pText.setColor(0xFFFDA4AF);
        c.drawText("台北市中山區 · 真實街道", left + 34f * dp, topCards - 103f * dp, pText);

        pText.setTextSize(42f * dp);
        pText.setColor(Color.WHITE);
        c.drawText("蜘蛛人 ", left, topCards - 58f * dp, pText);
        float wSp = pText.measureText("蜘蛛人 ");
        pText.setColor(0xFFF43F5E);
        c.drawText("3D", left + wSp, topCards - 58f * dp, pText);

        pText.setTextSize(13.5f * dp);
        pText.setColor(0xFFCBD5E1);
        c.drawText("從時春詠園盪到行天宮，遠處就是圓山大飯店和台北 101", left, topCards - 24f * dp, pText);

        // 三張時段卡片
        for (int i = 0; i < 3; i++) {
            RectF r = lvCardRects[i];
            pFill.setColor(0xDC0C121E);
            c.drawRoundRect(r, 12f * dp, 12f * dp, pFill);

            if (lvThumbs[i] != null) {
                RectF imgR = new RectF(r.left, r.top, r.right, r.top + r.height() * 0.62f);
                c.save();
                c.clipRect(imgR);
                c.drawBitmap(lvThumbs[i], null, imgR, null);
                pFill.setShader(new LinearGradient(0, imgR.bottom, 0, imgR.top + imgR.height() * 0.3f,
                    0xEE0C121E, 0x000C121E, Shader.TileMode.CLAMP));
                c.drawRect(imgR, pFill);
                pFill.setShader(null);
                c.restore();
            }

            pStroke.setColor(0x38FFFFFF);
            pStroke.setStrokeWidth(1.2f * dp);
            c.drawRoundRect(r, 12f * dp, 12f * dp, pStroke);

            pText.setTextAlign(Paint.Align.LEFT);
            pText.setTextSize(14.5f * dp);
            pText.setColor(Color.WHITE);
            c.drawText(CityWorld.LV_NAME[i], r.left + 10f * dp, r.top + r.height() * 0.77f, pText);

            pText.setTextSize(10.5f * dp);
            pText.setColor(0xFF38BDF8);
            String bestTxt = world.bestScore[i] > 0 ? ("最高 " + world.bestScore[i]) : "立即出發 →";
            c.drawText(bestTxt, r.left + 10f * dp, r.bottom - 10f * dp, pText);
        }
    }

    private void drawPlayHud(Canvas c, int w, int h) {
        // 中央準星微點
        pFill.setColor(0x99FFFFFF);
        c.drawCircle(w * 0.5f, h * 0.5f, 3f * dp, pFill);

        // 3D 屋頂鎖定準星
        if (hasZip) {
            c.save();
            c.translate(zipX, zipY);
            c.rotate(45f);
            float sz = 16f * dp;
            pFill.setColor(0x2238BDF8);
            c.drawRect(-sz, -sz, sz, sz, pFill);
            pStroke.setColor(0xFF38BDF8);
            pStroke.setStrokeWidth(2.2f * dp);
            c.drawRect(-sz, -sz, sz, sz, pStroke);
            c.restore();

            pFill.setColor(0xDD070D18);
            RectF tag = new RectF(zipX - 24f * dp, zipY + 24f * dp, zipX + 24f * dp, zipY + 42f * dp);
            c.drawRoundRect(tag, 4f * dp, 4f * dp, pFill);
            pText.setTextAlign(Paint.Align.CENTER);
            pText.setTextSize(10.5f * dp);
            pText.setColor(0xFF38BDF8);
            c.drawText("飛躍", zipX, tag.bottom - 5f * dp, pText);
        }

        // 左上戰術儀表
        float x = 16f * dp, y = 16f * dp;
        x = drawStatChip(c, x, y, "時速", speedKmh + " km/h", Color.WHITE);
        x = drawStatChip(c, x + 8f * dp, y, "高度", altM + " m", Color.WHITE);
        x = drawStatChip(c, x + 8f * dp, y, "光環", ringsGot + "/" + goal, 0xFF38BDF8);
        x = drawStatChip(c, x + 8f * dp, y, "分數", String.valueOf(score), Color.WHITE);
        if (combo >= 2) {
            drawStatChip(c, x + 8f * dp, y, "連擊", "x" + combo, 0xFFFDA4AF);
        }

        // 所在街道與最近光環的方向
        if (!world.placeName.isEmpty()) drawStatChip(c, 16f * dp, 60f * dp, "現在位置", world.placeName, 0xFFFFE08A);
        if (world.ringDist >= 0f) {
            float ang = CityWorld.angDiff(world.ringAngle, world.camYaw);    // 正值 = 在右邊
            float ax = w * 0.5f, ay = 76f * dp;
            c.save();
            c.translate(ax, ay);
            c.rotate((float) Math.toDegrees(ang));
            arrow.reset();
            arrow.moveTo(0, -17f * dp); arrow.lineTo(12f * dp, 12f * dp); arrow.lineTo(0, 5f * dp); arrow.lineTo(-12f * dp, 12f * dp); arrow.close();
            pFill.setColor(0xFF38D5FF);
            c.drawPath(arrow, pFill);
            pStroke.setColor(0xCC06202E);
            pStroke.setStrokeWidth(1.6f * dp);
            c.drawPath(arrow, pStroke);
            c.restore();
            pText.setTextAlign(Paint.Align.CENTER);
            pText.setTextSize(13f * dp);
            pText.setColor(Color.WHITE);
            pText.setShadowLayer(3f * dp, 0, 0, 0xFF000000);
            c.drawText("光環 " + Math.round(world.ringDist) + " m", ax, ay + 32f * dp, pText);
            pText.clearShadowLayer();
        }

        // 右上工具鍵
        drawIconButton(c, btnMuteRect, actions.isMuted() ? "🔇" : "🔊", actions.isMuted() ? 0.5f : 1f);
        drawIconButton(c, btnHelpRect, "?", 1f);
        drawIconButton(c, btnPauseRect, "❚❚", 1f);

        // Toast 提示
        if (System.currentTimeMillis() < toastUntil && toastMsg != null && !toastMsg.isEmpty()) {
            pText.setTextSize(13.5f * dp);
            float tw = pText.measureText(toastMsg) + 32f * dp;
            RectF tr = new RectF(w * 0.5f - tw * 0.5f, 122f * dp, w * 0.5f + tw * 0.5f, 154f * dp);
            pFill.setColor(0xDC0A101C);
            c.drawRoundRect(tr, 16f * dp, 16f * dp, pFill);
            pStroke.setColor(0x33FFFFFF);
            pStroke.setStrokeWidth(1f * dp);
            c.drawRoundRect(tr, 16f * dp, 16f * dp, pStroke);
            pText.setTextAlign(Paint.Align.CENTER);
            pText.setColor(Color.WHITE);
            c.drawText(toastMsg, w * 0.5f, tr.centerY() + 5f * dp, pText);
        }

        // 左下虛擬搖桿
        pFill.setColor(0x660A101C);
        c.drawCircle(joyCx, joyCy, joyR, pFill);
        pStroke.setColor(0x38FFFFFF);
        pStroke.setStrokeWidth(1.6f * dp);
        c.drawCircle(joyCx, joyCy, joyR, pStroke);
        pFill.setColor(0x78E2E8F0);
        c.drawCircle(joyCx + joyKnobX, joyCy + joyKnobY, 22f * dp, pFill);
        pStroke.setColor(0x99FFFFFF);
        c.drawCircle(joyCx + joyKnobX, joyCy + joyKnobY, 22f * dp, pStroke);

        // 右下動作鍵（飛躍 / 擺盪 / 跳躍）
        drawActionCircle(c, zipCx, zipCy, zipR, "飛躍", hasZip ? 0xCC0E7490 : 0xB80A101C,
            hasZip ? 0xFF38BDF8 : 0x44FFFFFF, zipBtnPressed);
        drawActionCircle(c, swingCx, swingCy, swingR, "擺盪", 0xE6C81E28, 0x66FFFFFF, swingBtnPtrId != -1);
        drawActionCircle(c, jumpCx, jumpCy, jumpR, "跳躍", 0xB80A101C, 0x44FFFFFF, jumpBtnPressed);
    }

    private float drawStatChip(Canvas c, float x, float y, String label, String val, int valCol) {
        pText.setTextSize(10.5f * dp);
        float lw = pText.measureText(label);
        pText.setTextSize(15.5f * dp);
        float vw = pText.measureText(val);
        float w = lw + vw + 26f * dp;
        float h = 36f * dp;
        RectF r = new RectF(x, y, x + w, y + h);
        pFill.setColor(0xB80A101C);
        c.drawRoundRect(r, 9f * dp, 9f * dp, pFill);
        pStroke.setColor(0x28FFFFFF);
        pStroke.setStrokeWidth(1f * dp);
        c.drawRoundRect(r, 9f * dp, 9f * dp, pStroke);

        pText.setTextAlign(Paint.Align.LEFT);
        pText.setTextSize(10.5f * dp);
        pText.setColor(0xFF94A3B8);
        c.drawText(label, x + 10f * dp, y + 22f * dp, pText);
        pText.setTextSize(15.5f * dp);
        pText.setColor(valCol);
        c.drawText(val, x + 16f * dp + lw, y + 23.5f * dp, pText);
        return x + w;
    }

    private void drawIconButton(Canvas c, RectF r, String icon, float alpha) {
        pFill.setColor(0xB80A101C);
        pFill.setAlpha((int) (185 * alpha));
        c.drawRoundRect(r, 10f * dp, 10f * dp, pFill);
        pFill.setAlpha(255);
        pStroke.setColor(0x30FFFFFF);
        pStroke.setStrokeWidth(1f * dp);
        c.drawRoundRect(r, 10f * dp, 10f * dp, pStroke);
        pText.setTextAlign(Paint.Align.CENTER);
        pText.setTextSize(16f * dp);
        pText.setColor(Color.WHITE);
        c.drawText(icon, r.centerX(), r.centerY() + 6f * dp, pText);
    }

    private void drawActionCircle(Canvas c, float cx, float cy, float r, String label, int bg, int border, boolean pressed) {
        float rr = pressed ? r * 0.92f : r;
        pFill.setColor(bg);
        c.drawCircle(cx, cy, rr, pFill);
        pStroke.setColor(border);
        pStroke.setStrokeWidth(1.8f * dp);
        c.drawCircle(cx, cy, rr, pStroke);
        pText.setTextAlign(Paint.Align.CENTER);
        pText.setTextSize(14f * dp);
        pText.setColor(Color.WHITE);
        c.drawText(label, cx, cy + 5f * dp, pText);
    }

    private String fit(String s, float w) {
        if (pText.measureText(s) <= w) return s;
        return s.substring(0, pText.breakText(s, true, w - pText.measureText("…"), null)) + "…";
    }

    private void drawSettings(Canvas c, int w, int h) {
        pFill.setColor(0xC8060A12);
        c.drawRect(0, 0, w, h, pFill);
        boolean playing = world.mode != CityWorld.MODE_TITLE;
        float cw = Math.min(w * 0.9f, 480f * dp), ch = Math.min(h - 16f * dp, 318f * dp);
        RectF card = new RectF((w - cw) * 0.5f, (h - ch) * 0.5f, (w + cw) * 0.5f, (h + ch) * 0.5f);
        pFill.setColor(0xF60C121E);
        c.drawRoundRect(card, 16f * dp, 16f * dp, pFill);
        pStroke.setColor(0x33FFFFFF);
        pStroke.setStrokeWidth(1.2f * dp);
        c.drawRoundRect(card, 16f * dp, 16f * dp, pStroke);
        float l = card.left + 24f * dp, rr = card.right - 24f * dp;
        pText.setTextAlign(Paint.Align.LEFT);
        pText.setTextSize(21f * dp);
        pText.setColor(Color.WHITE);
        c.drawText("設定", l, card.top + 38f * dp, pText);
        pText.setTextSize(11.5f * dp);
        pText.setColor(0xFF94A3B8);
        c.drawText("改了就會自動存起來", l + 56f * dp, card.top + 37f * dp, pText);

        String[][] rows = actions.settings();
        float top = card.top + 54f * dp, rh = (ch - 54f * dp - 70f * dp) / rows.length, bs = Math.min(38f * dp, rh - 6f * dp);
        for (int i = 0; i < rows.length; i++) {
            float cy = top + rh * (i + 0.5f);
            pText.setTextAlign(Paint.Align.LEFT);
            pText.setTextSize(15f * dp);
            pText.setColor(0xFFE2E8F0);
            c.drawText(rows[i][0], l, cy + 5f * dp, pText);
            setNext[i].set(rr - bs, cy - bs * 0.5f, rr, cy + bs * 0.5f);
            setPrev[i].set(l + 104f * dp, cy - bs * 0.5f, l + 104f * dp + bs, cy + bs * 0.5f);
            drawIconButton(c, setPrev[i], "◀", 1f);
            drawIconButton(c, setNext[i], "▶", 1f);
            pText.setTextSize(15f * dp);
            pText.setColor(0xFF7DD3FC);
            c.drawText(fit(rows[i][1], setNext[i].left - setPrev[i].right - 16f * dp), (setPrev[i].right + setNext[i].left) * 0.5f, cy + 5f * dp, pText);
        }

        float bh = 42f * dp, by = card.bottom - 18f * dp - bh, gap = 10f * dp, third = (rr - l - gap) / 2f;
        modalBtn2.set(l, by, l + third, by + bh);
        modalBtn1.set(modalBtn2.right + gap, by, rr, by + bh);
        pFill.setColor(confirmClear ? 0xFF92400E : 0x22FFFFFF);
        c.drawRoundRect(modalBtn2, 10f * dp, 10f * dp, pFill);
        pFill.setColor(0xFFD91D2B);
        c.drawRoundRect(modalBtn1, 10f * dp, 10f * dp, pFill);
        pText.setTextAlign(Paint.Align.CENTER);
        pText.setTextSize(14.5f * dp);
        pText.setColor(Color.WHITE);
        c.drawText(playing ? "把這裡設成起點" : confirmClear ? "再按一次就清除" : "清除進度和最高分", modalBtn2.centerX(), modalBtn2.centerY() + 5f * dp, pText);
        c.drawText("完成", modalBtn1.centerX(), modalBtn1.centerY() + 5f * dp, pText);
    }

    private void touchSettings(float x, float y) {
        boolean clear = false;
        for (int i = 0; i < setPrev.length; i++) {
            if (setPrev[i].contains(x, y)) actions.changeSetting(i, -1);
            else if (setNext[i].contains(x, y)) actions.changeSetting(i, 1);
        }
        if (modalBtn1.contains(x, y)) showSettings = false;
        else if (modalBtn2.contains(x, y)) {
            if (world.mode != CityWorld.MODE_TITLE) actions.onSetStartHere();
            else if (confirmClear) actions.onClearSave();
            else clear = true;
        }
        confirmClear = clear;
        invalidate();
    }

    private void drawModal(Canvas c, int w, int h, String title, String desc, String b1, String b2, String b3) {
        pFill.setColor(0xAA060A12);
        c.drawRect(0, 0, w, h, pFill);
        float cw = Math.min(w * 0.86f, 400f * dp), ch = 200f * dp;
        RectF card = new RectF((w - cw) * 0.5f, (h - ch) * 0.5f, (w + cw) * 0.5f, (h + ch) * 0.5f);
        pFill.setColor(0xF00C121E);
        c.drawRoundRect(card, 16f * dp, 16f * dp, pFill);
        pStroke.setColor(0x30FFFFFF);
        pStroke.setStrokeWidth(1.2f * dp);
        c.drawRoundRect(card, 16f * dp, 16f * dp, pStroke);

        pText.setTextAlign(Paint.Align.LEFT);
        pText.setTextSize(22f * dp);
        pText.setColor(Color.WHITE);
        c.drawText(title, card.left + 24f * dp, card.top + 44f * dp, pText);

        pText.setTextSize(13.5f * dp);
        pText.setColor(0xFFCBD5E1);
        c.drawText(desc, card.left + 24f * dp, card.top + 82f * dp, pText);

        int nb = b3 == null ? 2 : 3;
        float bw = (cw - 48f * dp - 12f * dp * (nb - 1)) / nb, bh = 44f * dp, by = card.bottom - 24f * dp - bh;
        modalBtn1.set(card.left + 24f * dp, by, card.left + 24f * dp + bw, by + bh);
        modalBtn2.set(modalBtn1.right + 12f * dp, by, modalBtn1.right + 12f * dp + bw, by + bh);
        if (b3 == null) modalBtn3.setEmpty(); else modalBtn3.set(modalBtn2.right + 12f * dp, by, modalBtn2.right + 12f * dp + bw, by + bh);

        pFill.setColor(0xFFD91D2B);
        c.drawRoundRect(modalBtn1, 10f * dp, 10f * dp, pFill);
        pFill.setColor(0x22FFFFFF);
        c.drawRoundRect(modalBtn2, 10f * dp, 10f * dp, pFill);
        if (b3 != null) c.drawRoundRect(modalBtn3, 10f * dp, 10f * dp, pFill);

        pText.setTextAlign(Paint.Align.CENTER);
        pText.setTextSize(14.5f * dp);
        pText.setColor(Color.WHITE);
        if (b3 != null) c.drawText(b3, modalBtn3.centerX(), modalBtn3.centerY() + 5f * dp, pText);
        c.drawText(b1, modalBtn1.centerX(), modalBtn1.centerY() + 5f * dp, pText);
        c.drawText(b2, modalBtn2.centerX(), modalBtn2.centerY() + 5f * dp, pText);
    }

    private void drawHelpModal(Canvas c, int w, int h) {
        pFill.setColor(0xBB060A12);
        c.drawRect(0, 0, w, h, pFill);
        float cw = Math.min(w * 0.88f, 440f * dp), ch = 292f * dp;
        RectF card = new RectF((w - cw) * 0.5f, (h - ch) * 0.5f, (w + cw) * 0.5f, (h + ch) * 0.5f);
        pFill.setColor(0xF40C121E);
        c.drawRoundRect(card, 16f * dp, 16f * dp, pFill);
        pStroke.setColor(0x33FFFFFF);
        pStroke.setStrokeWidth(1.2f * dp);
        c.drawRoundRect(card, 16f * dp, 16f * dp, pStroke);

        pText.setTextAlign(Paint.Align.LEFT);
        pText.setTextSize(21f * dp);
        pText.setColor(Color.WHITE);
        c.drawText("操作指南", card.left + 24f * dp, card.top + 42f * dp, pText);

        String[] lines = {
            "• 擺盪：按住「擺盪」射出蜘蛛絲，盪到高點放開。",
            "• 飛躍：屋頂出現藍色菱形時，按「飛躍」直接飛過去。",
            "• 爬牆：貼近大樓，把搖桿往前推就能往上跑。",
            "• 找光環：跟著畫面上方的箭頭走，收集 8 個就過關。",
            "地圖 © OpenStreetMap contributors、Overture Maps；空拍影像：內政部國土測繪中心（連網時顯示）",
            "街景照片：Supanut Arunoprayote（CC BY 4.0，已裁切）等，Wikimedia Commons；行人：Microsoft Rocketbox"
        };
        pText.setTextSize(13f * dp);
        pText.setColor(0xFFE2E8F0);
        for (int i = 0; i < lines.length; i++) {
            pText.setTextSize(i < 4 ? 13f * dp : 10f * dp);
            c.drawText(lines[i], card.left + 24f * dp, card.top + 78f * dp + i * 25f * dp, pText);
        }

        float bh = 42f * dp;
        modalBtn1.set(card.left + 24f * dp, card.bottom - 22f * dp - bh, card.right - 24f * dp, card.bottom - 22f * dp);
        pFill.setColor(0xFFD91D2B);
        c.drawRoundRect(modalBtn1, 10f * dp, 10f * dp, pFill);
        pText.setTextAlign(Paint.Align.CENTER);
        pText.setTextSize(14.5f * dp);
        pText.setColor(Color.WHITE);
        c.drawText("知道了", modalBtn1.centerX(), modalBtn1.centerY() + 5f * dp, pText);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        int idx = e.getActionIndex();
        int pid = e.getPointerId(idx);
        float x = e.getX(idx), y = e.getY(idx);

        if (showHelp) {
            if (action == MotionEvent.ACTION_DOWN && modalBtn1.contains(x, y)) {
                showHelp = false;
                invalidate();
            }
            return true;
        }

        if (showSettings) {
            if (action == MotionEvent.ACTION_DOWN) touchSettings(x, y);
            return true;
        }

        int mode = world.mode;
        if (mode == CityWorld.MODE_TITLE) {
            if (action == MotionEvent.ACTION_DOWN) {
                if (btnPauseRect.contains(x, y)) { showSettings = true; confirmClear = false; invalidate(); return true; }
                if (btnContinueRect.contains(x, y) && actions.continueLabel() != null) { actions.onContinue(); invalidate(); return true; }
                if (btnMuteRect.contains(x, y)) { actions.onToggleMute(); invalidate(); return true; }
                if (btnHelpRect.contains(x, y)) { showHelp = true; invalidate(); return true; }
                for (int i = 0; i < 3; i++) {
                    if (lvCardRects[i].contains(x, y)) {
                        actions.onStartLevel(i);
                        invalidate();
                        return true;
                    }
                }
            }
            return true;
        }

        if (mode == CityWorld.MODE_PAUSE || mode == CityWorld.MODE_END) {
            if (action == MotionEvent.ACTION_DOWN) {
                if (modalBtn1.contains(x, y)) { actions.onResumeGame(); invalidate(); }
                else if (modalBtn2.contains(x, y)) { actions.onGoHome(); invalidate(); }
                else if (modalBtn3.contains(x, y)) { showSettings = true; confirmClear = false; invalidate(); }
            }
            return true;
        }

        // 遊玩中多點觸控（搖桿 + 右側按鍵 + 滑動轉鏡頭 + 直接按住大樓射絲）
        switch (action) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN: {
                if (btnMuteRect.contains(x, y)) { actions.onToggleMute(); invalidate(); return true; }
                if (btnHelpRect.contains(x, y)) { showHelp = true; invalidate(); return true; }
                if (btnPauseRect.contains(x, y)) { actions.onPauseGame(); invalidate(); return true; }

                if (dist(x, y, joyCx, joyCy) <= joyR * 1.35f && joyPtrId == -1) {
                    joyPtrId = pid;
                    updateJoy(x, y);
                    return true;
                }
                if (dist(x, y, swingCx, swingCy) <= swingR * 1.15f) {
                    swingBtnPtrId = pid;
                    synchronized (world) { world.startAutoSwing(pid); }
                    invalidate();
                    return true;
                }
                if (dist(x, y, zipCx, zipCy) <= zipR * 1.15f) {
                    zipBtnPressed = true;
                    synchronized (world) { world.webZip(); }
                    postDelayed(() -> { zipBtnPressed = false; invalidate(); }, 140);
                    invalidate();
                    return true;
                }
                if (dist(x, y, jumpCx, jumpCy) <= jumpR * 1.15f) {
                    jumpBtnPressed = true;
                    synchronized (world) { world.jumpAction(); }
                    postDelayed(() -> { jumpBtnPressed = false; invalidate(); }, 140);
                    invalidate();
                    return true;
                }

                // 畫布觸控：檢查是否直接點中摩天大樓射絲，同時支援拖曳轉視角
                if (camPtrId == -1) {
                    camPtrId = pid;
                    camLastX = x; camLastY = y;
                    camSwung = false;
                    float[] hit = renderer.pickBuildingPoint(x / getWidth(), y / getHeight());
                    if (hit != null && hit[1] > world.py + 4f) {
                        synchronized (world) {
                            camSwung = world.startSwingAtPoint(hit[0], hit[1], hit[2], pid);
                        }
                    }
                }
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                for (int i = 0; i < e.getPointerCount(); i++) {
                    int id = e.getPointerId(i);
                    float px = e.getX(i), py = e.getY(i);
                    if (id == joyPtrId) {
                        updateJoy(px, py);
                    } else if (id == camPtrId) {
                        float dx = px - camLastX, dy = py - camLastY;
                        camLastX = px; camLastY = py;
                        synchronized (world) {
                            world.camYaw -= dx * 0.0052f;
                            world.camPitch = CityWorld.clamp(world.camPitch + dy * 0.0042f, -0.35f, 1.05f);
                        }
                    }
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
            case MotionEvent.ACTION_CANCEL: {
                if (pid == joyPtrId) {
                    joyPtrId = -1;
                    joyKnobX = joyKnobY = 0f;
                    synchronized (world) { world.inputMoveX = 0f; world.inputMoveZ = 0f; }
                    invalidate();
                } else if (pid == swingBtnPtrId) {
                    swingBtnPtrId = -1;
                    synchronized (world) { world.releaseSwing(pid, false); }
                    invalidate();
                } else if (pid == camPtrId) {
                    if (camSwung) {
                        synchronized (world) { world.releaseSwing(pid, false); }
                    }
                    camPtrId = -1;
                    camSwung = false;
                }
                return true;
            }
        }
        return true;
    }

    private void updateJoy(float x, float y) {
        float dx = x - joyCx, dy = y - joyCy;
        float d = (float) Math.hypot(dx, dy);
        float maxD = joyR * 0.78f;
        float cl = Math.min(d, maxD);
        joyKnobX = d > 1f ? (dx / d) * cl : 0f;
        joyKnobY = d > 1f ? (dy / d) * cl : 0f;
        synchronized (world) {
            world.inputMoveX = joyKnobX / maxD;
            world.inputMoveZ = -joyKnobY / maxD;
        }
        invalidate();
    }

    private static float dist(float ax, float ay, float bx, float by) {
        return (float) Math.hypot(ax - bx, ay - by);
    }
}
