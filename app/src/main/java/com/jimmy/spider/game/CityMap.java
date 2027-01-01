package com.jimmy.spider.game;

import java.io.DataInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * 台北市中山區的真實地圖（由 tools/city/build_city.py 從 OpenStreetMap 產生）：
 * 建築輪廓、道路網、人行道、路樹與光環點。座標 x=東、z=南，單位公尺。
 */
public final class CityMap {
    public static final float HALF = 720f;
    private static final float CELL = 40f;
    private static final int N = 38;

    public static final class Solid {
        public int id, nameId;
        public float[] x, z;           // 外側法線 = (dz, -dx)
        public float base, h, minX, maxX, minZ, maxZ;
        public float[][] zipPoints;
        int stamp;

        public boolean contains(float px, float pz) {
            if (px < minX || px > maxX || pz < minZ || pz > maxZ) return false;
            boolean in = false;
            for (int i = 0, j = x.length - 1; i < x.length; j = i++) {
                if ((z[i] > pz) != (z[j] > pz) && px < (x[j] - x[i]) * (pz - z[i]) / (z[j] - z[i]) + x[i]) in = !in;
            }
            return in;
        }

        /** 牆上離 (px,pz) 最近的點，out = {x, z, 外側法線x, 外側法線z, 距離} */
        public void nearest(float px, float pz, float[] out) {
            float best = Float.MAX_VALUE;
            for (int i = 0, n = x.length; i < n; i++) {
                int k = (i + 1) % n;
                float ex = x[k] - x[i], ez = z[k] - z[i], l2 = ex * ex + ez * ez;
                if (l2 < 1e-4f) continue;
                float t = CityWorld.clamp(((px - x[i]) * ex + (pz - z[i]) * ez) / l2, 0f, 1f);
                float cx = x[i] + ex * t, cz = z[i] + ez * t;
                float d = (px - cx) * (px - cx) + (pz - cz) * (pz - cz);
                if (d < best) {
                    best = d;
                    float l = (float) Math.sqrt(l2);
                    out[0] = cx; out[1] = cz; out[2] = ez / l; out[3] = -ex / l;
                }
            }
            out[4] = (float) Math.sqrt(best);
        }
    }

    public static final class Edge {
        public int a, b, kind, nameId;  // kind: 1 巷弄 2 次要 3 主要 4 高架
        public float width, len;
        public boolean oneway;
    }

    public Solid[] solids;
    public float[] nx, nz, ny;
    public Edge[] edges;
    public int[][] out;                 // 每個節點可走的路：edge*2 + (反向?1:0)
    public float[][] walks, trees, rings;
    public String[] names;
    private final int[][] grid = new int[N * N][];
    private int stamp = 0;
    public final Solid[] hits = new Solid[4096];

    public static CityMap read(DataInputStream in) throws IOException {
        CityMap m = new CityMap();
        int n = in.readInt();
        m.solids = new Solid[n];
        int[] cnt = new int[N * N];
        for (int i = 0; i < n; i++) {
            Solid s = new Solid();
            s.id = i; s.base = in.readFloat(); s.h = in.readFloat(); s.nameId = in.readUnsignedShort();
            int k = in.readUnsignedShort();
            s.x = new float[k]; s.z = new float[k];
            s.minX = s.minZ = Float.MAX_VALUE; s.maxX = s.maxZ = -Float.MAX_VALUE;
            for (int j = 0; j < k; j++) {
                s.x[j] = in.readFloat(); s.z[j] = in.readFloat();
                s.minX = Math.min(s.minX, s.x[j]); s.maxX = Math.max(s.maxX, s.x[j]);
                s.minZ = Math.min(s.minZ, s.z[j]); s.maxZ = Math.max(s.maxZ, s.z[j]);
            }
            s.zipPoints = zipPoints(s);
            m.solids[i] = s;
        }
        for (int pass = 0; pass < 2; pass++) {
            if (pass == 1) for (int c = 0; c < cnt.length; c++) { m.grid[c] = new int[cnt[c]]; cnt[c] = 0; }
            for (Solid s : m.solids) {
                for (int gx = cell(s.minX); gx <= cell(s.maxX); gx++) for (int gz = cell(s.minZ); gz <= cell(s.maxZ); gz++) {
                    int c = gx * N + gz;
                    if (pass == 1) m.grid[c][cnt[c]] = s.id;
                    cnt[c]++;
                }
            }
        }
        n = in.readInt();
        m.nx = new float[n]; m.nz = new float[n]; m.ny = new float[n];
        for (int i = 0; i < n; i++) { m.nx[i] = in.readFloat(); m.nz[i] = in.readFloat(); m.ny[i] = in.readFloat(); }
        int[] deg = new int[n];
        n = in.readInt();
        m.edges = new Edge[n];
        for (int i = 0; i < n; i++) {
            Edge e = new Edge();
            e.a = in.readInt(); e.b = in.readInt(); e.width = in.readFloat(); e.kind = in.readUnsignedByte();
            e.oneway = in.readUnsignedByte() != 0; e.nameId = in.readUnsignedShort();
            e.len = (float) Math.hypot(m.nx[e.b] - m.nx[e.a], m.nz[e.b] - m.nz[e.a]);
            m.edges[i] = e;
            deg[e.a]++; if (!e.oneway) deg[e.b]++;
        }
        m.out = new int[deg.length][];
        for (int i = 0; i < deg.length; i++) { m.out[i] = new int[deg[i]]; deg[i] = 0; }
        for (int i = 0; i < n; i++) {
            Edge e = m.edges[i];
            m.out[e.a][deg[e.a]++] = i * 2;
            if (!e.oneway) m.out[e.b][deg[e.b]++] = i * 2 + 1;
        }
        m.walks = table(in, 4); m.trees = table(in, 3); m.rings = table(in, 3);
        m.names = new String[in.readInt()];
        for (int i = 0; i < m.names.length; i++) {
            byte[] b = new byte[in.readUnsignedShort()];
            in.readFully(b);
            m.names[i] = new String(b, StandardCharsets.UTF_8);
        }
        return m;
    }

    private static float[][] table(DataInputStream in, int w) throws IOException {
        float[][] t = new float[in.readInt()][w];
        for (float[] r : t) for (int i = 0; i < w; i++) r[i] = in.readFloat();
        return t;
    }

    /** 屋頂角落往內縮 1.2 公尺的落腳點 */
    private static float[][] zipPoints(Solid s) {
        int n = s.x.length, c = 0;
        float[][] r = new float[n][];
        for (int i = 0; i < n && c < 8; i++) {
            int p = (i + n - 1) % n, q = (i + 1) % n;
            float ax = s.x[p] - s.x[i], az = s.z[p] - s.z[i], bx = s.x[q] - s.x[i], bz = s.z[q] - s.z[i];
            float la = (float) Math.hypot(ax, az), lb = (float) Math.hypot(bx, bz);
            if (la < 3f || lb < 3f) continue;
            float dx = ax / la + bx / lb, dz = az / la + bz / lb, l = (float) Math.hypot(dx, dz);
            if (l < 0.5f) continue;
            float x = s.x[i] + dx / l * 1.9f, z = s.z[i] + dz / l * 1.9f;
            if (s.contains(x, z)) r[c++] = new float[]{x, s.h, z};
        }
        return Arrays.copyOf(r, c);
    }

    private static int cell(float v) { return Math.max(0, Math.min(N - 1, (int) ((v + N * CELL * 0.5f) / CELL))); }

    /** 找出範圍內的建築，結果放在 hits，回傳數量 */
    public int query(float x0, float z0, float x1, float z1) {
        stamp++;
        int c = 0;
        for (int gx = cell(Math.min(x0, x1)); gx <= cell(Math.max(x0, x1)); gx++) for (int gz = cell(Math.min(z0, z1)); gz <= cell(Math.max(z0, z1)); gz++) {
            for (int id : grid[gx * N + gz]) {
                Solid s = solids[id];
                if (s.stamp == stamp) continue;
                s.stamp = stamp;
                if (s.maxX < Math.min(x0, x1) || s.minX > Math.max(x0, x1) || s.maxZ < Math.min(z0, z1) || s.minZ > Math.max(z0, z1)) continue;
                if (c < hits.length) hits[c++] = s;
            }
        }
        return c;
    }

    /** 射線打到建築的距離，沒打到回傳 -1。(dx,dy,dz) 必須是單位向量 */
    public float raycast(float ox, float oy, float oz, float dx, float dy, float dz, float max) {
        int c = query(ox, oz, ox + dx * max, oz + dz * max);
        float best = max;
        for (int k = 0; k < c; k++) {
            Solid s = hits[k];
            if (oy > s.h && oy + dy * best > s.h) continue;
            for (int i = 0, n = s.x.length; i < n; i++) {
                int j = (i + 1) % n;
                float ex = s.x[j] - s.x[i], ez = s.z[j] - s.z[i];
                float den = dx * ez - dz * ex;
                if (den >= -1e-7f) continue;          // 只打正面
                float qx = s.x[i] - ox, qz = s.z[i] - oz;
                float t = (qx * ez - qz * ex) / den, u = (qx * dz - qz * dx) / den;
                if (t <= 0f || t >= best || u < 0f || u > 1f) continue;
                float y = oy + dy * t;
                if (y >= s.base && y <= s.h) best = t;
            }
            float py = dy < 0 ? s.h : s.base;
            if (Math.abs(dy) > 1e-5f && (dy < 0 ? oy > py : oy < py)) {
                float t = (py - oy) / dy;
                if (t > 0f && t < best && s.contains(ox + dx * t, oz + dz * t)) best = t;
            }
        }
        return best < max ? best : -1f;
    }

    public boolean blocked(float ax, float ay, float az, float bx, float by, float bz) {
        float dx = bx - ax, dy = by - ay, dz = bz - az, l = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        return l > 0.5f && raycast(ax, ay, az, dx / l, dy / l, dz / l, l - 0.4f) > 0f;
    }

    public Solid find(String name) {
        Solid best = null;      // 同名的有主樓與裙樓，取最高的
        for (Solid s : solids) if (names[s.nameId].equals(name) && s.zipPoints.length > 0 && (best == null || s.h > best.h)) best = s;
        return best;
    }
}
