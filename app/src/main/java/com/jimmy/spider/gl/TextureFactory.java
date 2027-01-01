package com.jimmy.spider.gl;

import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.opengl.GLES30;
import android.opengl.GLUtils;

import java.io.InputStream;

/**
 * 載入內建於 APK 的 1024px 寫實建築實景貼圖、Sobel 法線貼圖、精準窗光貼圖與路面/屋頂貼圖，
 * 並全面啟用硬體各向異性過濾（Anisotropic Filtering）確保遠近皆清晰銳利。
 */
public final class TextureFactory {
    private static final int GL_TEXTURE_MAX_ANISOTROPY_EXT = 0x84FE;
    private static final int GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT = 0x84FF;

    public int[] bldAlbedo = new int[6];
    public int[] bldNormal = new int[6];
    public int[] bldEmissive = new int[6];
    public int[] billboardTex = new int[4];
    public int roadTex, roadNormal;
    public int roofTex, roofNormal;
    public int storefrontTex, storefrontEmi;
    public int helipadTex;
    public int sedanTex, taxiTex, policeTex, busTex, busEmi, wheelTex;
    public int redWebTex, maskTex, chestTex, upperArmTex, blueSuitTex;

    private float maxAniso = 1f;

    public void createAll(Context ctx) {
        String exts = GLES30.glGetString(GLES30.GL_EXTENSIONS);
        if (exts != null && exts.contains("GL_EXT_texture_filter_anisotropic")) {
            float[] max = new float[1];
            GLES30.glGetFloatv(GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT, max, 0);
            maxAniso = Math.min(16f, Math.max(1f, max[0]));
        }

        AssetManager am = ctx.getAssets();
        for (int i = 0; i < 6; i++) {
            bldAlbedo[i] = loadAsset(am, "textures/bld_" + i + ".jpg", true);
            bldNormal[i] = loadAsset(am, "textures/bld_" + i + "_nrm.jpg", true);
            bldEmissive[i] = loadAsset(am, "textures/bld_" + i + "_emi.jpg", true);
        }
        for (int i = 0; i < 4; i++) {
            billboardTex[i] = loadAsset(am, "textures/bb_" + i + ".jpg", false);
        }
        roadTex = loadAsset(am, "textures/road_alb.jpg", true);
        roadNormal = loadAsset(am, "textures/road_nrm.jpg", true);
        roofTex = loadAsset(am, "textures/roof_alb.jpg", true);
        roofNormal = loadAsset(am, "textures/roof_nrm.jpg", true);

        makeStorefrontTextures();
        makeVehicleTextures();
        helipadTex = makeHelipadTexture();

        Bitmap redBmp = drawRedWebBitmap();
        Bitmap blueBmp = drawBlueSuitBitmap();
        redWebTex = upload(redBmp, true);
        blueSuitTex = upload(blueBmp, true);
        maskTex = makeMaskTexture();
        chestTex = makeChestTexture(redBmp, blueBmp);
        upperArmTex = makeUpperArmTexture(redBmp, blueBmp);
        redBmp.recycle();
        blueBmp.recycle();
    }

    private int loadAsset(AssetManager am, String path, boolean repeat) {
        try (InputStream is = am.open(path)) {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inScaled = false;
            Bitmap bmp = BitmapFactory.decodeStream(is, null, opts);
            if (bmp != null) {
                int id = upload(bmp, repeat);
                bmp.recycle();
                return id;
            }
        } catch (Throwable ignored) {}
        return 0;
    }

    private int upload(Bitmap bmp, boolean repeat) {
        int[] tex = new int[1];
        GLES30.glGenTextures(1, tex, 0);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[0]);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR);
        int wrap = repeat ? GLES30.GL_REPEAT : GLES30.GL_CLAMP_TO_EDGE;
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, wrap);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, wrap);
        if (maxAniso > 1f) {
            GLES30.glTexParameterf(GLES30.GL_TEXTURE_2D, GL_TEXTURE_MAX_ANISOTROPY_EXT, maxAniso);
        }
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0);
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D);
        return tex[0];
    }

    private void makeStorefrontTextures() {
        int w = 512, h = 256;
        Bitmap alb = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Bitmap emi = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas ca = new Canvas(alb), ce = new Canvas(emi);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        ca.drawColor(0xFF282E38);
        ce.drawColor(Color.BLACK);

        p.setColor(0xFF3A414D);
        ca.drawRect(0, 0, w, 46, p);
        p.setColor(0xFF171B22);
        ca.drawRect(0, 44, w, 54, p);

        for (int i = 0; i < 4; i++) {
            float x = i * 128 + 12, ww = 104, y = 62, wh = 166;
            p.setShader(new LinearGradient(x, y, x, y + wh, 0xFF3B3226, 0xFF161A22, Shader.TileMode.CLAMP));
            ca.drawRect(x, y, x + ww, y + wh, p);
            p.setShader(null);
            p.setColor(0x22FFFFFF);
            ca.drawRect(x + 4, y + 4, x + 26, y + wh - 4, p);
            p.setColor(0xFF14181F);
            ca.drawRect(x + ww * 0.5f - 2, y, x + ww * 0.5f + 2, y + wh, p);

            p.setShader(new LinearGradient(x, y, x, y + wh, 0xFFFFDF9E, 0xFFCC8238, Shader.TileMode.CLAMP));
            ce.drawRect(x + 4, y + 4, x + ww - 4, y + wh - 12, p);
            p.setShader(null);
        }
        p.setColor(0xFF20252D);
        ca.drawRect(0, 228, w, h, p);

        storefrontTex = upload(alb, true);
        storefrontEmi = upload(emi, true);
        alb.recycle();
        emi.recycle();
    }

    /** 6 種寫實車輛專用車身塗裝、深色車窗、計程車方格條紋、警車藍條、公車全景窗與鋁圈貼圖 */
    private void makeVehicleTextures() {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        // 1. 通用現代轎車 / SUV 側面貼圖（白底方便 uBaseColor 染色 + 深色反光側窗 + 車門縫線與飾條）
        sedanTex = makeCarSideTex(0xFFFFFFFF, 0, p);
        // 2. 經典紐約黃色計程車（鮮黃底 + 黑白棋盤格側條 + 深色車窗）
        taxiTex = makeCarSideTex(0xFFF6B814, 1, p);
        // 3. 紐約 NYPD 警車（純白車身 + 寶藍雙色警條 + 深色車窗）
        policeTex = makeCarSideTex(0xFFF0F4FA, 2, p);

        // 4. NYC MTA 都會公車（白藍雙色車身 + 全景發光乘客窗 + 夜間車內燈光）
        int bw = 512, bh = 256;
        Bitmap busA = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
        Bitmap busE = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
        Canvas cba = new Canvas(busA), cbe = new Canvas(busE);
        cba.drawColor(0xFFEDF2F7);
        cbe.drawColor(Color.BLACK);
        // 下半部經典 MTA 藍色條帶
        p.setColor(0xFF1557B0);
        cba.drawRect(0, bh * 0.62f, bw, bh * 0.80f, p);
        p.setColor(0xFF1E293B);
        cba.drawRect(0, bh * 0.80f, bw, bh, p);
        // 全景乘客大車窗（7 扇）
        for (int i = 0; i < 7; i++) {
            float wx = 26 + i * 66, ww = 56, wy = bh * 0.16f, wh = bh * 0.38f;
            p.setShader(new LinearGradient(wx, wy, wx, wy + wh, 0xFF1E324A, 0xFF0A121C, Shader.TileMode.CLAMP));
            cba.drawRoundRect(wx, wy, wx + ww, wy + wh, 6, 6, p);
            p.setShader(null);
            // 夜間車廂溫暖室內光
            p.setColor(0xFFFFE4A8);
            cbe.drawRoundRect(wx + 3, wy + 3, wx + ww - 3, wy + wh - 6, 4, 4, p);
        }
        busTex = upload(busA, false);
        busEmi = upload(busE, false);
        busA.recycle();
        busE.recycle();

        // 5. 寫實五輻銀色鋁合金輪圈 + 黑色橡膠胎壁
        Bitmap whl = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888);
        Canvas cw = new Canvas(whl);
        cw.drawColor(0xFF121418);
        p.setColor(0xFF23272F);
        cw.drawCircle(64, 64, 54, p);
        p.setColor(0xFFCBD5E1);
        cw.drawCircle(64, 64, 38, p);
        p.setColor(0xFF1E242E);
        cw.drawCircle(64, 64, 31, p);
        p.setColor(0xFFE2E8F0);
        p.setStrokeWidth(7);
        for (int i = 0; i < 5; i++) {
            double a = (i / 5.0) * Math.PI * 2.0;
            cw.drawLine(64, 64, 64 + (float) Math.cos(a) * 34f, 64 + (float) Math.sin(a) * 34f, p);
        }
        cw.drawCircle(64, 64, 10, p);
        wheelTex = upload(whl, false);
        whl.recycle();
    }

    private int makeCarSideTex(int baseCol, int livery, Paint p) {
        int w = 512, h = 256;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        c.drawColor(baseCol);

        // 下擺深色側裙與保桿陰影
        p.setColor(0xFF1A1E26);
        c.drawRect(0, h * 0.84f, w, h, p);

        // 側窗深色反光玻璃（UV v=0 為車頂，v=1 為車底；側窗位於 y=0.14..0.46, x=0.22..0.78）
        p.setShader(new LinearGradient(0, h * 0.12f, 0, h * 0.48f, 0xFF2A3E58, 0xFF0A1018, Shader.TileMode.CLAMP));
        c.drawRoundRect(w * 0.21f, h * 0.14f, w * 0.77f, h * 0.46f, 14, 14, p);
        p.setShader(null);
        // B 柱分隔前後車窗
        p.setColor(0xFF141820);
        c.drawRect(w * 0.49f, h * 0.12f, w * 0.53f, h * 0.48f, p);
        // 車門接縫線與銀色門把
        p.setColor(0x44000000);
        p.setStrokeWidth(2.5f);
        c.drawLine(w * 0.51f, h * 0.46f, w * 0.51f, h * 0.84f, p);
        c.drawLine(w * 0.26f, h * 0.46f, w * 0.26f, h * 0.84f, p);
        c.drawLine(w * 0.74f, h * 0.46f, w * 0.74f, h * 0.84f, p);
        p.setColor(0xFF94A3B8);
        c.drawRoundRect(w * 0.40f, h * 0.54f, w * 0.46f, h * 0.58f, 3, 3, p);
        c.drawRoundRect(w * 0.62f, h * 0.54f, w * 0.68f, h * 0.58f, 3, 3, p);

        if (livery == 1) {
            // 紐約計程車經典黑白方格條紋
            float sy = h * 0.62f, sq = 14f;
            for (int i = 0; i < 36; i++) {
                p.setColor((i % 2 == 0) ? 0xFF111318 : 0xFFF8FAFC);
                c.drawRect(i * sq, sy, (i + 1) * sq, sy + sq, p);
                p.setColor((i % 2 == 1) ? 0xFF111318 : 0xFFF8FAFC);
                c.drawRect(i * sq, sy + sq, (i + 1) * sq, sy + sq * 2, p);
            }
        } else if (livery == 2) {
            // NYPD 經典寶藍色車身雙條紋與金色徽章點綴
            p.setColor(0xFF1246A6);
            c.drawRect(0, h * 0.56f, w, h * 0.74f, p);
            p.setColor(0xFF38BDF8);
            c.drawRect(0, h * 0.52f, w, h * 0.55f, p);
            p.setColor(0xFFEAB308);
            c.drawCircle(w * 0.60f, h * 0.65f, 12f, p);
        }

        int id = upload(bmp, false);
        bmp.recycle();
        return id;
    }

    private int makeHelipadTexture() {
        Bitmap bmp = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        c.drawColor(0xFF353B45);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(0xFFEAB308);
        p.setStrokeWidth(12);
        c.drawCircle(128, 128, 96, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFF8FAFC);
        c.drawRect(84, 72, 104, 184, p);
        c.drawRect(152, 72, 172, 184, p);
        c.drawRect(84, 118, 172, 138, p);
        int id = upload(bmp, false);
        bmp.recycle();
        return id;
    }

    private static Bitmap drawRedWebBitmap() {
        int w = 512, h = 512;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, 0, h, 0xFFE51D26, 0xFFA20E17, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(0xFF0A0B0F);
        p.setStrokeWidth(3.4f);
        float step = 42.66f;
        for (float x = 0; x <= w + 1; x += step) c.drawLine(x, 0, x, h, p);
        Path path = new Path();
        for (float y = 0; y <= h + 1; y += step) {
            path.reset();
            for (float x = 0; x < w; x += step) {
                path.moveTo(x, y);
                path.quadTo(x + step * 0.5f, y + 8.5f, x + step, y);
            }
            c.drawPath(path, p);
        }
        return bmp;
    }

    private static Bitmap drawBlueSuitBitmap() {
        int w = 256, h = 256;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, w, h,
            new int[]{0xFF102E6B, 0xFF081738, 0xFF163D85, 0xFF071126},
            new float[]{0f, 0.42f, 0.72f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);
        p.setColor(0x1680B8FF);
        p.setStrokeWidth(1.5f);
        for (int i = 0; i < w; i += 20) c.drawLine(i, 0, i, h, p);
        return bmp;
    }

    private int makeMaskTexture() {
        int w = 512, h = 512;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float cx = w * 0.5f, cy = h * 0.52f;
        p.setShader(new RadialGradient(cx, cy, 320, 0xFFE8222A, 0xFF960E16, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);

        p.setStyle(Paint.Style.STROKE);
        p.setColor(0xFF090A0E);
        p.setStrokeWidth(3.2f);
        int spokes = 14;
        for (int i = 0; i < spokes; i++) {
            double a = (i / (double) spokes) * Math.PI * 2.0;
            c.drawLine(cx, cy, cx + (float) Math.cos(a) * 420f, cy + (float) Math.sin(a) * 320f, p);
        }
        Path ring = new Path();
        for (float r = 24; r <= 310; r += 34) {
            ring.reset();
            for (int i = 0; i < spokes; i++) {
                double a0 = (i / (double) spokes) * Math.PI * 2.0;
                double a1 = ((i + 1) / (double) spokes) * Math.PI * 2.0;
                double am = (a0 + a1) * 0.5;
                float x0 = cx + (float) Math.cos(a0) * r, y0 = cy + (float) Math.sin(a0) * r * 0.85f;
                float x1 = cx + (float) Math.cos(a1) * r, y1 = cy + (float) Math.sin(a1) * r * 0.85f;
                float xm = cx + (float) Math.cos(am) * r * 0.91f, ym = cy + (float) Math.sin(am) * r * 0.91f * 0.85f;
                ring.moveTo(x0, y0);
                ring.quadTo(xm, ym, x1, y1);
            }
            c.drawPath(ring, p);
        }
        int id = upload(bmp, true);
        bmp.recycle();
        return id;
    }

    private int makeChestTexture(Bitmap redBmp, Bitmap blueBmp) {
        int w = 512, h = 512;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        c.drawBitmap(Bitmap.createScaledBitmap(blueBmp, w, h, true), 0, 0, p);

        Path front = new Path();
        front.moveTo(w * 0.27f, 0); front.lineTo(w * 0.73f, 0);
        front.lineTo(w * 0.68f, h * 0.44f); front.lineTo(w * 0.61f, h * 0.88f);
        front.lineTo(w * 0.50f, h); front.lineTo(w * 0.39f, h * 0.88f);
        front.lineTo(w * 0.32f, h * 0.44f); front.close();
        drawClippedRed(c, redBmp, front, p);

        Path backL = new Path();
        backL.moveTo(0, 0); backL.lineTo(w * 0.21f, 0); backL.lineTo(w * 0.17f, h * 0.45f); backL.lineTo(w * 0.12f, h); backL.lineTo(0, h); backL.close();
        drawClippedRed(c, redBmp, backL, p);
        Path backR = new Path();
        backR.moveTo(w, 0); backR.lineTo(w * 0.79f, 0); backR.lineTo(w * 0.83f, h * 0.45f); backR.lineTo(w * 0.88f, h); backR.lineTo(w, h); backR.close();
        drawClippedRed(c, redBmp, backR, p);

        drawFrontSpider(c, w * 0.5f, h * 0.36f, 0.72f);
        drawBackSpider(c, 0, h * 0.38f, 0.82f);
        drawBackSpider(c, w, h * 0.38f, 0.82f);

        int id = upload(bmp, true);
        bmp.recycle();
        return id;
    }

    private static void drawClippedRed(Canvas c, Bitmap redBmp, Path poly, Paint p) {
        c.save();
        c.clipPath(poly);
        c.drawBitmap(redBmp, 0, 0, null);
        c.restore();
        p.setStyle(Paint.Style.STROKE);
        p.setColor(0xFF07090D);
        p.setStrokeWidth(5.5f);
        c.drawPath(poly, p);
        p.setStyle(Paint.Style.FILL);
    }

    private static void drawFrontSpider(Canvas c, float cx, float cy, float sc) {
        c.save();
        c.translate(cx, cy);
        c.scale(sc, sc);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFF07080B);
        p.setStyle(Paint.Style.FILL);
        c.drawOval(-9, -26, 9, -2, p);
        c.drawOval(-12, -7, 12, 31, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(6.5f);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        float[][][] legs = {
            {{-7, -12}, {-28, -42}, {-34, -60}},
            {{-9, -5},  {-36, -18}, {-44, -40}},
            {{-9, 3},   {-36, 16},  {-42, 46}},
            {{-7, 12},  {-26, 36},  {-26, 68}}
        };
        for (int s : new int[]{-1, 1}) {
            for (float[][] l : legs) {
                Path path = new Path();
                path.moveTo(l[0][0] * s, l[0][1]);
                path.lineTo(l[1][0] * s, l[1][1]);
                path.lineTo(l[2][0] * s, l[2][1]);
                c.drawPath(path, p);
            }
        }
        c.restore();
    }

    private static void drawBackSpider(Canvas c, float cx, float cy, float sc) {
        c.save();
        c.translate(cx, cy);
        c.scale(sc, sc);
        Paint pf = new Paint(Paint.ANTI_ALIAS_FLAG);
        pf.setStyle(Paint.Style.FILL);
        pf.setColor(0xFFE62229);
        Paint ps = new Paint(Paint.ANTI_ALIAS_FLAG);
        ps.setStyle(Paint.Style.STROKE);
        ps.setColor(0xFF07080B);
        ps.setStrokeWidth(5);
        c.drawOval(-12, -32, 12, -4, pf); c.drawOval(-12, -32, 12, -4, ps);
        c.drawOval(-22, -12, 22, 40, pf); c.drawOval(-22, -12, 22, 40, ps);
        float[][] ys = {{-14, -36, -50}, {-4, -14, -30}, {8, 20, 42}, {18, 38, 62}};
        ps.setStrokeCap(Paint.Cap.ROUND);
        for (int s : new int[]{-1, 1}) {
            for (float[] y : ys) {
                Path path = new Path();
                path.moveTo(14 * s, y[0]); path.lineTo(38 * s, y[1]); path.lineTo(44 * s, y[2]);
                ps.setColor(0xFF07080B); ps.setStrokeWidth(11); c.drawPath(path, ps);
                ps.setColor(0xFFE62229); ps.setStrokeWidth(5); c.drawPath(path, ps);
            }
        }
        c.restore();
    }

    private int makeUpperArmTexture(Bitmap redBmp, Bitmap blueBmp) {
        int w = 256, h = 256;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        c.drawBitmap(blueBmp, 0, 0, null);
        c.save();
        c.clipRect(w * 0.28f, 0, w * 0.72f, h);
        c.drawBitmap(Bitmap.createScaledBitmap(redBmp, w, h, true), 0, 0, null);
        c.restore();
        Paint p = new Paint();
        p.setColor(0xFF07090D);
        c.drawRect(w * 0.28f - 3, 0, w * 0.28f + 2, h, p);
        c.drawRect(w * 0.72f - 2, 0, w * 0.72f + 3, h, p);
        int id = upload(bmp, true);
        bmp.recycle();
        return id;
    }
}
