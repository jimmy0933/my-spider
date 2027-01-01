package com.jimmy.spider.gl;

import android.opengl.GLES30;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;

public final class Mesh {
    public final int vao;
    private final int vbo;
    private final int ibo;
    public final int indexCount;

    public Mesh(float[] vertices, int[] indices) {
        this.indexCount = indices.length;
        int[] vaos = new int[1];
        int[] bufs = new int[2];
        GLES30.glGenVertexArrays(1, vaos, 0);
        GLES30.glGenBuffers(2, bufs, 0);
        vao = vaos[0];
        vbo = bufs[0];
        ibo = bufs[1];

        GLES30.glBindVertexArray(vao);

        FloatBuffer vb = ByteBuffer.allocateDirect(vertices.length * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer();
        vb.put(vertices).position(0);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo);
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, vertices.length * 4, vb, GLES30.GL_STATIC_DRAW);

        IntBuffer ib = ByteBuffer.allocateDirect(indices.length * 4)
            .order(ByteOrder.nativeOrder()).asIntBuffer();
        ib.put(indices).position(0);
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ibo);
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indices.length * 4, ib, GLES30.GL_STATIC_DRAW);

        int stride = 8 * 4; // pos(3) + norm(3) + uv(2)
        GLES30.glEnableVertexAttribArray(0);
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0);
        GLES30.glEnableVertexAttribArray(1);
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, 3 * 4);
        GLES30.glEnableVertexAttribArray(2);
        GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, stride, 6 * 4);

        GLES30.glBindVertexArray(0);
    }

    public void draw() {
        GLES30.glBindVertexArray(vao);
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, indexCount, GLES30.GL_UNSIGNED_INT, 0);
        GLES30.glBindVertexArray(0);
    }

    public void destroy() {
        GLES30.glDeleteVertexArrays(1, new int[]{vao}, 0);
        GLES30.glDeleteBuffers(2, new int[]{vbo, ibo}, 0);
    }

    /* ==================== 幾何建構器 ==================== */
    public static final class Builder {
        private final ArrayList<Float> v = new ArrayList<>();
        private final ArrayList<Integer> idx = new ArrayList<>();

        public int addVert(float x, float y, float z, float nx, float ny, float nz, float u, float tv) {
            int i = v.size() / 8;
            v.add(x); v.add(y); v.add(z);
            v.add(nx); v.add(ny); v.add(nz);
            v.add(u); v.add(tv);
            return i;
        }

        public void addTri(int a, int b, int c) {
            idx.add(a); idx.add(b); idx.add(c);
        }

        public void addQuad(int a, int b, int c, int d) {
            idx.add(a); idx.add(b); idx.add(c);
            idx.add(a); idx.add(c); idx.add(d);
        }

        public Mesh build() {
            float[] vf = new float[v.size()];
            for (int i = 0; i < vf.length; i++) vf[i] = v.get(i);
            int[] ii = new int[idx.size()];
            for (int i = 0; i < ii.length; i++) ii[i] = idx.get(i);
            return new Mesh(vf, ii);
        }
    }

    /* ==================== 常用 3D 幾何模型工廠 ==================== */

    /** 支援真實公尺比例 UV 平鋪的方塊（摩天大樓專用，窗戶絕不變形） */
    public static Mesh box(float w, float h, float d, float tileW, float tileH) {
        Builder b = new Builder();
        float hw = w * 0.5f, hh = h * 0.5f, hd = d * 0.5f;
        float uw = tileW > 0 ? w / tileW : 1f;
        float ud = tileW > 0 ? d / tileW : 1f;
        float uh = tileH > 0 ? h / tileH : 1f;

        // +Z Front
        addFace(b, -hw, -hh, hd, hw, -hh, hd, hw, hh, hd, -hw, hh, hd, 0, 0, 1, uw, uh);
        // -Z Back
        addFace(b, hw, -hh, -hd, -hw, -hh, -hd, -hw, hh, -hd, hw, hh, -hd, 0, 0, -1, uw, uh);
        // +X Right
        addFace(b, hw, -hh, hd, hw, -hh, -hd, hw, hh, -hd, hw, hh, hd, 1, 0, 0, ud, uh);
        // -X Left
        addFace(b, -hw, -hh, -hd, -hw, -hh, hd, -hw, hh, hd, -hw, hh, -hd, -1, 0, 0, ud, uh);
        // +Y Top
        addFace(b, -hw, hh, hd, hw, hh, hd, hw, hh, -hd, -hw, hh, -hd, 0, 1, 0, uw, ud);
        // -Y Bottom
        addFace(b, -hw, -hh, -hd, hw, -hh, -hd, hw, -hh, hd, -hw, -hh, hd, 0, -1, 0, uw, ud);
        return b.build();
    }

    public static Mesh box(float w, float h, float d) {
        return box(w, h, d, 0f, 0f);
    }

    private static void addFace(Builder b,
                                float x0, float y0, float z0,
                                float x1, float y1, float z1,
                                float x2, float y2, float z2,
                                float x3, float y3, float z3,
                                float nx, float ny, float nz,
                                float uMax, float vMax) {
        int i0 = b.addVert(x0, y0, z0, nx, ny, nz, 0, vMax);
        int i1 = b.addVert(x1, y1, z1, nx, ny, nz, uMax, vMax);
        int i2 = b.addVert(x2, y2, z2, nx, ny, nz, uMax, 0);
        int i3 = b.addVert(x3, y3, z3, nx, ny, nz, 0, 0);
        b.addQuad(i0, i1, i2, i3);
    }

    public static Mesh plane(float w, float d, float repX, float repZ) {
        Builder b = new Builder();
        float hw = w * 0.5f, hd = d * 0.5f;
        int i0 = b.addVert(-hw, 0, hd, 0, 1, 0, 0, repZ);
        int i1 = b.addVert(hw, 0, hd, 0, 1, 0, repX, repZ);
        int i2 = b.addVert(hw, 0, -hd, 0, 1, 0, repX, 0);
        int i3 = b.addVert(-hw, 0, -hd, 0, 1, 0, 0, 0);
        b.addQuad(i0, i1, i2, i3);
        return b.build();
    }

    public static Mesh sphere(float r, int segW, int segH) {
        return sculptedSphere(r, segW, segH, false);
    }

    /** 雕塑真實人頭輪廓（飽滿額頭、下顎與下巴微收，u=0.5 為正臉 -Z） */
    public static Mesh sculptedHead(float r) {
        return sculptedSphere(r, 28, 20, true);
    }

    private static Mesh sculptedSphere(float r, int segW, int segH, boolean headShape) {
        Builder b = new Builder();
        for (int iy = 0; iy <= segH; iy++) {
            float v = (float) iy / segH;
            float phi = v * (float) Math.PI;
            float sinP = (float) Math.sin(phi);
            float cosP = (float) Math.cos(phi);
            for (int ix = 0; ix <= segW; ix++) {
                float u = (float) ix / segW;
                // u=0.5 -> theta=PI -> z = -r (正臉朝 -Z)
                float theta = u * (float) (Math.PI * 2.0);
                float nx = (float) Math.sin(theta) * sinP;
                float ny = cosP;
                float nz = (float) Math.cos(theta) * sinP;
                float x = nx * r, y = ny * r, z = nz * r;
                if (headShape) {
                    if (y < 0f) {
                        float k = Math.min(1f, -y / r);
                        x *= 1f - k * 0.25f;
                        z *= 1f - k * 0.08f;
                        y *= 1.14f;
                    } else {
                        y *= 1.04f;
                    }
                    x *= 0.92f;
                    z *= 1.04f;
                }
                float len = (float) Math.sqrt(x * x + y * y + z * z);
                if (len < 1e-5f) len = 1f;
                b.addVert(x, y, z, x / len, y / len, z / len, u, v);
            }
        }
        int stride = segW + 1;
        for (int iy = 0; iy < segH; iy++) {
            for (int ix = 0; ix < segW; ix++) {
                int a = iy * stride + ix;
                int c = a + stride;
                b.addQuad(a, c, c + 1, a + 1);
            }
        }
        return b.build();
    }

    /** 旋轉雕塑體（蜘蛛人 V 型運動員軀幹、腰帶、高筒戰靴、水塔） */
    public static Mesh lathe(float[][] profile, int segs, float scaleX, float scaleZ) {
        Builder b = new Builder();
        int rows = profile.length;
        for (int iy = 0; iy < rows; iy++) {
            float rad = profile[iy][0];
            float y = profile[iy][1];
            float v = 1f - (float) iy / (rows - 1);
            // 估計切線法向量
            int p0 = Math.max(0, iy - 1), p1 = Math.min(rows - 1, iy + 1);
            float dr = profile[p1][0] - profile[p0][0];
            float dy = profile[p1][1] - profile[p0][1];
            float nr = dy, ny = -dr;
            float nl = (float) Math.sqrt(nr * nr + ny * ny);
            if (nl < 1e-5f) { nr = 1f; ny = 0f; } else { nr /= nl; ny /= nl; }

            for (int ix = 0; ix <= segs; ix++) {
                float u = (float) ix / segs;
                float theta = u * (float) (Math.PI * 2.0); // u=0.5 -> -Z 正胸
                float sinT = (float) Math.sin(theta);
                float cosT = (float) Math.cos(theta);
                float x = sinT * rad * scaleX;
                float z = cosT * rad * scaleZ;
                float nx = sinT * nr / Math.max(0.2f, scaleX);
                float nz = cosT * nr / Math.max(0.2f, scaleZ);
                float nlen = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
                if (nlen < 1e-5f) nlen = 1f;
                b.addVert(x, y, z, nx / nlen, ny / nlen, nz / nlen, u, v);
            }
        }
        int stride = segs + 1;
        for (int iy = 0; iy < rows - 1; iy++) {
            for (int ix = 0; ix < segs; ix++) {
                int a = iy * stride + ix;
                int c = a + stride;
                b.addQuad(a, a + 1, c + 1, c);
            }
        }
        return b.build();
    }

    public static Mesh cylinder(float rTop, float rBot, float h, int segs) {
        float hh = h * 0.5f;
        float[][] prof = new float[][]{
            {0.0001f, -hh}, {rBot, -hh}, {rTop, hh}, {0.0001f, hh}
        };
        return lathe(prof, segs, 1f, 1f);
    }

    public static Mesh capsule(float r, float bodyLen, int segs) {
        int cap = 5;
        int rows = cap * 2 + 2;
        float[][] prof = new float[rows][2];
        float half = bodyLen * 0.5f;
        int k = 0;
        for (int i = 0; i <= cap; i++) {
            float a = -((float) Math.PI * 0.5f) + ((float) i / cap) * ((float) Math.PI * 0.5f);
            prof[k][0] = Math.max(0.0005f, (float) Math.cos(a) * r);
            prof[k][1] = -half + (float) Math.sin(a) * r;
            k++;
        }
        for (int i = 0; i <= cap; i++) {
            float a = ((float) i / cap) * ((float) Math.PI * 0.5f);
            prof[k][0] = Math.max(0.0005f, (float) Math.cos(a) * r);
            prof[k][1] = half + (float) Math.sin(a) * r;
            k++;
        }
        return lathe(prof, segs, 1f, 1f);
    }

    public static Mesh torus(float majorR, float minorR, int segMajor, int segMinor) {
        Builder b = new Builder();
        for (int i = 0; i <= segMajor; i++) {
            float u = (float) i / segMajor;
            float a = u * (float) (Math.PI * 2.0);
            float cosA = (float) Math.cos(a), sinA = (float) Math.sin(a);
            for (int j = 0; j <= segMinor; j++) {
                float v = (float) j / segMinor;
                float c = v * (float) (Math.PI * 2.0);
                float cosC = (float) Math.cos(c), sinC = (float) Math.sin(c);
                float rr = majorR + minorR * cosC;
                float x = rr * cosA;
                float y = rr * sinA;
                float z = minorR * sinC;
                b.addVert(x, y, z, cosC * cosA, cosC * sinA, sinC, u, v);
            }
        }
        int stride = segMinor + 1;
        for (int i = 0; i < segMajor; i++) {
            for (int j = 0; j < segMinor; j++) {
                int a = i * stride + j;
                int c = a + stride;
                b.addQuad(a, c, c + 1, a + 1);
            }
        }
        return b.build();
    }

    /** 蜘蛛人經典杏仁狀白眼鏡片（3D 擠出立體曲面） */
    public static Mesh spiderEye(float scale) {
        // 輪廓點（逆時針，面朝 -Z）
        float[][] pts = {
            {0.000f, -0.012f},
            {0.024f, -0.024f},
            {0.056f, -0.018f},
            {0.086f,  0.012f},
            {0.096f,  0.044f},
            {0.070f,  0.056f},
            {0.036f,  0.042f},
            {0.012f,  0.014f}
        };
        Builder b = new Builder();
        int n = pts.length;
        float cx = 0.046f * scale, cy = 0.014f * scale;
        int cFront = b.addVert(cx, cy, -0.010f * scale, 0, 0, -1, 0.5f, 0.5f);
        int[] fIdx = new int[n];
        int[] bIdx = new int[n];
        for (int i = 0; i < n; i++) {
            float x = pts[i][0] * scale, y = pts[i][1] * scale;
            fIdx[i] = b.addVert(x, y, -0.006f * scale, 0, 0, -1, 0.5f, 0.5f);
            bIdx[i] = b.addVert(x, y,  0.010f * scale, 0, 0,  1, 0.5f, 0.5f);
        }
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            b.addTri(cFront, fIdx[j], fIdx[i]);
            b.addQuad(fIdx[i], fIdx[j], bIdx[j], bIdx[i]);
        }
        return b.build();
    }

    /**
     * 依側面輪廓點 {z, y}（順時針，+Z 為車頭）沿 X 軸雙向擠出立體流線車身（含斜前擋風玻璃、引擎蓋、車頂與後窗）。
     */
    public static Mesh extrudeCarProfile(float[][] zyPts, float width) {
        Builder b = new Builder();
        int n = zyPts.length;
        float hw = width * 0.5f;

        float minZ = 1e9f, maxZ = -1e9f, minY = 1e9f, maxY = -1e9f;
        for (float[] p : zyPts) {
            if (p[0] < minZ) minZ = p[0];
            if (p[0] > maxZ) maxZ = p[0];
            if (p[1] < minY) minY = p[1];
            if (p[1] > maxY) maxY = p[1];
        }
        float spanZ = Math.max(0.01f, maxZ - minZ);
        float spanY = Math.max(0.01f, maxY - minY);

        // 1. 左側面 (-hw) 與右側面 (+hw)
        float cz = (minZ + maxZ) * 0.5f, cy = (minY + maxY) * 0.5f;
        int cR = b.addVert(hw, cy, cz, 1, 0, 0, 0.5f, 0.5f);
        int cL = b.addVert(-hw, cy, cz, -1, 0, 0, 0.5f, 0.5f);
        int[] rIdx = new int[n], lIdx = new int[n];
        for (int i = 0; i < n; i++) {
            float z = zyPts[i][0], y = zyPts[i][1];
            float u = (z - minZ) / spanZ;
            float v = 1f - (y - minY) / spanY;
            rIdx[i] = b.addVert(hw, y, z, 1, 0, 0, u, v);
            lIdx[i] = b.addVert(-hw, y, z, -1, 0, 0, u, v);
        }
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            b.addTri(cR, rIdx[i], rIdx[j]);
            b.addTri(cL, lIdx[j], lIdx[i]);
        }

        // 2. 車頭、引擎蓋、前擋風玻璃、車頂、後窗、車尾與底盤包覆面
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            float z0 = zyPts[i][0], y0 = zyPts[i][1];
            float z1 = zyPts[j][0], y1 = zyPts[j][1];
            float dz = z1 - z0, dy = y1 - y0;
            // 外法線（順時針輪廓在 Z-Y 平面上的外側）
            float ny = dz, nz = -dy;
            float nl = (float) Math.sqrt(ny * ny + nz * nz);
            if (nl < 1e-5f) { ny = 1f; nz = 0f; } else { ny /= nl; nz /= nl; }
            float v0 = 1f - (y0 - minY) / spanY;
            float v1 = 1f - (y1 - minY) / spanY;
            int a = b.addVert(-hw, y0, z0, 0, ny, nz, 0f, v0);
            int c = b.addVert(hw, y0, z0, 0, ny, nz, 1f, v0);
            int d = b.addVert(hw, y1, z1, 0, ny, nz, 1f, v1);
            int e = b.addVert(-hw, y1, z1, 0, ny, nz, 0f, v1);
            b.addQuad(a, c, d, e);
        }
        return b.build();
    }
}
