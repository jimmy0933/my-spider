package com.jimmy.spider.gl;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.opengl.GLES30;
import android.opengl.GLUtils;

public final class TextureFactory {
    public int[] bldAlbedo = new int[6];
    public int[] bldEmissive = new int[6];
    public int roadTex;
    public int helipadTex;
    public int redWebTex;
    public int maskTex;
    public int chestTex;
    public int upperArmTex;
    public int blueSuitTex;

    public void createAll() {
        int[][] glassPal = {
            {0xFF3A73A8, 0xFF1B3B5E, 0xFF232C38, 1}, // 0: 藍寶石玻璃帷幕
            {0xFF2C3E55, 0xFF131D2B, 0xFF171D26, 2}, // 1: 深煙燻鋼構玻璃
            {0xFF2C727A, 0xFF153B45, 0xFF1C2930, 3}  // 2: 翡翠綠玻璃帷幕
        };
        for (int i = 0; i < 3; i++) {
            bldAlbedo[i] = makeGlassAlbedo(glassPal[i][0], glassPal[i][1], glassPal[i][2], glassPal[i][3]);
            bldEmissive[i] = makeGlassEmissive(glassPal[i][3]);
        }
        int[][] masPal = {
            {0xFFC0B49E, 0xFFD9CFBC, 0xFF474035, 0, 4}, // 3: 石灰岩經典大廈
            {0xFF873E31, 0xFFA69685, 0xFF3A211B, 1, 5}, // 4: 曼哈頓紅磚公寓
            {0xFFA4A29A, 0xFFD1CCC0, 0xFF383836, 0, 6}  // 5: Art-Deco 摩天樓
        };
        for (int i = 0; i < 3; i++) {
            bldAlbedo[3 + i] = makeMasonryAlbedo(masPal[i][0], masPal[i][1], masPal[i][2], masPal[i][3] == 1, masPal[i][4]);
            bldEmissive[3 + i] = makeMasonryEmissive(masPal[i][4]);
        }

        roadTex = makeRoadTexture();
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

    private static float hash(float n) {
        double s = Math.sin(n * 127.1 + 311.7) * 43758.5453123;
        return (float) (s - Math.floor(s));
    }

    private static int upload(Bitmap bmp, boolean repeat) {
        int[] tex = new int[1];
        GLES30.glGenTextures(1, tex, 0);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[0]);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR);
        int wrap = repeat ? GLES30.GL_REPEAT : GLES30.GL_CLAMP_TO_EDGE;
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, wrap);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, wrap);
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0);
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D);
        return tex[0];
    }

    private static int makeGlassAlbedo(int baseA, int baseB, int mullion, int seed) {
        int w = 512, h = 512, cols = 8, rows = 12;
        float cw = w / (float) cols, rh = h / (float) rows;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        c.drawColor(mullion);

        for (int r = 0; r < rows; r++) {
            p.setShader(null);
            p.setColor(mullion);
            c.drawRect(0, r * rh, w, r * rh + 7, p);
            for (int col = 0; col < cols; col++) {
                float rnd = hash(r * 31.7f + col * 13.3f + seed * 97f);
                float x = col * cw + 3, y = r * rh + 7, pw = cw - 6, ph = rh - 10;
                p.setShader(new LinearGradient(x, y, x, y + ph,
                    rnd > 0.45f ? baseA : baseB, 0xFF0A1320, Shader.TileMode.CLAMP));
                c.drawRect(x, y, x + pw, y + ph, p);
                p.setShader(null);
                // 室內百葉窗與辦公室層次
                if (rnd > 0.30f) {
                    int alpha = (int) ((0.08f + (rnd - 0.3f) * 0.16f) * 255);
                    p.setColor(Color.argb(alpha, 215, 236, 255));
                    c.drawRect(x + 2, y + 2, x + pw - 2, y + ph * (0.25f + rnd * 0.45f), p);
                }
                // 玻璃斜向反光條
                p.setColor(0x18FFFFFF);
                Path tri = new Path();
                tri.moveTo(x, y); tri.lineTo(x + pw * 0.6f, y); tri.lineTo(x, y + ph * 0.72f); tri.close();
                c.drawPath(tri, p);
            }
        }
        int id = upload(bmp, true);
        bmp.recycle();
        return id;
    }

    private static int makeGlassEmissive(int seed) {
        int w = 512, h = 512, cols = 8, rows = 12;
        float cw = w / (float) cols, rh = h / (float) rows;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint();
        c.drawColor(Color.BLACK);
        for (int r = 0; r < rows; r++) {
            boolean floorLit = hash(r * 19.1f + seed * 53f) > 0.35f;
            for (int col = 0; col < cols; col++) {
                float rnd = hash(r * 41.3f + col * 17.9f + seed * 111f);
                if ((floorLit && rnd > 0.38f) || rnd > 0.78f) {
                    boolean warm = hash(r * 7f + col * 23f + seed) > 0.32f;
                    p.setColor(warm ? (rnd > 0.65f ? 0xFFFFE1A8 : 0xFFFFBC66) : 0xFFCBE8FF);
                    float x = col * cw + 4, y = r * rh + 9, pw = cw - 8, ph = rh - 13;
                    c.drawRect(x, y, x + pw, y + ph, p);
                    p.setColor(0xFFFFFFFF);
                    c.drawRect(x + 3, y + 2, x + pw - 3, y + 5, p);
                }
            }
        }
        int id = upload(bmp, true);
        bmp.recycle();
        return id;
    }

    private static int makeMasonryAlbedo(int wallCol, int trimCol, int darkCol, boolean brick, int seed) {
        int w = 512, h = 512, cols = 6, rows = 8;
        float cw = w / (float) cols, rh = h / (float) rows;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint();
        c.drawColor(wallCol);

        int stepY = brick ? 8 : 22;
        for (int y = 0; y < h; y += stepY) {
            p.setColor(Color.argb(26, 0, 0, 0));
            c.drawRect(0, y, w, y + 1.5f, p);
            if (brick) {
                int off = ((y / 8) % 2 == 1) ? 12 : 0;
                for (int x = off; x < w; x += 24) {
                    p.setColor(Color.argb((int) (hash(x * 3 + y + seed) * 20), 255, 255, 255));
                    c.drawRect(x, y + 1, x + 22, y + 7, p);
                }
            }
        }
        for (int r = 0; r < rows; r++) {
            p.setColor(trimCol);
            c.drawRect(0, r * rh, w, r * rh + 5, p);
            for (int col = 0; col < cols; col++) {
                float wx = col * cw + 14, wy = r * rh + 12, ww = cw - 28, wh = rh - 22;
                p.setColor(darkCol);
                c.drawRect(wx - 2, wy - 2, wx + ww + 2, wy + wh + 2, p);
                p.setShader(new LinearGradient(wx, wy, wx, wy + wh, 0xFF213247, 0xFF0C141F, Shader.TileMode.CLAMP));
                c.drawRect(wx, wy, wx + ww, wy + wh, p);
                p.setShader(null);
                p.setColor(trimCol);
                c.drawRect(wx, wy + wh * 0.48f, wx + ww, wy + wh * 0.48f + 2, p);
                c.drawRect(wx + ww * 0.48f, wy, wx + ww * 0.48f + 2, wy + wh, p);
                c.drawRect(wx - 4, wy + wh + 1, wx + ww + 4, wy + wh + 6, p);
            }
        }
        int id = upload(bmp, true);
        bmp.recycle();
        return id;
    }

    private static int makeMasonryEmissive(int seed) {
        int w = 512, h = 512, cols = 6, rows = 8;
        float cw = w / (float) cols, rh = h / (float) rows;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint();
        c.drawColor(Color.BLACK);
        for (int r = 0; r < rows; r++) {
            for (int col = 0; col < cols; col++) {
                float rnd = hash(r * 29.3f + col * 11.7f + seed * 71f);
                if (rnd > 0.54f) {
                    p.setColor(rnd > 0.78f ? 0xFFFFE8B8 : 0xFFFFB866);
                    c.drawRect(col * cw + 15, r * rh + 13, (col + 1) * cw - 15, (r + 1) * rh - 11, p);
                }
            }
        }
        int id = upload(bmp, true);
        bmp.recycle();
        return id;
    }

    private static int makeRoadTexture() {
        int w = 512, h = 512;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint();
        c.drawColor(0xFF1D2127);
        for (int i = 0; i < 6500; i++) {
            float x = hash(i * 1.13f) * w, y = hash(i * 2.71f) * h;
            int v = 24 + (int) (hash(i * 3.91f) * 28);
            p.setColor(Color.rgb(v, v + 1, v + 3));
            c.drawRect(x, y, x + 2, y + 2, p);
        }
        float pad = w * (9f / 58f);
        float blk = w - pad * 2f;
        // 人行道與路緣石
        p.setColor(0xFF666C76);
        c.drawRect(pad, pad, pad + blk, pad + blk, p);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(0xFF8A919E);
        p.setStrokeWidth(4);
        c.drawRect(pad + 2, pad + 2, pad + blk - 2, pad + blk - 2, p);
        p.setColor(0x28000000);
        p.setStrokeWidth(1.5f);
        for (float i = pad; i <= w - pad; i += 22) {
            c.drawLine(i, pad, i, h - pad, p);
            c.drawLine(pad, i, w - pad, i, p);
        }
        p.setStyle(Paint.Style.FILL);
        // 雙黃線
        p.setColor(0xFFD9A326);
        c.drawRect(0, 2, w, 5, p); c.drawRect(0, h - 5, w, h - 2, p);
        c.drawRect(2, 0, 5, h, p); c.drawRect(w - 5, 0, w - 2, h, p);
        // 白色虛線車道
        p.setColor(0xB8EEF4FC);
        for (float i = pad + 18; i < w - pad - 18; i += 28) {
            c.drawRect(i, pad * 0.5f, i + 14, pad * 0.5f + 2.5f, p);
            c.drawRect(i, h - pad * 0.5f, i + 14, h - pad * 0.5f + 2.5f, p);
            c.drawRect(pad * 0.5f, i, pad * 0.5f + 2.5f, i + 14, p);
            c.drawRect(w - pad * 0.5f, i, w - pad * 0.5f + 2.5f, i + 14, p);
        }
        // 十字路口白色斑馬線
        p.setColor(0xCCEEF4FC);
        for (float k = 12; k < pad - 8; k += 10) {
            c.drawRect(pad + 6, k, pad + 24, k + 5, p);
            c.drawRect(w - pad - 24, k, w - pad - 6, k + 5, p);
            c.drawRect(pad + 6, h - k - 5, pad + 24, h - k, p);
            c.drawRect(w - pad - 24, h - k - 5, w - pad - 6, h - k, p);
        }
        int id = upload(bmp, true);
        bmp.recycle();
        return id;
    }

    private static int makeHelipadTexture() {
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

    /** 頭罩專屬放射狀蛛網貼圖（sculptedHead u=0.5 為正臉 -Z 鼻樑中心） */
    private static int makeMaskTexture() {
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

    /** 軀幹貼圖（u=0.5 為正胸 -Z，u=0/1 為後背 +Z，u=0.25/0.75 為藍側腰） */
    private static int makeChestTexture(Bitmap redBmp, Bitmap blueBmp) {
        int w = 512, h = 512;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        c.drawBitmap(Bitmap.createScaledBitmap(blueBmp, w, h, true), 0, 0, p);

        // 正面經典 V 型紅胸甲
        Path front = new Path();
        front.moveTo(w * 0.27f, 0); front.lineTo(w * 0.73f, 0);
        front.lineTo(w * 0.68f, h * 0.44f); front.lineTo(w * 0.61f, h * 0.88f);
        front.lineTo(w * 0.50f, h); front.lineTo(w * 0.39f, h * 0.88f);
        front.lineTo(w * 0.32f, h * 0.44f); front.close();
        drawClippedRed(c, redBmp, front, p);

        // 背面紅背甲（跨 u=0 與 u=1 接縫）
        Path backL = new Path();
        backL.moveTo(0, 0); backL.lineTo(w * 0.21f, 0); backL.lineTo(w * 0.17f, h * 0.45f); backL.lineTo(w * 0.12f, h); backL.lineTo(0, h); backL.close();
        drawClippedRed(c, redBmp, backL, p);
        Path backR = new Path();
        backR.moveTo(w, 0); backR.lineTo(w * 0.79f, 0); backR.lineTo(w * 0.83f, h * 0.45f); backR.lineTo(w * 0.88f, h); backR.lineTo(w, h); backR.close();
        drawClippedRed(c, redBmp, backR, p);

        // 胸口經典銳利黑色蜘蛛標誌
        drawFrontSpider(c, w * 0.5f, h * 0.36f, 0.72f);
        // 背部經典大紅蜘蛛標誌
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

    private static int makeUpperArmTexture(Bitmap redBmp, Bitmap blueBmp) {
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
