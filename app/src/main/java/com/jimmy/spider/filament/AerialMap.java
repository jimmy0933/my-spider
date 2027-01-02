package com.jimmy.spider.filament;

import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.ConnectivityManager;
import android.net.http.HttpResponseCache;
import com.google.android.filament.Engine;
import com.google.android.filament.MaterialInstance;
import com.google.android.filament.Texture;
import com.google.android.filament.TextureSampler;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * 真實空拍影像：遊戲進行中才向內政部國土測繪中心的公開 WMTS 取得鏡頭附近的正射影像，貼在屋頂、公園與山坡。
 * 影像不包進 App。沒有網路時 valid 保持 0，畫面就用原本畫好的顏色。
 * 三個層級各是 8x8 張圖磚的環狀貼圖：19 級(0.27 公尺/點)、17 級、15 級。
 */
final class AerialMap {
    private static final String URL_FMT = "https://wmts.nlsc.gov.tw/wmts/PHOTO2/default/GoogleMapsCompatible/";
    private static final int[] ZOOM = {19, 17, 15};
    private static final int N = 8, T = 256, MIPS = 4, LEVELS = 3, WORKERS = 3;
    private static final double LAT0 = 25.0568, LON0 = 121.5285, KX = Math.cos(Math.toRadians(LAT0)) * 111320.0, KZ = 110760.0;
    private static final double WORLD = T * (double) (1 << 19), UNIT = N * T;
    private static final long NONE = -1;
    private static final int[] BAYER = {0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5};

    private static final class Result { int lv; long key; ByteBuffer pixels; }

    private final Engine engine;
    private final MaterialInstance mi;
    private final Texture[] tex = new Texture[LEVELS];
    private final Texture valid, veil;
    private final long[][] want = new long[LEVELS][N * N], have = new long[LEVELS][N * N], busy = new long[LEVELS][N * N];
    private final long[][] retryAt = new long[LEVELS][N * N];
    private final float[][] fade = new float[LEVELS][N * N];
    private final ConcurrentLinkedQueue<Result> done = new ConcurrentLinkedQueue<>();
    private final Object lock = new Object();
    private final int[] lut = new int[256];
    private final double baseX, baseY;
    private double camTx, camTy;
    private volatile boolean running = true, paused = false;
    private boolean fine = true, dirty = true;
    private int failures = 0;
    private long quietUntil = 0;
    private final ConnectivityManager net;
    private float netCheck = 0f, mipWait = 0f;
    private int stale = 0;

    AerialMap(Context ctx, AssetManager am, Engine engine, MaterialInstance mi) {
        this.engine = engine;
        this.mi = mi;
        net = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
        // 空拍照比遊戲畫面暗且偏灰，先提亮
        for (int i = 0; i < 256; i++) {
            double v = Math.max(0, i / 255.0 - 0.035) / 0.965;
            lut[i] = (int) Math.round(255 * Math.min(1, 1.08 * Math.pow(v, 0.68)));
        }
        double align = UNIT * 16;      // 三個層級共用的對齊點
        baseX = Math.floor(px(-3000) / align) * align;
        baseY = Math.floor(py(-6000) / align) * align;
        TextureSampler rep = new TextureSampler(TextureSampler.MinFilter.LINEAR_MIPMAP_LINEAR, TextureSampler.MagFilter.LINEAR, TextureSampler.WrapMode.REPEAT);
        rep.setAnisotropy(4f);
        for (int l = 0; l < LEVELS; l++) {
            tex[l] = new Texture.Builder().width(N * T).height(N * T).levels(MIPS).sampler(Texture.Sampler.SAMPLER_2D).format(Texture.InternalFormat.RGB565)
                .usage(Texture.Usage.DEFAULT | Texture.Usage.GEN_MIPMAPPABLE).build(engine);
            mi.setParameter("aerial" + l, tex[l], rep);
            for (int i = 0; i < N * N; i++) { want[l][i] = have[l][i] = busy[l][i] = NONE; }
        }
        valid = new Texture.Builder().width(N).height(N).levels(1).sampler(Texture.Sampler.SAMPLER_2D).format(Texture.InternalFormat.RGBA8).build(engine);
        mi.setParameter("aerialValid", valid, new TextureSampler(TextureSampler.MinFilter.NEAREST, TextureSampler.MagFilter.NEAREST, TextureSampler.WrapMode.REPEAT));
        veil = loadVeil(am);
        mi.setParameter("aerialVeil", veil, new TextureSampler(TextureSampler.MinFilter.LINEAR, TextureSampler.MagFilter.LINEAR, TextureSampler.WrapMode.CLAMP_TO_EDGE));
        uploadValid();
        try {
            if (HttpResponseCache.getInstalled() == null) HttpResponseCache.install(new File(ctx.getCacheDir(), "http"), 48L << 20);   // 依伺服器指定的期限做一般瀏覽器快取
        } catch (Exception ignored) { }
        for (int i = 0; i < WORKERS; i++) {
            Thread t = new Thread(this::work, "aerial-" + i);
            t.setPriority(Thread.MIN_PRIORITY);
            t.setDaemon(true);
            t.start();
        }
    }

    private static double px(double x) { return (LON0 + x / KX + 180.0) / 360.0 * WORLD; }
    private static double py(double z) {
        double la = Math.toRadians(LAT0 - z / KZ), t = Math.tan(la);
        return (1.0 - Math.log(t + Math.sqrt(t * t + 1.0)) / Math.PI) / 2.0 * WORLD;
    }

    /** 被打馬賽克的範圍（機場、管制區）不用影像 */
    private Texture loadVeil(AssetManager am) {
        int w = 1, h = 1;
        float x0 = 0, z0 = 0, st = 1;
        ByteBuffer b = null;
        try (DataInputStream in = new DataInputStream(am.open("city/veil.bin"))) {
            x0 = in.readFloat(); z0 = in.readFloat(); w = in.readInt(); h = in.readInt(); st = in.readFloat();
            byte[] d = new byte[w * h];
            in.readFully(d);
            b = ByteBuffer.allocateDirect(d.length);
            b.put(d).flip();
        } catch (Exception e) {
            w = h = 1;
            b = ByteBuffer.allocateDirect(1);      // 讀不到就整張不用影像
        }
        Texture t = new Texture.Builder().width(w).height(h).levels(1).sampler(Texture.Sampler.SAMPLER_2D).format(Texture.InternalFormat.R8).build(engine);
        t.setImage(engine, 0, new Texture.PixelBufferDescriptor(b, Texture.Format.R, Texture.Type.UBYTE, 1));
        mi.setParameter("veilMap", x0, z0, 1f / (w * st), 1f / (h * st));
        return t;
    }

    /** 每一格畫面呼叫一次（主執行緒） */
    void update(float camX, float camZ, float dt) {
        double cx = px(camX), cy = py(camZ);
        double sx = WORLD / 360.0 / KX / UNIT, sy = (py(camZ + 50) - py(camZ - 50)) / 100.0 / UNIT;
        mi.setParameter("aerialMap", (float) ((cx - baseX) / UNIT - camX * sx), (float) ((cy - baseY) / UNIT - camZ * sy), (float) sx, (float) sy);
        mi.setParameter("aerialCam", camX, camZ);
        netCheck -= dt;
        if (netCheck <= 0f) {          // 用行動網路時不抓最細的一層，省流量
            netCheck = 5f;
            boolean f = true;
            try { f = net == null || !net.isActiveNetworkMetered(); } catch (Exception ignored) { }
            synchronized (lock) { fine = f; lock.notifyAll(); }
        }
        boolean news = false;
        synchronized (lock) {
            camTx = cx; camTy = cy;
            for (int l = 0; l < LEVELS; l++) {
                double s = T * (double) (1 << (19 - ZOOM[l]));
                int x0 = (int) Math.round(cx / s) - N / 2, y0 = (int) Math.round(cy / s) - N / 2;
                for (int y = y0; y < y0 + N; y++) for (int x = x0; x < x0 + N; x++) {
                    int i = (y & 7) * N + (x & 7);
                    long k = ((long) y << 32) | x;
                    if (want[l][i] == k) continue;
                    want[l][i] = k;
                    retryAt[l][i] = 0;
                    if (have[l][i] == k) { if ((stale >> l & 1) == 0) fade[l][i] = Math.max(fade[l][i], 0.004f); }          // 又走回來，貼圖還在
                    else if (fade[l][i] != 0f) { fade[l][i] = 0f; dirty = true; }
                    news = true;
                }
            }
            if (news) lock.notifyAll();
        }
        for (int n = 0; n < 2; n++) {
            Result r = done.poll();
            if (r == null) break;
            int x = (int) r.key & 7, y = (int) (r.key >> 32) & 7, i = y * N + x;
            synchronized (lock) {
                if (want[r.lv][i] != r.key) { if (busy[r.lv][i] == r.key) busy[r.lv][i] = NONE; continue; }
                have[r.lv][i] = r.key;
            }
            // 列寬要明講，不然函式庫會用整張貼圖的寬度檢查資料量；它對縮圖層級的局部更新也會算錯，所以縮圖交給顯示晶片產生
            tex[r.lv].setImage(engine, 0, x * T, y * T, T, T, new Texture.PixelBufferDescriptor(r.pixels, Texture.Format.RGB, Texture.Type.USHORT_565, 2, 0, 0, T, null, null));
            stale |= 1 << r.lv;
        }
        mipWait -= dt;
        if (stale != 0 && mipWait <= 0f) {       // 幾張一起產生縮圖，做完才開始淡入
            mipWait = 0.25f;
            for (int l = 0; l < LEVELS; l++) {
                if ((stale >> l & 1) == 0) continue;
                tex[l].generateMipmaps(engine);
                for (int i = 0; i < N * N; i++) if (fade[l][i] == 0f && have[l][i] != NONE && have[l][i] == want[l][i]) fade[l][i] = 0.004f;
            }
            stale = 0;
        }
        for (int l = 0; l < LEVELS; l++) for (int i = 0; i < N * N; i++) {
            if (fade[l][i] > 0f && fade[l][i] < 1f) { fade[l][i] = Math.min(1f, fade[l][i] + Math.min(dt, 0.1f) * 2.5f); dirty = true; }
        }
        if (dirty) uploadValid();
    }

    private void uploadValid() {
        ByteBuffer b = ByteBuffer.allocateDirect(N * N * 4);
        for (int i = 0; i < N * N; i++) for (int l = 0; l < 4; l++) b.put((byte) (l < LEVELS ? (enabled ? (int) (fade[l][i] * 255f) : 0) : 255));
        b.flip();
        valid.setImage(engine, 0, new Texture.PixelBufferDescriptor(b, Texture.Format.RGBA, Texture.Type.UBYTE));
        dirty = false;
    }

    private boolean enabled = true, appPaused;

    /** 設定裡關掉空拍影像：不再下載，已經有的也不顯示 */
    void setEnabled(boolean on) {
        enabled = on;
        paused = appPaused || !on;
        synchronized (lock) { lock.notifyAll(); }
        uploadValid();
    }

    void setPaused(boolean p) {
        appPaused = p;
        paused = p || !enabled;
        synchronized (lock) { lock.notifyAll(); }
        HttpResponseCache c = p ? HttpResponseCache.getInstalled() : null;
        if (c != null) new Thread(c::flush).start();
    }

    /** 先粗後細、先近後遠 */
    private int[] next() throws InterruptedException {
        synchronized (lock) {
            while (running) {
                long now = System.currentTimeMillis();
                if (!paused && now >= quietUntil) {
                    int bl = -1, bi = 0;
                    double best = 1e30;
                    for (int l = LEVELS - 1; l >= (fine ? 0 : 1); l--) {
                        double s = T * (double) (1 << (19 - ZOOM[l]));
                        for (int i = 0; i < N * N; i++) {
                            long k = want[l][i];
                            if (k == NONE || k == have[l][i] || k == busy[l][i] || now < retryAt[l][i]) continue;
                            double dx = ((int) k + 0.5) - camTx / s, dy = ((int) (k >> 32) + 0.5) - camTy / s;
                            double p = Math.sqrt(dx * dx + dy * dy) * (l == 0 ? 1.0 : 0.6) + (l == 0 ? 1.5 : 0.0);
                            if (p < best) { best = p; bl = l; bi = i; }
                        }
                    }
                    if (bl >= 0) { busy[bl][bi] = want[bl][bi]; return new int[]{bl, bi}; }
                }
                lock.wait(2000);
            }
            return null;
        }
    }

    private void work() {
        try {
            for (int[] j; (j = next()) != null; ) {
                int l = j[0], i = j[1];
                long k;
                synchronized (lock) { k = busy[l][i]; }
                Result r = null;
                boolean gone = false;
                try { r = fetch(l, k); gone = r == null; } catch (Exception | OutOfMemoryError ignored) { }
                synchronized (lock) {
                    if (r != null) { failures = 0; done.add(r); }
                    else {
                        long now = System.currentTimeMillis();
                        if (want[l][i] == k) retryAt[l][i] = now + (gone ? 600_000 : 15_000);
                        if (!gone && ++failures >= 6) { failures = 0; quietUntil = now + 20_000; }       // 沒網路就先休息
                    }
                }
                if (r != null) Thread.sleep(15);
                synchronized (lock) { if (r == null && busy[l][i] == k) busy[l][i] = NONE; }
            }
        } catch (InterruptedException ignored) { }
    }

    private static int sat(int y, int c) { return Math.max(0, Math.min(255, c + (c - y) * 3 / 10)); }

    private Result fetch(int l, long k) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(URL_FMT + ZOOM[l] + "/" + (int) (k >> 32) + "/" + (int) k).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(12000);
        byte[] d;
        int code = c.getResponseCode();
        if (code == 404 || code == 400) return null;
        if (code != 200) throw new java.io.IOException("HTTP " + code);
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream o = new ByteArrayOutputStream(32768);
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) { o.write(b, 0, n); if (o.size() > 2_000_000) throw new java.io.IOException("too big"); }
            d = o.toByteArray();
        }
        Bitmap bmp = BitmapFactory.decodeByteArray(d, 0, d.length);
        if (bmp == null || bmp.getWidth() != T || bmp.getHeight() != T) return null;
        int[] p = new int[T * T];
        bmp.getPixels(p, 0, T, 0, 0, T, T);
        bmp.recycle();
        Result r = new Result();
        r.lv = l;
        r.key = k;
        for (int i = 0; i < p.length; i++) {
            int R = lut[p[i] >> 16 & 255], G = lut[p[i] >> 8 & 255], B = lut[p[i] & 255], y = (R * 77 + G * 150 + B * 29) >> 8;
            int cool = Math.max(0, B - Math.max(R, G)) * (255 - y) / 255;        // 陰影偏藍，往中性拉
            R += cool / 2 + 4; G += cool / 2 + 3; B -= cool * 3 / 4 + 7;
            y = (R * 77 + G * 150 + B * 29) >> 8;                                // 去霧後稍微加飽和
            p[i] = sat(y, R) << 16 | sat(y, G) << 8 | sat(y, B);
        }
        ByteBuffer o = ByteBuffer.allocateDirect(T * T * 2).order(ByteOrder.nativeOrder());
        for (int y = 0; y < T; y++) for (int x = 0; x < T; x++) {
            int v = p[y * T + x], t = BAYER[(y & 3) * 4 + (x & 3)];       // 抖色，避免 16 位元色階斷層
            int R = Math.min(255, (v >> 16 & 255) + t / 2), G = Math.min(255, (v >> 8 & 255) + t / 4), B = Math.min(255, (v & 255) + t / 2);
            o.putShort((short) ((R >> 3) << 11 | (G >> 2) << 5 | B >> 3));
        }
        o.flip();
        r.pixels = o;
        return r;
    }

    /** 停止下載；貼圖要等用到它的材質銷毀後才能刪 */
    void stop() {
        running = false;
        synchronized (lock) { lock.notifyAll(); }
    }

    void destroyTextures() {
        for (Texture t : tex) engine.destroyTexture(t);
        engine.destroyTexture(valid);
        engine.destroyTexture(veil);
    }
}
