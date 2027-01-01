package com.jimmy.spider.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;

/** 載入畫面：夕陽天際線剪影與進度條 */
public final class LoadingView extends View {
    private static final int[] SKYLINE = {5, 7, 6, 9, 6, 8, 12, 7, 6, 10, 8, 5, 7, 11, 9, 6, 8, 7, 10, 6, 5, 8, 9, 6};
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;
    private float progress = 0.05f;
    private boolean error = false;

    public LoadingView(Context c) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density;
    }

    public void setProgress(float v) { progress = v; invalidate(); }
    public void setError() { error = true; invalidate(); }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        p.setShader(new LinearGradient(0, 0, 0, h, new int[]{0xFF1B2547, 0xFF8A4A63, 0xFFF2A65A}, new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);
        p.setColor(0xFF141A2E);
        float bw = w / (float) SKYLINE.length;
        for (int i = 0; i < SKYLINE.length; i++) c.drawRect(i * bw, h - SKYLINE[i] * h * 0.03f, (i + 1) * bw + 1f, h, p);

        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setColor(Color.WHITE);
        p.setTextSize(36f * dp);
        c.drawText("蜘蛛人 3D", w * 0.5f, h * 0.36f, p);
        p.setTextSize(15f * dp);
        c.drawText(error ? "載入失敗，請關掉 App 再開一次" : "正在前往台北市中山區…", w * 0.5f, h * 0.36f + 34f * dp, p);

        float bwid = Math.min(w * 0.5f, 320f * dp), x = (w - bwid) * 0.5f, y = h * 0.56f, t = 8f * dp;
        p.setColor(0x55000000);
        c.drawRoundRect(x, y, x + bwid, y + t, t, t, p);
        p.setColor(0xFFE11D2E);
        c.drawRoundRect(x, y, x + bwid * Math.max(0.04f, Math.min(1f, progress)), y + t, t, t, p);
    }
}
