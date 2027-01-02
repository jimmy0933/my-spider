package com.jimmy.spider.game;

import java.io.DataInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Random;

/**
 * 整個台北市中山區的真實地圖（由 tools/city/build_city.py 產生）：
 * 建築輪廓、道路網、人行道、路樹、光環點、地形與河面。座標 x=東、z=南，單位公尺。
 */
public final class CityMap {
    private static final float CELL = 40f, BUCKET = 120f;
    public static final int OUTSIDE = 0, LAND = 1, WATER = 2;
    private float minX, minZ;
    private int nX, nZ, bX, bZ;
    private float terX, terZ, terStep, maskX, maskZ, maskStep;
    private int terNx, terNz, maskNx, maskNz;
    private short[] ter;
    private byte[] mask;
    /** 道路與人行步道依 120 公尺分格，找附近的路不必掃過整個行政區 */
    private int[][] edgeBucket, walkBucket;

    /** 騎樓的高度（與 tools/city/arcade.py 一致） */
    public static final float ARCADE_H = 3.05f;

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
    private int[][] grid;
    private int stamp = 0;
    public final Solid[] hits = new Solid[4096];

    public static CityMap read(DataInputStream in) throws IOException {
        CityMap m = new CityMap();
        int n = in.readInt();
        m.solids = new Solid[n];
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
            s.zipPoints = s.base == 0f && s.h == ARCADE_H ? new float[0][] : zipPoints(s);      // 騎樓的一樓上面還有樓層，不能飛過去站
            m.solids[i] = s;
        }
        float maxX = -Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
        m.minX = m.minZ = Float.MAX_VALUE;
        for (Solid s : m.solids) {
            m.minX = Math.min(m.minX, s.minX); m.minZ = Math.min(m.minZ, s.minZ);
            maxX = Math.max(maxX, s.maxX); maxZ = Math.max(maxZ, s.maxZ);
        }
        m.nX = (int) ((maxX - m.minX) / CELL) + 1; m.nZ = (int) ((maxZ - m.minZ) / CELL) + 1;
        m.bX = (int) ((maxX - m.minX) / BUCKET) + 1; m.bZ = (int) ((maxZ - m.minZ) / BUCKET) + 1;
        m.grid = new int[m.nX * m.nZ][];
        int[] cnt = new int[m.nX * m.nZ];
        for (int pass = 0; pass < 2; pass++) {
            if (pass == 1) for (int c = 0; c < cnt.length; c++) { m.grid[c] = new int[cnt[c]]; cnt[c] = 0; }
            for (Solid s : m.solids) {
                for (int gx = m.cx(s.minX); gx <= m.cx(s.maxX); gx++) for (int gz = m.cz(s.minZ); gz <= m.cz(s.maxZ); gz++) {
                    int c = gx * m.nZ + gz;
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
        m.terX = in.readFloat(); m.terZ = in.readFloat(); m.terNx = in.readInt(); m.terNz = in.readInt(); m.terStep = in.readFloat();
        m.ter = new short[m.terNx * m.terNz];
        for (int i = 0; i < m.ter.length; i++) m.ter[i] = in.readShort();
        m.maskX = in.readFloat(); m.maskZ = in.readFloat(); m.maskNx = in.readInt(); m.maskNz = in.readInt(); m.maskStep = in.readFloat();
        m.mask = new byte[m.maskNx * m.maskNz];
        in.readFully(m.mask);
        float[] x = new float[m.edges.length], z = new float[m.edges.length];
        for (int i = 0; i < x.length; i++) { Edge e = m.edges[i]; x[i] = (m.nx[e.a] + m.nx[e.b]) * 0.5f; z[i] = (m.nz[e.a] + m.nz[e.b]) * 0.5f; }
        m.edgeBucket = m.fill(x.length, x, z);
        x = new float[m.walks.length]; z = new float[m.walks.length];
        for (int i = 0; i < x.length; i++) { x[i] = m.walks[i][0]; z[i] = m.walks[i][1]; }
        m.walkBucket = m.fill(x.length, x, z);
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

    private int cx(float v) { return Math.max(0, Math.min(nX - 1, (int) ((v - minX) / CELL))); }
    private int cz(float v) { return Math.max(0, Math.min(nZ - 1, (int) ((v - minZ) / CELL))); }

    private int bucket(float x, float z) {
        return Math.max(0, Math.min(bX - 1, (int) ((x - minX) / BUCKET))) * bZ + Math.max(0, Math.min(bZ - 1, (int) ((z - minZ) / BUCKET)));
    }

    private int[][] fill(int n, float[] x, float[] z) {
        int[] c = new int[bX * bZ];
        for (int i = 0; i < n; i++) c[bucket(x[i], z[i])]++;
        int[][] b = new int[c.length][];
        for (int i = 0; i < c.length; i++) { b[i] = new int[c[i]]; c[i] = 0; }
        for (int i = 0; i < n; i++) { int k = bucket(x[i], z[i]); b[k][c[k]++] = i; }
        return b;
    }

    private int pick(int[][] b, float x, float z, float radius, Random r) {
        for (int t = 0; t < 12; t++) {
            int[] l = b[bucket(x + (r.nextFloat() * 2f - 1f) * radius, z + (r.nextFloat() * 2f - 1f) * radius)];
            if (l.length > 0) return l[r.nextInt(l.length)];
        }
        return -1;
    }

    /** 隨機挑一條附近的路／人行步道，附近沒有就回傳 -1 */
    public int randomEdge(float x, float z, float radius, Random r) { return pick(edgeBucket, x, z, radius, r); }
    public int randomWalk(float x, float z, float radius, Random r) { return pick(walkBucket, x, z, radius, r); }

    /** 附近一圈格子裡的所有道路 */
    public int[][] edgesNear(float x, float z) {
        int[][] o = new int[9][];
        for (int i = 0; i < 9; i++) o[i] = edgeBucket[bucket(x + (i % 3 - 1) * BUCKET, z + (i / 3 - 1) * BUCKET)];
        return o;
    }

    /** 地面高度：市區是 0，圓山、劍潭山與大直後山是真實地形 */
    public float ground(float x, float z) {
        float fx = (x - terX) / terStep, fz = (z - terZ) / terStep;
        int i = Math.max(0, Math.min(terNx - 2, (int) fx)), j = Math.max(0, Math.min(terNz - 2, (int) fz)), k = j * terNx + i;
        short a = ter[k], b = ter[k + 1], c = ter[k + terNx], d = ter[k + terNx + 1];
        if ((a | b | c | d) == 0) return 0f;
        fx -= i; fz -= j;
        return ((a * (1f - fx) + b * fx) * (1f - fz) + (c * (1f - fx) + d * fx) * fz) * 0.1f;
    }

    /** OUTSIDE 中山區外、LAND 陸地、WATER 河面 */
    public int zone(float x, float z) {
        int i = (int) Math.floor((x - maskX) / maskStep), j = (int) Math.floor((z - maskZ) / maskStep);
        return i < 0 || j < 0 || i >= maskNx || j >= maskNz ? OUTSIDE : mask[j * maskNx + i];
    }

    /** 找出範圍內的建築，結果放在 hits，回傳數量 */
    public int query(float x0, float z0, float x1, float z1) {
        stamp++;
        int c = 0;
        for (int gx = cx(Math.min(x0, x1)); gx <= cx(Math.max(x0, x1)); gx++) for (int gz = cz(Math.min(z0, z1)); gz <= cz(Math.max(z0, z1)); gz++) {
            for (int id : grid[gx * nZ + gz]) {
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
