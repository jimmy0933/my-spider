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
    public int storefrontTex;
    public int storefrontEmi;
    public int[] billboardTex = new int[4];
    public int roadTex;
    public int helipadTex;
    public int redWebTex;
    public int maskTex;
    public int chestTex;
    public int upperArmTex;
    public int blueSuitTex;

    public void createAll() {
        int[][] glassPal = {
            {0xFF3E7CB8, 0xFF1A3E66, 0xFF222C3A, 1}, // 0: 藍寶石玻璃帷幕
            {0xFF2F445E, 0xFF121D2D, 0xFF161D28, 2}, // 1: 深煙燻鋼構玻璃
            {0xFF2E7880, 0xFF143C47, 0xFF1B2B32, 3}  // 2: 翡翠綠玻璃帷幕
        };
        for (int i = 0; i < 3; i++) {
            bldAlbedo[i] = makeGlassAlbedo(glassPal[i][0], glassPal[i][1], glassPal[i][2], glassPal[i][3]);
            bldEmissive[i] = makeGlassEmissive(glassPal[i][3]);
        }
        int[][] masPal = {
            {0xFFC4B8A2, 0xFFDDD3C0, 0xFF453E33, 0, 4}, // 3: 石灰岩經典大廈
            {0xFF8C4032, 0xFFAA9A88, 0xFF39201A, 1, 5}, // 4: 曼哈頓紅磚公寓
            {0xFFA8A69E, 0xFFD6D1C5, 0xFF373735, 0, 6}  // 5: Art-Deco 摩天樓
        };
        for (int i = 0; i < 3; i++) {
            bldAlbedo[3 + i] = makeMasonryAlbedo(masPal[i][0], masPal[i][1], masPal[i][2], masPal[i][3] == 1, masPal[i][4]);
            bldEmissive[3 + i] = makeMasonryEmissive(masPal[i][4]);
        }

        makeStorefrontTextures();
        for (int i = 0; i < 4; i++) billboardTex[i] = makeBillboardTexture(i);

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

    /* ==================== 1024x1024 超精細現代玻璃帷幕 ==================== */
    private static int makeGlassAlbedo(int baseA, int baseB, int mullion, int seed) {
        int w = 1024, h = 1024, cols = 10, rows = 16;
        float cw = w / (float) cols, rh = h / (float) rows;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        c.drawColor(mullion);

        for (int r = 0; r < rows; r++) {
            // 樓層間金屬層間板（Spandrel）+ 頂部高光邊緣
            float ry = r * rh;
            p.setShader(null);
            p.setColor(mullion);
            c.drawRect(0, ry, w, ry + 13, p);
            p.setColor(0x28FFFFFF);
            c.drawRect(0, ry, w, ry + 2.5f, p);
            p.setColor(0x44000000);
            c.drawRect(0, ry + 11, w, ry + 14, p);

            for (int col = 0; col < cols; col++) {
                float rnd = hash(r * 31.7f + col * 13.3f + seed * 97f);
                float rnd2 = hash(r * 17.3f + col * 43.1f + seed * 19f);
                float x = col * cw + 4, y = ry + 14, pw = cw - 8, ph = rh - 16;

                // 玻璃幕牆雙色天空漸層
                p.setShader(new LinearGradient(x, y, x + pw * 0.25f, y + ph,
                    rnd > 0.42f ? baseA : baseB, 0xFF08101C, Shader.TileMode.CLAMP));
                c.drawRect(x, y, x + pw, y + ph, p);
                p.setShader(null);

                // 室內百葉窗（不同高度）與辦公隔間深度
                if (rnd > 0.24f) {
                    int alpha = (int) ((0.08f + (rnd - 0.24f) * 0.18f) * 255);
                    p.setColor(Color.argb(alpha, 215, 236, 255));
                    float blindH = ph * (0.18f + rnd2 * 0.48f);
                    c.drawRect(x + 2, y + 2, x + pw - 2, y + blindH, p);
                    // 百葉窗細條紋
                    p.setColor(0x18000000);
                    for (float by = y + 6; by < y + blindH; by += 5) {
                        c.drawRect(x + 2, by, x + pw - 2, by + 1.2f, p);
                    }
                }
                // 辦公室內柱/窗簾暗影
                if (rnd2 > 0.65f) {
                    p.setColor(0x2A050A12);
                    c.drawRect(x + pw * 0.62f, y + 2, x + pw - 2, y + ph - 2, p);
                }
                // 玻璃斜向鏡面高光
                p.setColor(0x18FFFFFF);
                Path tri = new Path();
                tri.moveTo(x, y); tri.lineTo(x + pw * 0.58f, y); tri.lineTo(x, y + ph * 0.72f); tri.close();
                c.drawPath(tri, p);
                // 鋁合金直框微反光
                p.setColor(0x24FFFFFF);
                c.drawRect(col * cw, ry, col * cw + 1.8f, ry + rh, p);
            }
        }
        int id = upload(bmp, true);
        bmp.recycle();
        return id;
    }

    private static int makeGlassEmissive(int seed) {
        int w = 1024, h = 1024, cols = 10, rows = 16;
        float cw = w / (float) cols, rh = h / (float) rows;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint();
        c.drawColor(Color.BLACK);
        for (int r = 0; r < rows; r++) {
            boolean floorLit = hash(r * 19.1f + seed * 53f) > 0.34f;
            for (int col = 0; col < cols; col++) {
                float rnd = hash(r * 41.3f + col * 17.9f + seed * 111f);
                if ((floorLit && rnd > 0.36f) || rnd > 0.76f) {
                    float warmR = hash(r * 7f + col * 23f + seed);
                    int winCol = warmR > 0.42f ? (rnd > 0.68f ? 0xFFFFE4AE : 0xFFFFBA62)
                               : (warmR > 0.16f ? 0xFFCFE8FF : 0xFFAEE2FF);
                    float x = col * cw + 5, y = r * rh + 16, pw = cw - 10, ph = rh - 20;
                    p.setShader(new LinearGradient(x, y, x, y + ph, 0xFFFFFFFF, winCol, Shader.TileMode.CLAMP));
                    c.drawRect(x, y, x + pw, y + ph, p);
                    p.setShader(null);
                    // 室內剪影隔板讓發光窗更有真實層次
                    p.setColor(0x38000000);
                    c.drawRect(x, y + ph * 0.74f, x + pw, y + ph, p);
                }
            }
        }
        int id = upload(bmp, true);
        bmp.recycle();
        return id;
    }

    /* ==================== 1024x1024 精細石材 / 紅磚 / Art-Deco 立面 ==================== */
    private static int makeMasonryAlbedo(int wallCol, int trimCol, int darkCol, boolean brick, int seed) {
        int w = 1024, h = 1024, cols = 8, rows = 10;
        float cw = w / (float) cols, rh = h / (float) rows;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint();
        c.drawColor(wallCol);

        int stepY = brick ? 12 : 34;
        for (int y = 0; y < h; y += stepY) {
            p.setColor(Color.argb(30, 0, 0, 0));
            c.drawRect(0, y, w, y + 2f, p);
            int off = ((y / stepY) % 2 == 1) ? (brick ? 16 : 36) : 0;
            int stepX = brick ? 32 : 72;
            for (int x = off; x < w; x += stepX) {
                float v = hash(x * 3 + y + seed);
                p.setColor(v > 0.5f ? Color.argb((int) ((v - 0.5f) * 32), 255, 255, 255)
                                    : Color.argb((int) ((0.5f - v) * 36), 0, 0, 0));
                c.drawRect(x + 1, y + 2, x + stepX - 2, y + stepY - 1, p);
            }
        }

        for (int r = 0; r < rows; r++) {
            float ry = r * rh;
            // 樓層裝飾線腳 + 陰影
            p.setColor(trimCol);
            c.drawRect(0, ry, w, ry + 8, p);
            p.setColor(0x36000000);
            c.drawRect(0, ry + 8, w, ry + 13, p);

            for (int col = 0; col < cols; col++) {
                float wx = col * cw + 20, wy = ry + 18, ww = cw - 40, wh = rh - 30;
                // 窗框深凹槽陰影
                p.setColor(darkCol);
                c.drawRect(wx - 4, wy - 4, wx + ww + 4, wy + wh + 4, p);
                // 窗戶玻璃漸層
                p.setShader(new LinearGradient(wx, wy, wx, wy + wh, 0xFF23364D, 0xFF0A121C, Shader.TileMode.CLAMP));
                c.drawRect(wx, wy, wx + ww, wy + wh, p);
                p.setShader(null);
                // 窗內上緣陰影
                p.setColor(0x55000000);
                c.drawRect(wx, wy, wx + ww, wy + 10, p);
                // 十字窗格
                p.setColor(trimCol);
                c.drawRect(wx, wy + wh * 0.48f, wx + ww, wy + wh * 0.48f + 3, p);
                c.drawRect(wx + ww * 0.48f, wy, wx + ww * 0.48f + 3, wy + wh, p);
                // 突出石材窗台與下陰影
                c.drawRect(wx - 7, wy + wh + 2, wx + ww + 7, wy + wh + 9, p);
                p.setColor(0x40000000);
                c.drawRect(wx - 5, wy + wh + 9, wx + ww + 5, wy + wh + 14, p);
            }
        }
        int id = upload(bmp, true);
        bmp.recycle();
        return id;
    }

    private static int makeMasonryEmissive(int seed) {
        int w = 1024, h = 1024, cols = 8, rows = 10;
        float cw = w / (float) cols, rh = h / (float) rows;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint();
        c.drawColor(Color.BLACK);
        for (int r = 0; r < rows; r++) {
            for (int col = 0; col < cols; col++) {
                float rnd = hash(r * 29.3f + col * 11.7f + seed * 71f);
                if (rnd > 0.50f) {
                    p.setColor(rnd > 0.78f ? 0xFFFFE8B8 : 0xFFFFB55E);
                    float wx = col * cw + 22, wy = r * rh + 20, ww = cw - 44, wh = rh - 34;
                    c.drawRect(wx, wy, wx + ww, wy + wh, p);
                    p.setColor(0x44000000);
                    c.drawRect(wx, wy + wh * 0.48f, wx + ww, wy + wh * 0.48f + 3, p);
                }
            }
        }
        int id = upload(bmp, true);
        bmp.recycle();
        return id;
    }

    /* ==================== 大樓一樓商場櫥窗與大廳門面貼圖 ==================== */
    private void makeStorefrontTextures() {
        int w = 512, h = 256;
        Bitmap alb = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Bitmap emi = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas ca = new Canvas(alb), ce = new Canvas(emi);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        ca.drawColor(0xFF2B313B);
        ce.drawColor(Color.BLACK);

        // 頂部石材楣樑與招牌帶
        p.setColor(0xFF3E4652);
        ca.drawRect(0, 0, w, 46, p);
        p.setColor(0xFF1A1F26);
        ca.drawRect(0, 44, w, 54, p);

        // 4 個寬大落地玻璃櫥窗與大廳入口
        for (int i = 0; i < 4; i++) {
            float x = i * 128 + 12, ww = 104, y = 62, wh = 166;
            p.setShader(new LinearGradient(x, y, x, y + wh, 0xFF3D3428, 0xFF181C24, Shader.TileMode.CLAMP));
            ca.drawRect(x, y, x + ww, y + wh, p);
            p.setShader(null);
            // 落地窗反光與金屬門框
            p.setColor(0x22FFFFFF);
            ca.drawRect(x + 4, y + 4, x + 26, y + wh - 4, p);
            p.setColor(0xFF151920);
            ca.drawRect(x + ww * 0.5f - 2, y, x + ww * 0.5f + 2, y + wh, p);

            // 溫暖櫥窗發光
            p.setShader(new LinearGradient(x, y, x, y + wh, 0xFFFFDF9E, 0xFFCC8238, Shader.TileMode.CLAMP));
            ce.drawRect(x + 4, y + 4, x + ww - 4, y + wh - 12, p);
            p.setShader(null);
        }
        // 底部花崗岩基座
        p.setColor(0xFF232830);
        ca.drawRect(0, 228, w, h, p);

        storefrontTex = upload(alb, true);
        storefrontEmi = upload(emi, true);
        alb.recycle();
        emi.recycle();
    }

    /* ==================== 時代廣場風格高解析發光廣告看板 ==================== */
    private static int makeBillboardTexture(int style) {
        int w = 512, h = 256;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        int[][] grads = {
            {0xFF061B38, 0xFF0EA5E9},
            {0xFF3A0618, 0xFFF43F5E},
            {0xFF2E1404, 0xFFF59E0B},
            {0xFF052B2B, 0xFF14B8A6}
        };
        p.setShader(new LinearGradient(0, 0, w, h, grads[style][0], grads[style][1], Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);

        // 幾何動感設計元素
        p.setColor(0x38FFFFFF);
        c.drawCircle(w * 0.78f, h * 0.45f, 92, p);
        p.setColor(0x66FFFFFF);
        c.drawCircle(w * 0.78f, h * 0.45f, 52, p);

        // 科技感跑馬燈線條與都會文字塊
        p.setColor(0xEEFFFFFF);
        c.drawRoundRect(32, 42, 260, 74, 8, 8, p);
        p.setColor(0xAAFFFFFF);
        c.drawRoundRect(32, 92, 200, 114, 6, 6, p);
        c.drawRoundRect(32, 130, 150, 148, 6, 6, p);

        // 底部霓虹新聞跑馬條
        p.setColor(0xCC060A14);
        c.drawRect(0, h - 42, w, h, p);
        p.setColor(grads[style][1]);
        c.drawRect(0, h - 44, w, h - 40, p);
        p.setColor(0xDDFFFFFF);
        for (int x = 24; x < w - 24; x += 68) {
            c.drawRoundRect(x, h - 26, x + 44, h - 14, 4, 4, p);
        }

        // 外框金屬線
        p.setStyle(Paint.Style.STROKE);
        p.setColor(0x88FFFFFF);
        p.setStrokeWidth(6);
        c.drawRect(3, 3, w - 3, h - 3, p);

        int id = upload(bmp, false);
        bmp.recycle();
        return id;
    }

    /* ==================== 1024x1024 精細柏油路面、人行道與斑馬線 ==================== */
    private static int makeRoadTexture() {
        int w = 1024, h = 1024;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        c.drawColor(0xFF1A1E24);

        // 細緻柏油顆粒與微濕路面質感
        for (int i = 0; i < 14000; i++) {
            float x = hash(i * 1.13f) * w, y = hash(i * 2.71f) * h;
            int v = 20 + (int) (hash(i * 3.91f) * 28);
            p.setColor(Color.rgb(v, v + 1, v + 3));
            c.drawRect(x, y, x + 2.5f, y + 2.5f, p);
        }

        float pad = w * (9f / 58f);
        float blk = w - pad * 2f;

        // 車道輪胎磨耗痕跡
        p.setColor(0x16000000);
        c.drawRect(0, pad * 0.28f, w, pad * 0.72f, p);
        c.drawRect(0, h - pad * 0.72f, w, h - pad * 0.28f, p);
        c.drawRect(pad * 0.28f, 0, pad * 0.72f, h, p);
        c.drawRect(w - pad * 0.72f, 0, w - pad * 0.28f, h, p);

        // 人行道混凝土磚與路緣石
        p.setColor(0xFF6B727D);
        c.drawRect(pad, pad, pad + blk, pad + blk, p);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(0xFF939BA8);
        p.setStrokeWidth(7);
        c.drawRect(pad + 3.5f, pad + 3.5f, pad + blk - 3.5f, pad + blk - 3.5f, p);
        p.setColor(0x28000000);
        p.setStrokeWidth(2f);
        for (float i = pad; i <= w - pad; i += 38) {
            c.drawLine(i, pad, i, h - pad, p);
            c.drawLine(pad, i, w - pad, i, p);
        }
        p.setStyle(Paint.Style.FILL);

        // 雙黃線
        p.setColor(0xFFDDA628);
        c.drawRect(0, 4, w, 9, p); c.drawRect(0, h - 9, w, h - 4, p);
        c.drawRect(4, 0, 9, h, p); c.drawRect(w - 9, 0, w - 4, h, p);

        // 白色虛線車道
        p.setColor(0xC4EEF4FC);
        for (float i = pad + 34; i < w - pad - 34; i += 54) {
            c.drawRect(i, pad * 0.5f, i + 26, pad * 0.5f + 4.5f, p);
            c.drawRect(i, h - pad * 0.5f, i + 26, h - pad * 0.5f + 4.5f, p);
            c.drawRect(pad * 0.5f, i, pad * 0.5f + 4.5f, i + 26, p);
            c.drawRect(w - pad * 0.5f, i, w - pad * 0.5f + 4.5f, i + 26, p);
        }

        // 十字路口斑馬線 + 停止線
        p.setColor(0xD8EEF4FC);
        for (float k = 22; k < pad - 14; k += 18) {
            c.drawRect(pad + 10, k, pad + 44, k + 9, p);
            c.drawRect(w - pad - 44, k, w - pad - 10, k + 9, p);
            c.drawRect(pad + 10, h - k - 9, pad + 44, h - k, p);
            c.drawRect(w - pad - 44, h - k - 9, w - pad - 10, h - k, p);
        }
        // 人孔蓋細節
        p.setColor(0xFF2D333B);
        c.drawCircle(pad * 0.65f, pad * 0.65f, 11, p);
        c.drawCircle(w - pad * 0.65f, h - pad * 0.65f, 11, p);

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

    private static int makeChestTexture(Bitmap redBmp, Bitmap blueBmp) {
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
