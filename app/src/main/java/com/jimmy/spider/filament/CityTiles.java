package com.jimmy.spider.filament;

import android.content.res.AssetManager;
import android.util.Log;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 讀取 tools/city 產生的城市區塊檔（差值＋位元組平面），在背景執行緒還原成可以直接上傳的頂點資料。 */
final class CityTiles {
    static final float SIZE = 480f;

    /** 一個網格：位置 float3、切線 short4、UV float2、顏色 ubyte4，共 32 位元組一個頂點 */
    static final class Mesh {
        int mat, kind, ti, tj, vertexCount, indexCount;
        final float[] box = new float[6];
        ByteBuffer vertices, indices;
    }

    final HashSet<String> available = new HashSet<>();
    private final AssetManager assets;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "city-tiles");
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });

    interface Done { void onTile(String name, ArrayList<Mesh> meshes); }

    CityTiles(AssetManager am) throws IOException {
        assets = am;
        for (String f : am.list("city")) if (f.startsWith("t_")) available.add(f.substring(0, f.length() - 4));
    }

    static String name(int i, int j) { return "t_" + i + "_" + j; }

    void request(String name, Done done) {
        worker.execute(() -> {
            ArrayList<Mesh> m = null;
            try { m = read(assets, name); }
            catch (IOException | RuntimeException | OutOfMemoryError e) { Log.e("CityTiles", "tile " + name, e); }      // 記憶體不足也要回報，否則後面的區塊全都等不到
            done.onTile(name, m == null ? new ArrayList<>() : m);
        });
    }

    void shutdown() { worker.shutdownNow(); }

    static ArrayList<Mesh> read(AssetManager am, String name) throws IOException {
        try (InputStream is = am.open("city/" + name + ".bin")) {
            return decode(new DataInputStream(new java.io.BufferedInputStream(is, 1 << 16)));
        }
    }

    static ArrayList<Mesh> decode(DataInputStream in) throws IOException {
        int n = in.readInt();
        ArrayList<Mesh> out = new ArrayList<>(n);
        byte[] buf = new byte[1 << 16];
        float[] f = new float[10];
        for (int q = 0; q < n; q++) {
            Mesh m = new Mesh();
            m.mat = in.readUnsignedByte(); m.kind = in.readUnsignedByte(); m.ti = in.readShort(); m.tj = in.readShort();
            for (int k = 0; k < 10; k++) f[k] = in.readFloat();
            System.arraycopy(f, 0, m.box, 0, 6);
            int nv = m.vertexCount = in.readInt(), ni = m.indexCount = in.readInt(), need = Math.max(nv * 2, ni * 4);
            if (buf.length < need) buf = new byte[need + need / 2];
            ByteBuffer v = ByteBuffer.allocateDirect(nv * 32).order(ByteOrder.nativeOrder());
            for (int c = 0; c < 5; c++) {                       // x y z u v
                in.readFully(buf, 0, nv * 2);
                float lo = c < 3 ? f[c] : f[6 + c - 3], hi = c < 3 ? f[c + 3] : f[8 + c - 3], k = (hi - lo) / 65535f;
                int off = c < 3 ? c * 4 : 20 + (c - 3) * 4, a = 0;
                for (int i = 0; i < nv; i++) {
                    a += (buf[i] & 255) | (buf[nv + i] & 255) << 8;
                    v.putFloat(i * 32 + off, lo + (a & 0xffff) * k);
                }
            }
            for (int c = 0; c < 4; c++) {                       // 切線四元數
                in.readFully(buf, 0, nv * 2);
                int a = 0;
                for (int i = 0; i < nv; i++) {
                    a += (buf[i] & 255) | (buf[nv + i] & 255) << 8;
                    v.putShort(i * 32 + 12 + c * 2, (short) a);
                }
            }
            for (int c = 0; c < 4; c++) {                       // 顏色
                in.readFully(buf, 0, nv);
                int a = 0;
                for (int i = 0; i < nv; i++) { a += buf[i]; v.put(i * 32 + 28 + c, (byte) a); }
            }
            in.readFully(buf, 0, ni * 4);
            ByteBuffer ix = ByteBuffer.allocateDirect(ni * 4).order(ByteOrder.nativeOrder());
            IntBuffer ib = ix.asIntBuffer();
            int a = 0;
            for (int i = 0; i < ni; i++) {
                a += (buf[i] & 255) | (buf[ni + i] & 255) << 8 | (buf[2 * ni + i] & 255) << 16 | (buf[3 * ni + i] & 255) << 24;
                ib.put(i, a);
            }
            m.vertices = v; m.indices = ix;
            out.add(m);
        }
        return out;
    }
}
