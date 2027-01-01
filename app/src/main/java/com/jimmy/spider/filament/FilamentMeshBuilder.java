package com.jimmy.spider.filament;

import com.google.android.filament.Box;
import com.google.android.filament.Engine;
import com.google.android.filament.IndexBuffer;
import com.google.android.filament.MathUtils;
import com.google.android.filament.VertexBuffer;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.util.ArrayList;

/**
 * Filament 靜態 3D 幾何網格建立器：
 * 自動使用 MathUtils.packTangentFrame 將切線、副切線與法線封裝為 NORMALIZED SHORT4 四元數，
 * 完整支援法線貼圖與 3D Ray-Box Interior Mapping 視差計算。
 */
public final class FilamentMeshBuilder {
    public static final class BuiltMesh {
        public final VertexBuffer vb;
        public final IndexBuffer ib;
        public final int indexCount;
        public final Box boundingBox;

        BuiltMesh(VertexBuffer vb, IndexBuffer ib, int indexCount, Box boundingBox) {
            this.vb = vb;
            this.ib = ib;
            this.indexCount = indexCount;
            this.boundingBox = boundingBox;
        }

        public void destroy(Engine engine) {
            engine.destroyVertexBuffer(vb);
            engine.destroyIndexBuffer(ib);
        }
    }

    private final ArrayList<Float> posList = new ArrayList<>();
    private final ArrayList<Float> uvList = new ArrayList<>();
    private final ArrayList<Short> tanList = new ArrayList<>();
    private final ArrayList<Integer> idxList = new ArrayList<>();

    private float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY, minZ = Float.POSITIVE_INFINITY;
    private float maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY, maxZ = Float.NEGATIVE_INFINITY;
    private final float[] tmpQ = new float[4];

    private void expandBounds(float x, float y, float z) {
        if (x < minX) minX = x; if (x > maxX) maxX = x;
        if (y < minY) minY = y; if (y > maxY) maxY = y;
        if (z < minZ) minZ = z; if (z > maxZ) maxZ = z;
    }

    private int addVert(float x, float y, float z, float u, float v, short qx, short qy, short qz, short qw) {
        int vi = posList.size() / 3;
        posList.add(x); posList.add(y); posList.add(z);
        uvList.add(u); uvList.add(v);
        tanList.add(qx); tanList.add(qy); tanList.add(qz); tanList.add(qw);
        expandBounds(x, y, z);
        return vi;
    }

    private void packQuat(float tx, float ty, float tz, float bx, float by, float bz, float nx, float ny, float nz,
                          short[] out) {
        MathUtils.packTangentFrame(tx, ty, tz, bx, by, bz, nx, ny, nz, tmpQ);
        for (int i = 0; i < 4; i++) {
            float s = Math.max(-1f, Math.min(1f, tmpQ[i]));
            out[i] = (short) Math.round(s * 32767f);
        }
    }

    /** 新增單面四邊形（逆時針正面朝外），自動依實際幾何邊計算切線與副切線。 */
    public void addQuad(float x0, float y0, float z0, float u0, float v0,
                        float x1, float y1, float z1, float u1, float v1,
                        float x2, float y2, float z2, float u2, float v2,
                        float x3, float y3, float z3, float u3, float v3,
                        float nx, float ny, float nz) {
        float e1x = x1 - x0, e1y = y1 - y0, e1z = z1 - z0;
        float e2x = x3 - x0, e2y = y3 - y0, e2z = z3 - z0;
        float du1 = u1 - u0, dv1 = v1 - v0;
        float du2 = u3 - u0, dv2 = v3 - v0;
        float det = du1 * dv2 - du2 * dv1;
        float tx, ty, tz, bx, by, bz;
        if (Math.abs(det) > 1e-6f) {
            float inv = 1f / det;
            tx = (e1x * dv2 - e2x * dv1) * inv;
            ty = (e1y * dv2 - e2y * dv1) * inv;
            tz = (e1z * dv2 - e2z * dv1) * inv;
            bx = (e2x * du1 - e1x * du2) * inv;
            by = (e2y * du1 - e1y * du2) * inv;
            bz = (e2z * du1 - e1z * du2) * inv;
        } else {
            tx = e1x; ty = e1y; tz = e1z;
            bx = e2x; by = e2y; bz = e2z;
        }
        float tl = (float) Math.sqrt(tx * tx + ty * ty + tz * tz);
        if (tl > 1e-6f) { tx /= tl; ty /= tl; tz /= tl; } else { tx = 1f; ty = 0f; tz = 0f; }
        float bl = (float) Math.sqrt(bx * bx + by * by + bz * bz);
        if (bl > 1e-6f) { bx /= bl; by /= bl; bz /= bl; } else { bx = 0f; by = 1f; bz = 0f; }
        float nl = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (nl > 1e-6f) { nx /= nl; ny /= nl; nz /= nl; }

        short[] q = new short[4];
        packQuat(tx, ty, tz, bx, by, bz, nx, ny, nz, q);
        int a = addVert(x0, y0, z0, u0, v0, q[0], q[1], q[2], q[3]);
        int b = addVert(x1, y1, z1, u1, v1, q[0], q[1], q[2], q[3]);
        int c = addVert(x2, y2, z2, u2, v2, q[0], q[1], q[2], q[3]);
        int d = addVert(x3, y3, z3, u3, v3, q[0], q[1], q[2], q[3]);
        idxList.add(a); idxList.add(b); idxList.add(c);
        idxList.add(a); idxList.add(c); idxList.add(d);
    }

    /** 新增依真實公尺比例平鋪 UV 的立體方盒（供大樓立面、退縮塔樓與一樓大廳使用）。 */
    public void addTiledBox(float cx, float cy, float cz, float w, float h, float d,
                            float tileU, float tileV, boolean includeTop) {
        float hx = w * 0.5f, hy = h * 0.5f, hz = d * 0.5f;
        float uw = w / tileU, ud = d / tileU, vh = h / tileV;
        // +Z front (注意 glTF/Filament UV V=0 為頂端或底端，立面頂=0、底=vh 讓樓層窗戶朝正方向)
        addQuad(cx - hx, cy - hy, cz + hz, 0, vh,
                cx + hx, cy - hy, cz + hz, uw, vh,
                cx + hx, cy + hy, cz + hz, uw, 0,
                cx - hx, cy + hy, cz + hz, 0, 0, 0, 0, 1);
        // -Z back
        addQuad(cx + hx, cy - hy, cz - hz, 0, vh,
                cx - hx, cy - hy, cz - hz, uw, vh,
                cx - hx, cy + hy, cz - hz, uw, 0,
                cx + hx, cy + hy, cz - hz, 0, 0, 0, 0, -1);
        // +X right
        addQuad(cx + hx, cy - hy, cz + hz, 0, vh,
                cx + hx, cy - hy, cz - hz, ud, vh,
                cx + hx, cy + hy, cz - hz, ud, 0,
                cx + hx, cy + hy, cz + hz, 0, 0, 1, 0, 0);
        // -X left
        addQuad(cx - hx, cy - hy, cz - hz, 0, vh,
                cx - hx, cy - hy, cz + hz, ud, vh,
                cx - hx, cy + hy, cz + hz, ud, 0,
                cx - hx, cy + hy, cz - hz, 0, 0, -1, 0, 0);
        if (includeTop) {
            addQuad(cx - hx, cy + hy, cz + hz, 0, ud,
                    cx + hx, cy + hy, cz + hz, uw, ud,
                    cx + hx, cy + hy, cz - hz, uw, 0,
                    cx - hx, cy + hy, cz - hz, 0, 0, 0, 1, 0);
        }
    }

    /** 新增旋轉後的方盒（例如吊橋鋼纜）。 */
    public void addOrientedBox(float cx, float cy, float cz, float len, float sy, float sz,
                               float angZRad) {
        float ca = (float) Math.cos(angZRad), sa = (float) Math.sin(angZRad);
        float hx = len * 0.5f, hy = sy * 0.5f, hz = sz * 0.5f;
        float[][] corners = {
            {-hx, -hy,  hz}, { hx, -hy,  hz}, { hx,  hy,  hz}, {-hx,  hy,  hz},
            { hx, -hy, -hz}, {-hx, -hy, -hz}, {-hx,  hy, -hz}, { hx,  hy, -hz}
        };
        float[][] w = new float[8][3];
        for (int i = 0; i < 8; i++) {
            float lx = corners[i][0], ly = corners[i][1], lz = corners[i][2];
            w[i][0] = cx + lx * ca - ly * sa;
            w[i][1] = cy + lx * sa + ly * ca;
            w[i][2] = cz + lz;
        }
        int[][] f = {{0,1,2,3}, {4,5,6,7}, {1,4,7,2}, {5,0,3,6}, {3,2,7,6}, {5,4,1,0}};
        float[][] ns = {{0,0,1}, {0,0,-1}, {ca,sa,0}, {-ca,-sa,0}, {-sa,ca,0}, {sa,-ca,0}};
        for (int i = 0; i < 6; i++) {
            int[] q = f[i];
            float[] n = ns[i];
            addQuad(w[q[0]][0], w[q[0]][1], w[q[0]][2], 0, 1,
                    w[q[1]][0], w[q[1]][1], w[q[1]][2], 1, 1,
                    w[q[2]][0], w[q[2]][1], w[q[2]][2], 1, 0,
                    w[q[3]][0], w[q[3]][1], w[q[3]][2], 0, 0, n[0], n[1], n[2]);
        }
    }

    public static BuiltMesh createUnitBox(Engine engine) {
        FilamentMeshBuilder mb = new FilamentMeshBuilder();
        mb.addTiledBox(0f, 0f, 0f, 1f, 1f, 1f, 1f, 1f, true);
        // Add bottom face
        mb.addQuad(-0.5f, -0.5f, -0.5f, 0, 1,
                    0.5f, -0.5f, -0.5f, 1, 1,
                    0.5f, -0.5f,  0.5f, 1, 0,
                   -0.5f, -0.5f,  0.5f, 0, 0, 0, -1, 0);
        return mb.build(engine);
    }

    public static BuiltMesh createCylinder(Engine engine, int segs, float topR, float botR, float height) {
        FilamentMeshBuilder mb = new FilamentMeshBuilder();
        float hy = height * 0.5f;
        for (int i = 0; i < segs; i++) {
            double a0 = (i / (double) segs) * Math.PI * 2.0;
            double a1 = ((i + 1) / (double) segs) * Math.PI * 2.0;
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0);
            float c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
            float nx = (c0 + c1) * 0.5f, nz = (s0 + s1) * 0.5f;
            float u0 = i / (float) segs, u1 = (i + 1) / (float) segs;
            mb.addQuad(c1 * botR, -hy, s1 * botR, u1, 1,
                       c0 * botR, -hy, s0 * botR, u0, 1,
                       c0 * topR,  hy, s0 * topR, u0, 0,
                       c1 * topR,  hy, s1 * topR, u1, 0, nx, 0, nz);
            if (topR > 0.001f) {
                mb.addQuad(0, hy, 0, 0.5f, 0.5f,
                           c0 * topR, hy, s0 * topR, c0 * 0.5f + 0.5f, s0 * 0.5f + 0.5f,
                           c1 * topR, hy, s1 * topR, c1 * 0.5f + 0.5f, s1 * 0.5f + 0.5f,
                           0, hy, 0, 0.5f, 0.5f, 0, 1, 0);
            }
            if (botR > 0.001f) {
                mb.addQuad(0, -hy, 0, 0.5f, 0.5f,
                           c1 * botR, -hy, s1 * botR, c1 * 0.5f + 0.5f, s1 * 0.5f + 0.5f,
                           c0 * botR, -hy, s0 * botR, c0 * 0.5f + 0.5f, s0 * 0.5f + 0.5f,
                           0, -hy, 0, 0.5f, 0.5f, 0, -1, 0);
            }
        }
        return mb.build(engine);
    }

    public static BuiltMesh createTorus(Engine engine, float majorR, float minorR, int majSegs, int minSegs) {
        FilamentMeshBuilder mb = new FilamentMeshBuilder();
        short[] q = new short[4];
        for (int i = 0; i <= majSegs; i++) {
            double u = (i / (double) majSegs) * Math.PI * 2.0;
            float cu = (float) Math.cos(u), su = (float) Math.sin(u);
            for (int j = 0; j <= minSegs; j++) {
                double v = (j / (double) minSegs) * Math.PI * 2.0;
                float cv = (float) Math.cos(v), sv = (float) Math.sin(v);
                float x = (majorR + minorR * cv) * cu;
                float y = (majorR + minorR * cv) * su;
                float z = minorR * sv;
                float nx = cv * cu, ny = cv * su, nz = sv;
                mb.packQuat(-su, cu, 0, -sv * cu, -sv * su, cv, nx, ny, nz, q);
                mb.addVert(x, y, z, i / (float) majSegs, j / (float) minSegs, q[0], q[1], q[2], q[3]);
            }
        }
        int row = minSegs + 1;
        for (int i = 0; i < majSegs; i++) {
            for (int j = 0; j < minSegs; j++) {
                int a = i * row + j, b = (i + 1) * row + j;
                int c = (i + 1) * row + j + 1, d = i * row + j + 1;
                mb.idxList.add(a); mb.idxList.add(b); mb.idxList.add(c);
                mb.idxList.add(a); mb.idxList.add(c); mb.idxList.add(d);
            }
        }
        return mb.build(engine);
    }

    public static BuiltMesh createPlane(Engine engine, float halfSize, float uvRepeat) {
        FilamentMeshBuilder mb = new FilamentMeshBuilder();
        mb.addQuad(-halfSize, 0f,  halfSize, 0f, uvRepeat,
                    halfSize, 0f,  halfSize, uvRepeat, uvRepeat,
                    halfSize, 0f, -halfSize, uvRepeat, 0f,
                   -halfSize, 0f, -halfSize, 0f, 0f, 0f, 1f, 0f);
        return mb.build(engine);
    }

    public BuiltMesh build(Engine engine) {
        int vCount = posList.size() / 3;
        int iCount = idxList.size();

        ByteBuffer posBuf = ByteBuffer.allocateDirect(vCount * 3 * 4).order(ByteOrder.nativeOrder());
        FloatBuffer pf = posBuf.asFloatBuffer();
        for (int i = 0; i < posList.size(); i++) pf.put(posList.get(i));
        posBuf.rewind();

        ByteBuffer uvBuf = ByteBuffer.allocateDirect(vCount * 2 * 4).order(ByteOrder.nativeOrder());
        FloatBuffer uf = uvBuf.asFloatBuffer();
        for (int i = 0; i < uvList.size(); i++) uf.put(uvList.get(i));
        uvBuf.rewind();

        ByteBuffer tanBuf = ByteBuffer.allocateDirect(vCount * 4 * 2).order(ByteOrder.nativeOrder());
        ShortBuffer tf = tanBuf.asShortBuffer();
        for (int i = 0; i < tanList.size(); i++) tf.put(tanList.get(i));
        tanBuf.rewind();

        ByteBuffer idxBuf = ByteBuffer.allocateDirect(iCount * 4).order(ByteOrder.nativeOrder());
        IntBuffer inf = idxBuf.asIntBuffer();
        for (int i = 0; i < iCount; i++) inf.put(idxList.get(i));
        idxBuf.rewind();

        VertexBuffer vb = new VertexBuffer.Builder()
            .vertexCount(vCount)
            .bufferCount(3)
            .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, 12)
            .attribute(VertexBuffer.VertexAttribute.UV0, 1, VertexBuffer.AttributeType.FLOAT2, 0, 8)
            .attribute(VertexBuffer.VertexAttribute.TANGENTS, 2, VertexBuffer.AttributeType.SHORT4, 0, 8)
            .normalized(VertexBuffer.VertexAttribute.TANGENTS)
            .build(engine);
        vb.setBufferAt(engine, 0, posBuf);
        vb.setBufferAt(engine, 1, uvBuf);
        vb.setBufferAt(engine, 2, tanBuf);

        IndexBuffer ib = new IndexBuffer.Builder()
            .indexCount(iCount)
            .bufferType(IndexBuffer.Builder.IndexType.UINT)
            .build(engine);
        ib.setBuffer(engine, idxBuf);

        float cx = (minX + maxX) * 0.5f, cy = (minY + maxY) * 0.5f, cz = (minZ + maxZ) * 0.5f;
        float hx = Math.max(0.1f, (maxX - minX) * 0.5f);
        float hy = Math.max(0.1f, (maxY - minY) * 0.5f);
        float hz = Math.max(0.1f, (maxZ - minZ) * 0.5f);
        return new BuiltMesh(vb, ib, iCount, new Box(cx, cy, cz, hx, hy, hz));
    }
}
