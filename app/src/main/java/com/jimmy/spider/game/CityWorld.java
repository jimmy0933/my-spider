package com.jimmy.spider.game;

import java.util.ArrayList;
import java.util.Random;

/**
 * 台北市中山區開放世界物理引擎：真實建築輪廓碰撞、3D 鐘擺射絲擺盪、屋頂飛躍、飛簷走壁、
 * 沿真實道路行駛的車流（含計程車、公車、機車）與人行道行人。
 */
public final class CityWorld {
    public static final float DT = 1f / 60f;
    public static final float GRAV = 27.5f;
    private static final float WATER_Y = -2.2f;
    public static final float WEB_RANGE = 122f;
    public static final float ZIP_RANGE = 98f;
    public static final float T2 = (float) (Math.PI * 2.0);

    public static final int MODE_TITLE = 0;
    public static final int MODE_PLAY = 1;
    public static final int MODE_PAUSE = 2;
    public static final int MODE_END = 3;

    public static final String[] LV_NAME = {"中山晨光", "中山夕照", "中山夜色"};
    public static final String[] LV_SUB  = {"ZHONGSHAN MORNING", "ZHONGSHAN SUNSET", "ZHONGSHAN NIGHT"};
    private static final String[] LV_START = {"時春詠園", "時春詠園", "時春詠園"};

    public static final class HoloRing {
        public float x, y, z, rotY, pulse;
        public boolean collected;
    }

    public static final int VEH_SEDAN = 0;
    public static final int VEH_TAXI  = 1;
    public static final int VEH_SUV   = 2;
    public static final int VEH_POLICE = 3;
    public static final int VEH_BUS   = 4;
    public static final int VEH_TRUCK = 5;
    public static final int VEH_SCOOTER = 6;

    public static final class Car {
        public int type; // 0..5
        public int edge;          // 道路編號 * 2 + 是否反向
        public float s, lane;     // 已行駛距離、車道偏移
        public float x, y, z, heading, speed, cur, length;
        public float r, g, b;
        public float wheelSpin;
        public float sirenPhase;
    }

    public static final class Pedestrian {
        public float x, z;
        public float dirX, dirZ;
        public float speed;
        public float walkPhase;
        public float pauseTimer;
        public int walk;
        public float height;
    }

    public static final class Particle {
        public float x, y, z, vx, vy, vz, life, maxLife, size;
        public float r, g, b;
    }

    public interface Listener {
        void onToast(String msg, int durationMs);
        void onMissionComplete();
        void onSfxThwip();
        void onSfxZip();
        void onSfxRelease();
        void onSfxJump();
        void onSfxLand(float impact);
        void onSfxRing(int combo);
        void onSfxComplete();
    }

    /** 台北 101 的真實位置（在中山區外，當遠景） */
    public static final float T101_X = 3632f, T101_Z = 2558f;

    public final CityMap map;
    public final ArrayList<HoloRing> rings = new ArrayList<>();
    public final ArrayList<Car> cars = new ArrayList<>();
    public final ArrayList<Pedestrian> pedestrians = new ArrayList<>();
    public final ArrayList<Particle> particles = new ArrayList<>();

    public int mode = MODE_TITLE;
    public int level = 1;
    public float time = 0f;
    public int score = 0;
    public int ringsGot = 0;
    public int goal = 8;
    public int combo = 0;
    public float comboTimer = 0f;
    public float maxSpeed = 0f;
    public int swings = 0;
    public boolean completed = false;
    public float shake = 0f;
    public int[] bestScore = new int[]{0, 0, 0};

    // 玩家 3D 狀態
    public float px, py, pz;
    public float vx, vy, vz;
    public float yaw, camYaw, camPitch = 0.16f;
    public boolean grounded = true;
    public CityMap.Solid onBuilding;

    // 射絲擺盪
    public boolean swinging;
    public int swingPointerId = -999;
    public float ancX, ancY, ancZ;
    public float ropeLen;
    public int webHand = 1; // 1 右手, -1 左手
    public float webShootT;

    // 屋頂飛躍 (Web-Zip)
    public boolean zipping;
    public float zipX, zipY, zipZ, zipT;
    public boolean hasZipTarget;
    public float ztX, ztY, ztZ;

    // 飛簷走壁
    public boolean wallRunning;
    public float wallNx, wallNz;
    public CityMap.Solid wallBld;

    // 自然動畫輔助參數
    public float runCycle;
    public float flipT;
    public float landSquash;
    public float pointLaunchWindow;
    public float turnRate;
    public boolean hasMissWeb;
    public float missX, missY, missZ, missT;

    // 玩家輸入
    public float inputMoveX, inputMoveZ;

    public Listener listener;

    // 導覽資訊：所在街道、最近的光環
    public String placeName = "";
    public float ringDist = -1f, ringAngle;
    public float titleYaw;
    private int tick;
    private float edgeToast = -9f, waterToast = -9f;
    private final Random rnd = new Random(1040);
    private final float[] nearOut = new float[5];

    public CityWorld(CityMap map) { this.map = map; }

    public void loadLevel(int lv) { loadLevel(lv, null); }

    /** startName：從哪一棟樓的屋頂出發；null 或找不到就用這個時段的預設地點 */
    public void loadLevel(int lv, String startName) {
        this.level = Math.max(0, Math.min(2, lv));
        CityMap.Solid start = startName == null ? null : map.find(startName);
        if (start == null) start = map.find(LV_START[this.level]);
        if (start == null) start = map.solids[0];
        // 從面向台北 101 那一側的屋頂角落出發
        px = (start.minX + start.maxX) * 0.5f; pz = (start.minZ + start.maxZ) * 0.5f;
        float fxT = T101_X - px, fzT = T101_Z - pz, best = -1e9f, l = (float) Math.hypot(fxT, fzT);
        fxT /= l; fzT /= l;
        for (float[] zp : start.zipPoints) {
            float d = zp[0] * fxT + zp[2] * fzT;
            if (d > best) { best = d; px = zp[0]; pz = zp[2]; }
        }
        py = start.h;
        titleYaw = (float) Math.atan2(-fxT, -fzT);
        vx = vy = vz = 0f;
        yaw = titleYaw;
        camYaw = titleYaw;
        camPitch = 0.16f;
        grounded = true;
        onBuilding = start;
        swinging = false;
        zipping = false;
        wallRunning = false;
        hasMissWeb = false;
        flipT = 0f;
        landSquash = 0f;
        pointLaunchWindow = 0f;
        runCycle = 0f;

        time = 0f;
        edgeToast = waterToast = -9f;
        score = 0;
        ringsGot = 0;
        combo = 0;
        comboTimer = 0f;
        maxSpeed = 0f;
        swings = 0;
        completed = false;
        shake = 0f;
        particles.clear();
        populate();
        updateGuide();
    }

    /** 移到指定地點（自訂起點、繼續上次）；y 不確定時給高一點，會自己落地 */
    public void placeAt(float x, float y, float z, float camY, float camP) {
        px = x; py = Math.max(y, map.ground(x, z)) + 0.25f; pz = z;
        vx = vy = vz = 0f;
        camYaw = yaw = camY;
        camPitch = clamp(camP, -0.35f, 1.05f);
        grounded = false;
        onBuilding = null;
        placeName = "";
        populate();
        updateGuide();
    }

    /** 存檔內容：時段、位置、視角、分數、哪些光環拿過了 */
    public String save() {
        StringBuilder b = new StringBuilder();
        b.append(level).append(',').append(px).append(',').append(py).append(',').append(pz).append(',').append(camYaw).append(',').append(camPitch)
            .append(',').append(score).append(',').append(ringsGot).append(',').append(maxSpeed).append(',').append(completed ? 1 : 0).append(',').append(placeName.replace(',', ' ')).append(',');
        for (HoloRing r : rings) b.append(r.collected ? '1' : '0');
        return b.toString();
    }

    /** 讀回存檔；內容壞掉或座標在地圖外時傳回 false，原本的狀態不變 */
    public boolean restore(String s) {
        try {
            String[] q = s.split(",", -1);
            float[] v = new float[6];
            for (int i = 1; i < 6; i++) { v[i] = Float.parseFloat(q[i]); if (Float.isNaN(v[i]) || Float.isInfinite(v[i])) return false; }
            int lv = Integer.parseInt(q[0]), sc = Integer.parseInt(q[6]), got = Integer.parseInt(q[7]);
            float ms = Float.parseFloat(q[8]);
            if (Math.abs(v[1]) > 6000f || Math.abs(v[3]) > 6000f || v[2] > 700f) return false;
            loadLevel(lv);
            placeAt(v[1], v[2], v[3], v[4], v[5]);
            score = sc; ringsGot = got; maxSpeed = ms;
            completed = "1".equals(q[9]);
            for (int i = 0; i < rings.size() && i < q[11].length(); i++) rings.get(i).collected = q[11].charAt(i) == '1';
            updateGuide();
            return true;
        } catch (RuntimeException e) { return false; }
    }

    private static final float[][] CAR_COLS = {
        {0.92f, 0.92f, 0.93f}, {0.10f, 0.11f, 0.13f}, {0.62f, 0.64f, 0.67f}, {0.55f, 0.10f, 0.12f},
        {0.12f, 0.24f, 0.44f}, {0.34f, 0.36f, 0.40f}, {0.72f, 0.66f, 0.56f}
    };
    private static final int[] CAR_MIX = {
        VEH_SCOOTER, VEH_TAXI, VEH_SEDAN, VEH_SCOOTER, VEH_SUV, VEH_SCOOTER, VEH_BUS, VEH_SEDAN, VEH_SCOOTER, VEH_TAXI, VEH_SCOOTER, VEH_TRUCK,
        VEH_SEDAN, VEH_SCOOTER, VEH_SUV, VEH_TAXI, VEH_SCOOTER, VEH_POLICE
    };

    /** 光環、車流與行人 */
    private void populate() {
        rings.clear();
        cars.clear();
        pedestrians.clear();
        for (float[] q : map.rings) {
            HoloRing r = new HoloRing();
            r.x = q[0]; r.z = q[1];
            r.y = map.ground(q[0], q[1]) + 17f + rnd.nextFloat() * 22f;
            r.rotY = q[2] + (float) (Math.PI * 0.5);
            r.pulse = rnd.nextFloat() * T2;
            rings.add(r);
        }
        for (int i = 0; i < 110; i++) {
            Car c = new Car();
            c.type = CAR_MIX[i % CAR_MIX.length];
            float[] col = CAR_COLS[rnd.nextInt(CAR_COLS.length)];
            c.r = col[0]; c.g = col[1]; c.b = col[2];
            c.length = c.type == VEH_BUS ? 10.2f : c.type == VEH_TRUCK ? 7.4f : c.type == VEH_SCOOTER ? 2f : 4.7f;
            c.speed = (c.type == VEH_BUS || c.type == VEH_TRUCK ? 8f : 10f) + rnd.nextFloat() * 4f;
            c.cur = c.speed;
            c.sirenPhase = rnd.nextFloat() * T2;
            spawnCar(c, 0f);
            cars.add(c);
        }
        for (int i = 0; i < 60; i++) {
            Pedestrian ped = new Pedestrian();
            ped.speed = 1.0f + rnd.nextFloat() * 0.7f;
            ped.walkPhase = rnd.nextFloat() * T2;
            ped.height = 1.52f + rnd.nextFloat() * 0.28f;
            spawnPed(ped, 0f);
            pedestrians.add(ped);
        }
    }

    /** 每一步最多讓幾台車／幾個人重新出現；在河上或山上附近沒有路時才不會每格都白找 */
    private int respawnCars, respawnPeds;

    private void spawnCar(Car c, float minDist) {
        if (minDist > 0f && respawnCars-- <= 0) return;
        for (int t = 0; t < 80; t++) {
            int i = map.randomEdge(px, pz, 250f, rnd);
            if (i < 0) { if (minDist > 0f) return; i = rnd.nextInt(map.edges.length); }
            CityMap.Edge e = map.edges[i];
            if (e.kind == 1 && (c.type == VEH_BUS || c.type == VEH_TRUCK || rnd.nextFloat() < 0.6f)) continue;
            if (e.kind == 4 && c.type == VEH_SCOOTER) continue;      // 高架路禁行機車
            float f = rnd.nextFloat();
            float x = lerp(map.nx[e.a], map.nx[e.b], f), z = lerp(map.nz[e.a], map.nz[e.b], f);
            float d = (float) Math.hypot(x - px, z - pz);
            if (t < 70 && (d < minDist || d > 250f)) continue;
            boolean back = !e.oneway && rnd.nextBoolean();
            c.edge = i * 2 + (back ? 1 : 0);
            c.s = (back ? 1f - f : f) * e.len;
            pickLane(c);
            placeCar(c, 1f);
            return;
        }
    }

    private void pickLane(Car c) {
        CityMap.Edge e = map.edges[c.edge >> 1];
        float half = e.oneway ? e.width : e.width * 0.5f;
        int lanes = !e.oneway && e.width < 19f ? (e.width >= 12.6f ? 2 : 1) : Math.max(1, Math.round((half - 0.4f) / 3.2f));
        if (!e.oneway && lanes == 1 && half >= 4.7f) { c.lane = c.type == VEH_SCOOTER ? 2.55f : 1.75f; return; }   // 外側是路邊停車格
        int l = c.type == VEH_BUS || c.type == VEH_SCOOTER ? lanes - 1 : rnd.nextInt(lanes);   // 公車與機車靠右
        c.lane = (e.oneway ? -e.width * 0.5f : 0f) + half * (l + 0.5f) / lanes + (c.type == VEH_SCOOTER ? Math.min(1.0f, half / lanes * 0.3f) : 0f);
    }

    private void placeCar(Car c, float blend) {
        CityMap.Edge e = map.edges[c.edge >> 1];
        boolean back = (c.edge & 1) == 1;
        int a = back ? e.b : e.a, b = back ? e.a : e.b;
        float l = Math.max(0.1f, e.len), f = c.s / l;
        float dx = (map.nx[b] - map.nx[a]) / l, dz = (map.nz[b] - map.nz[a]) / l;
        float tx = map.nx[a] + dx * c.s - dz * c.lane, tz = map.nz[a] + dz * c.s + dx * c.lane;   // 靠右行駛
        c.x = lerp(c.x, tx, blend); c.z = lerp(c.z, tz, blend);
        c.y = lerp(c.y, lerp(map.ny[a], map.ny[b], f), blend);
        c.heading += angDiff(c.heading, (float) Math.atan2(dx, dz)) * blend;
    }

    private void stepCar(Car c) {
        // 前方有車就減速
        float want = c.speed;
        float hx = (float) Math.sin(c.heading), hz = (float) Math.cos(c.heading);
        for (Car o : cars) {
            if (o == c || Math.abs(o.x - c.x) > 16f || Math.abs(o.z - c.z) > 16f || Math.abs(o.y - c.y) > 3f) continue;
            float dx = o.x - c.x, dz = o.z - c.z, along = dx * hx + dz * hz, side = Math.abs(dx * hz - dz * hx);
            float gap = along - (c.length + o.length) * 0.5f;
            if (along > 0f && gap < 5f && side < 1.5f && Math.cos(o.heading - c.heading) > 0.3) want = Math.min(want, Math.max(0f, (gap - 1.2f) * 2.5f));
        }
        c.cur += clamp(want - c.cur, -14f * DT, 5f * DT);
        c.s += c.cur * DT;
        c.wheelSpin += c.cur * DT * 2.9f;
        c.sirenPhase += DT * 9.5f;
        int guard = 0;
        while (c.s >= map.edges[c.edge >> 1].len && guard++ < 6) {
            CityMap.Edge e = map.edges[c.edge >> 1];
            boolean back = (c.edge & 1) == 1;
            int node = back ? e.a : e.b, from = back ? e.b : e.a;
            float ix = map.nx[node] - map.nx[from], iz = map.nz[node] - map.nz[from];
            int pick = -1;
            float best = -9f;
            for (int o : map.out[node]) {
                CityMap.Edge q = map.edges[o >> 1];
                if (o >> 1 == c.edge >> 1 || (q.kind == 4 && c.type == VEH_SCOOTER) || (q.kind == 1 && c.type == VEH_BUS)) continue;
                int to = (o & 1) == 1 ? q.a : q.b;
                float ox = map.nx[to] - map.nx[node], oz = map.nz[to] - map.nz[node];
                float cos = (ix * ox + iz * oz) / Math.max(0.01f, e.len * q.len);
                if (cos < -0.7f) continue;
                float sc = cos + q.kind * 0.15f + rnd.nextFloat() * 1.3f;
                if (sc > best) { best = sc; pick = o; }
            }
            if (pick < 0) { spawnCar(c, 90f); return; }
            c.s -= e.len;
            boolean same = map.edges[pick >> 1].width == e.width && map.edges[pick >> 1].oneway == e.oneway;
            c.edge = pick;
            if (!same) pickLane(c);
        }
        placeCar(c, 0.16f);
        float dx = c.x - px, dz = c.z - pz;
        if (dx * dx + dz * dz > 280f * 280f) spawnCar(c, 150f);
    }

    private void spawnPed(Pedestrian p, float minDist) {
        if (map.walks.length == 0 || (minDist > 0f && respawnPeds-- <= 0)) return;
        for (int t = 0; t < 60; t++) {
            int i = map.randomWalk(px, pz, 85f, rnd);
            if (i < 0) { if (minDist > 0f) return; i = rnd.nextInt(map.walks.length); }
            float[] w = map.walks[i];
            float d = (float) Math.hypot(w[0] - px, w[1] - pz);
            if (t < 59 && (d < minDist || d > 85f)) continue;
            float f = rnd.nextFloat(), l = (float) Math.hypot(w[2] - w[0], w[3] - w[1]), dir = rnd.nextBoolean() ? 1f : -1f;
            p.walk = i;
            p.x = lerp(w[0], w[2], f); p.z = lerp(w[1], w[3], f);
            p.dirX = (w[2] - w[0]) / l * dir; p.dirZ = (w[3] - w[1]) / l * dir;
            return;
        }
    }

    private void stepPed(Pedestrian p) {
        if (p.pauseTimer > 0f) { p.pauseTimer -= DT; return; }
        p.walkPhase += p.speed * DT * 4.6f;
        p.x += p.dirX * p.speed * DT; p.z += p.dirZ * p.speed * DT;
        float[] w = map.walks[p.walk];
        float ex = w[2] - w[0], ez = w[3] - w[1], f = ((p.x - w[0]) * ex + (p.z - w[1]) * ez) / (ex * ex + ez * ez);
        if ((f < 0f && p.dirX * ex + p.dirZ * ez < 0f) || (f > 1f && p.dirX * ex + p.dirZ * ez > 0f)) {
            p.dirX = -p.dirX; p.dirZ = -p.dirZ; p.pauseTimer = 0.7f;
        }
        if (Math.abs(p.x - px) > 95f || Math.abs(p.z - pz) > 95f) spawnPed(p, 50f);
    }

    /** 更新所在街名與最近光環的方向（給介面顯示） */
    private void updateGuide() {
        String name = "";
        if (onBuilding != null) name = map.names[onBuilding.nameId];
        if (name.isEmpty()) {
            float best = 60f * 60f;
            for (int[] near : map.edgesNear(px, pz)) for (int id : near) {
                CityMap.Edge e = map.edges[id];
                if (e.nameId == 0) continue;
                float ax = map.nx[e.a], az = map.nz[e.a], ex = map.nx[e.b] - ax, ez = map.nz[e.b] - az;
                float t = clamp(((px - ax) * ex + (pz - az) * ez) / Math.max(0.01f, e.len * e.len), 0f, 1f);
                float dx = px - ax - ex * t, dz = pz - az - ez * t, d = dx * dx + dz * dz;
                if (e.kind == 1) d += 200f;
                if (d < best) { best = d; name = map.names[e.nameId]; }
            }
        }
        placeName = name;
        float bd = Float.MAX_VALUE;
        ringDist = -1f;
        for (HoloRing r : rings) {
            if (r.collected) continue;
            float d = (float) Math.hypot(r.x - px, r.z - pz);
            if (d < bd) { bd = d; ringDist = d; ringAngle = (float) Math.atan2(-(r.x - px), -(r.z - pz)); }
        }
    }

    /* ---------- 射絲擺盪 / 飛躍 / 跳躍指令 ---------- */
    public boolean startAutoSwing(int pointerId) {
        if (mode != MODE_PLAY || swinging) return false;
        float fx = (float) -Math.sin(camYaw), fz = (float) -Math.cos(camYaw);
        float rx = (float) Math.cos(camYaw), rz = (float) -Math.sin(camYaw);
        float lookAhead = 28f + clamp((float) Math.hypot(vx, vz) * 0.65f, 0f, 26f);
        float tx = px + fx * lookAhead, tz = pz + fz * lookAhead, ty = py + 34f;

        // 挑出最適合的牆面，越前方、距離越剛好越好；被其他大樓擋住的不選
        float[][] pts = new float[6][];
        float[] scs = new float[6];
        java.util.Arrays.fill(scs, 1e9f);
        int c = map.query(px - 95f, pz - 95f, px + 95f, pz + 95f);
        for (int k = 0; k < c; k++) {
            CityMap.Solid b = map.hits[k];
            if (b.h < py + 6f) continue;
            b.nearest(tx, tz, nearOut);
            float ay = clamp(ty, b.base + 0.5f, b.h - 0.8f);
            float dx = nearOut[0] - px, dy = ay - (py + 1.4f), dz = nearOut[1] - pz;
            float dist = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (dist < 11f || dist > WEB_RANGE || dy < 4f) continue;
            float hDist = Math.max(1f, (float) Math.hypot(dx, dz));
            float fwdDot = (dx * fx + dz * fz) / hDist;
            if (fwdDot < 0.08f) continue;
            float side = Math.abs((dx * rx + dz * rz) / hDist);
            float sc = Math.abs(dist - 40f) * 0.9f + (1f - fwdDot) * 50f + Math.abs(dy - 26f) * 0.9f - side * 6f;
            float[] pt = {nearOut[0] + nearOut[2] * 0.1f, ay, nearOut[1] + nearOut[3] * 0.1f};
            for (int q = 0; q < 6; q++) if (sc < scs[q]) { float ts = scs[q]; float[] tp = pts[q]; scs[q] = sc; pts[q] = pt; sc = ts; pt = tp; if (pt == null) break; }
        }
        float[] best = null;
        for (float[] p : pts) {
            if (p != null && !map.blocked(px, py + 1.4f, pz, p[0], p[1], p[2])) { best = p; break; }
        }
        if (best == null) {
            if (py - map.ground(px, pz) > 75f) {
                hasMissWeb = true;
                missX = px + fx * 35f; missY = py + 22f; missZ = pz + fz * 35f; missT = 0.2f;
                if (listener != null) {
                    listener.onSfxThwip();
                    listener.onToast("你已經比大樓還高了，先往下跳再射絲！", 2000);
                }
                return false;
            }
            // 矮房子區沒有高樓可黏：黏住上空，讓小朋友到哪裡都能盪
            best = new float[]{px + fx * 24f, py + 27f, pz + fz * 24f};
        }
        return attachSwing(best[0], best[1], best[2], pointerId);
    }

    public boolean startSwingAtPoint(float ax, float ay, float az, int pointerId) {
        if (mode != MODE_PLAY) return false;
        if (swinging) releaseSwing(swingPointerId, false);
        float d = (float) Math.sqrt((ax - px) * (ax - px) + (ay - (py + 1.4f)) * (ay - (py + 1.4f)) + (az - pz) * (az - pz));
        if (d > WEB_RANGE + 18f) {
            if (listener != null) listener.onToast("這棟大樓太遠了，靠近一點再射絲！", 1800);
            return false;
        }
        if (ay < py + 3f) {
            triggerZipTo(ax, ay, az);
            return true;
        }
        return attachSwing(ax, ay, az, pointerId);
    }

    private boolean attachSwing(float ax, float ay, float az, int pointerId) {
        float dx = ax - px, dy = ay - (py + 1.4f), dz = az - pz;
        float d = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (d < 6f || d > WEB_RANGE + 25f) return false;

        swinging = true;
        zipping = false;
        wallRunning = false;
        grounded = false;
        onBuilding = null;
        swingPointerId = pointerId;
        ancX = ax; ancY = ay; ancZ = az;
        ropeLen = clamp(d, 10f, WEB_RANGE);
        webShootT = 0f;

        float rx = (float) Math.cos(yaw), rz = (float) -Math.sin(yaw);
        webHand = (dx * rx + dz * rz) >= 0f ? 1 : -1;

        if (vy < 4f && py < ay - 8f) vy += 5.8f;
        float fx = (float) -Math.sin(camYaw), fz = (float) -Math.cos(camYaw);
        if (vx * fx + vz * fz < 14f) {
            vx += fx * 6.5f;
            vz += fz * 6.5f;
        }
        swings++;
        if (listener != null) listener.onSfxThwip();
        spawnSparks(ax, ay, az, 8, 1f, 1f, 1f);
        return true;
    }

    public void releaseSwing(int pointerId, boolean withJump) {
        if (!swinging) return;
        if (pointerId != -1 && swingPointerId != pointerId) return;
        swinging = false;
        swingPointerId = -999;
        float hSpd = (float) Math.hypot(vx, vz);
        if (hSpd > 10f || withJump) {
            float boost = withJump ? 1.24f : 1.15f;
            vx *= boost;
            vz *= boost;
            vy = Math.max(vy + (withJump ? 9.5f : 6.2f), withJump ? 14f : 9.5f);
            flipT = 0.72f;
            if (listener != null) listener.onSfxRelease();
        }
    }

    public void triggerZipTo(float tx, float ty, float tz) {
        swinging = false;
        wallRunning = false;
        grounded = false;
        onBuilding = null;
        zipping = true;
        zipX = tx; zipY = ty + 0.15f; zipZ = tz;
        zipT = 0f;
        webShootT = 0f;
        if (listener != null) listener.onSfxZip();
        spawnSparks(tx, ty, tz, 10, 0.85f, 0.96f, 1f);
    }

    public void webZip() {
        if (mode != MODE_PLAY) return;
        if (!hasZipTarget) {
            if (listener != null) listener.onToast("將準星對準前方大樓屋頂邊緣即可飛躍！", 2000);
            return;
        }
        triggerZipTo(ztX, ztY, ztZ);
    }

    public void jumpAction() {
        if (mode != MODE_PLAY) return;
        if (swinging) {
            releaseSwing(swingPointerId, true);
            if (listener != null) listener.onSfxJump();
            return;
        }
        if (zipping || pointLaunchWindow > 0f) {
            zipping = false;
            pointLaunchWindow = 0f;
            grounded = false;
            float fx = (float) -Math.sin(camYaw), fz = (float) -Math.cos(camYaw);
            vx = fx * 30f; vz = fz * 30f; vy = 22f;
            flipT = 0.82f;
            if (listener != null) {
                listener.onSfxZip();
                listener.onToast("屋頂超級彈射！", 1200);
            }
            return;
        }
        if (wallRunning) {
            wallRunning = false;
            vx = wallNx * 16f - (float) Math.sin(camYaw) * 10f;
            vz = wallNz * 16f - (float) Math.cos(camYaw) * 10f;
            vy = 18f;
            flipT = 0.55f;
            if (listener != null) listener.onSfxJump();
            return;
        }
        if (grounded) {
            grounded = false;
            onBuilding = null;
            vy = 15.8f;
            if (Math.hypot(inputMoveX, inputMoveZ) > 0.2) {
                vx += (float) -Math.sin(camYaw) * 4.5f;
                vz += (float) -Math.cos(camYaw) * 4.5f;
            }
            if (listener != null) listener.onSfxJump();
            return;
        }
        startAutoSwing(-2);
    }

    /* ---------- 射線偵測：直接點擊 3D 大樓射絲 ---------- */
    public float[] raycastBuilding(float ox, float oy, float oz, float dx, float dy, float dz) {
        float t = map.raycast(ox, oy, oz, dx, dy, dz, WEB_RANGE + 30f);
        return t > 2f ? new float[]{ox + dx * t, oy + dy * t, oz + dz * t} : null;
    }

    private void updateZipTarget() {
        if (zipping) { hasZipTarget = false; return; }
        float fx = (float) (-Math.sin(camYaw) * Math.cos(camPitch));
        float fy = (float) Math.sin(camPitch);
        float fz = (float) (-Math.cos(camYaw) * Math.cos(camPitch));
        boolean found = false;
        int c = map.query(px - ZIP_RANGE, pz - ZIP_RANGE, px + ZIP_RANGE, pz + ZIP_RANGE);
        float[][] top = new float[5][];
        float[] sc5 = new float[5];
        java.util.Arrays.fill(sc5, 1e9f);
        for (int k = 0; k < c; k++) {
            for (float[] zp : map.hits[k].zipPoints) {
                float dx = zp[0] - px, dy = zp[1] - (py + 1.5f), dz = zp[2] - pz;
                float dist = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (dist < 12f || dist > ZIP_RANGE) continue;
                float dot = (dx * fx + dy * fy + dz * fz) / dist;
                if (dot < 0.78f) continue;
                float sc = (1f - dot) * 140f + dist * 0.45f - zp[1] * 0.35f;
                float[] pt = zp;
                for (int q = 0; q < 5; q++) if (sc < sc5[q]) { float ts = sc5[q]; float[] tp = top[q]; sc5[q] = sc; top[q] = pt; sc = ts; pt = tp; if (pt == null) break; }
            }
        }
        for (float[] zp : top) {
            if (zp == null || map.blocked(px, py + 1.5f, pz, zp[0], zp[1] + 1.2f, zp[2])) continue;
            ztX = zp[0]; ztY = zp[1]; ztZ = zp[2];
            found = true;
            break;
        }
        hasZipTarget = found;
    }

    /* ---------- 每幀 60Hz 物理與城市生態更新 ---------- */
    public void stepPhysics() {
        time += DT;
        if (shake > 0f) shake = Math.max(0f, shake - DT * 2.8f);
        if (comboTimer > 0f) { comboTimer -= DT; if (comboTimer <= 0f) combo = 0; }
        if (flipT > 0f) flipT = Math.max(0f, flipT - DT);
        if (landSquash > 0f) landSquash = Math.max(0f, landSquash - DT * 3.8f);
        if (pointLaunchWindow > 0f) pointLaunchWindow = Math.max(0f, pointLaunchWindow - DT);
        if (hasMissWeb) { missT -= DT; if (missT <= 0f) hasMissWeb = false; }

        float prevY = py, prevX = px, prevZ = pz;
        float prevYaw = yaw;
        float fx = (float) -Math.sin(camYaw), fz = (float) -Math.cos(camYaw);
        float rx = (float) Math.cos(camYaw), rz = (float) -Math.sin(camYaw);
        float wishX = fx * inputMoveZ + rx * inputMoveX;
        float wishZ = fz * inputMoveZ + rz * inputMoveX;
        float wishLen = (float) Math.hypot(wishX, wishZ);
        float nxW = wishLen > 0.01f ? wishX / wishLen : 0f;
        float nzW = wishLen > 0.01f ? wishZ / wishLen : 0f;

        if (zipping) {
            webShootT = Math.min(1f, webShootT + DT * 10f);
            zipT += DT;
            float dx = zipX - px, dy = zipY - py, dz = zipZ - pz;
            float dist = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (dist < 2.2f || zipT > 2.2f) {
                px = zipX; py = zipY; pz = zipZ;
                vx *= 0.25f; vy = 0f; vz *= 0.25f;
                zipping = false;
                grounded = true;
                landSquash = 0.75f;
                pointLaunchWindow = 0.48f;
                if (listener != null) listener.onSfxLand(0.65f);
            } else {
                float spd = 46f;
                vx = (dx / dist) * spd;
                vy = (dy / dist) * spd + (dist > 8f ? 3.5f : 0f);
                vz = (dz / dist) * spd;
                px += vx * DT; py += vy * DT; pz += vz * DT;
                yaw = (float) Math.atan2(-dx, -dz);
            }
        } else if (swinging) {
            webShootT = Math.min(1f, webShootT + DT * 11f);
            vy -= GRAV * DT;
            float pump = wishLen > 0.1f ? 26f : 11f;
            float dX = wishLen > 0.1f ? nxW : fx;
            float dZ = wishLen > 0.1f ? nzW : fz;
            vx += dX * pump * DT;
            vz += dZ * pump * DT;

            if (py - map.ground(px, pz) < 11f && ropeLen > 12f) ropeLen = Math.max(11f, ropeLen - 18f * DT);
            px += vx * DT; py += vy * DT; pz += vz * DT;

            float rxv = px - ancX, ryv = (py + 1.4f) - ancY, rzv = pz - ancZ;
            float dist = Math.max(0.001f, (float) Math.sqrt(rxv * rxv + ryv * ryv + rzv * rzv));
            if (dist > ropeLen) {
                float nx = rxv / dist, ny = ryv / dist, nz = rzv / dist;
                px = ancX + nx * ropeLen;
                py = ancY + ny * ropeLen - 1.4f;
                pz = ancZ + nz * ropeLen;
                float vRad = vx * nx + vy * ny + vz * nz;
                if (vRad > 0f) {
                    vx -= vRad * nx; vy -= vRad * ny; vz -= vRad * nz;
                }
                float hSpd = (float) Math.hypot(vx, vz);
                if (hSpd > 6f && hSpd < 44f) { vx *= 1.004f; vz *= 1.004f; }
            }
            float spd = (float) Math.sqrt(vx * vx + vy * vy + vz * vz);
            if (spd > 52f) { float k = 52f / spd; vx *= k; vy *= k; vz *= k; }
            if (Math.hypot(vx, vz) > 2.0) {
                yaw += angDiff(yaw, (float) Math.atan2(-vx, -vz)) * 0.14f;
            }
        } else if (wallRunning) {
            vy = 16.5f;
            float dotN = wishX * wallNx + wishZ * wallNz;
            float tx = wishX - dotN * wallNx, tz = wishZ - dotN * wallNz;
            vx = lerp(vx, tx * 14f, 0.2f);
            vz = lerp(vz, tz * 14f, 0.2f);
            px += vx * DT; py += vy * DT; pz += vz * DT;
            runCycle += DT * 16f;
            yaw = (float) Math.atan2(wallNx, wallNz);
            if (wallBld != null && py >= wallBld.h - 0.6f) {
                py = wallBld.h;
                px -= wallNx * 1.4f;
                pz -= wallNz * 1.4f;
                vy = 6.5f;
                wallRunning = false;
                flipT = 0.42f;
                if (listener != null) listener.onSfxJump();
            }
        } else if (grounded) {
            float maxRun = 15.5f;
            if (wishLen > 0.05f) {
                vx = lerp(vx, nxW * maxRun, 0.18f);
                vz = lerp(vz, nzW * maxRun, 0.18f);
                yaw += angDiff(yaw, (float) Math.atan2(-nxW, -nzW)) * 0.22f;
                runCycle += (float) Math.hypot(vx, vz) * DT * 1.15f;
            } else {
                vx *= 0.8f; vz *= 0.8f;
                if (Math.hypot(vx, vz) < 0.1) vx = vz = 0f;
            }
            px += vx * DT; pz += vz * DT;
        } else {
            vy = Math.max(-46f, vy - GRAV * DT);
            if (wishLen > 0.05f) {
                vx += nxW * 14f * DT;
                vz += nzW * 14f * DT;
                yaw += angDiff(yaw, (float) Math.atan2(-vx, -vz)) * 0.08f;
            }
            vx *= 0.996f; vz *= 0.996f;
            px += vx * DT; py += vy * DT; pz += vz * DT;
        }

        turnRate = lerp(turnRate, clamp(angDiff(prevYaw, yaw) * 18f, -1f, 1f), 0.18f);

        if (map.zone(px, pz) == CityMap.OUTSIDE && map.zone(prevX, prevZ) != CityMap.OUTSIDE) {   // 中山區邊界：彈回來
            px = prevX; pz = prevZ;
            vx = -vx * 0.6f; vz = -vz * 0.6f;
            zipping = false;
            if (listener != null && time - edgeToast > 4f) { edgeToast = time; listener.onToast("這裡是中山區的邊界，往回走吧！", 1800); }
        }

        resolveBuildings(prevX, prevY, prevZ);
        if (swinging) {          // 被牆或天花板擋住時把絲放長，不然下一步會被瞬間拉走
            float tx = px - ancX, ty = py + 1.4f - ancY, tz = pz - ancZ;
            ropeLen = Math.max(ropeLen, (float) Math.sqrt(tx * tx + ty * ty + tz * tz));
        }
        tick++;
        if (tick % 6 == 0 || zipping) updateZipTarget();
        if (tick % 15 == 0) updateGuide();

        float totalSpd = (float) Math.sqrt(vx * vx + vy * vy + vz * vz);
        if (totalSpd > maxSpeed) maxSpeed = totalSpd;

        // 收集高空光環
        for (HoloRing r : rings) {
            if (r.collected) continue;
            float d = (float) Math.sqrt((px - r.x) * (px - r.x) + (py + 0.9f - r.y) * (py + 0.9f - r.y) + (pz - r.z) * (pz - r.z));
            if (d < 7.5f) {
                r.collected = true;
                ringsGot++;
                combo++;
                comboTimer = 8.0f;
                int pts = 100 * combo;
                score += pts;
                vx *= 1.12f; vz *= 1.12f; vy = Math.max(vy, 4f);
                spawnSparks(r.x, r.y, r.z, 20, 0.22f, 0.74f, 0.98f);
                if (listener != null) {
                    listener.onSfxRing(combo);
                    if (combo >= 2) listener.onToast("空中連擊 x" + combo + "！+" + pts, 1500);
                }
                if (!completed && ringsGot >= goal) {
                    completed = true;
                    bestScore[level] = Math.max(bestScore[level], score);
                    if (listener != null) {
                        listener.onSfxComplete();
                        listener.onMissionComplete();
                    }
                }
            }
        }

        stepAmbient();
    }

    private void resolveBuildings(float prevX, float prevY, float prevZ) {
        float R = 0.55f;
        CityMap.Solid hitB = null, floor = null;
        float hitNx = 0f, hitNz = 0f;

        // 1. 腳下的屋頂（取最高的）
        int c = map.query(px - 2f, pz - 2f, px + 2f, pz + 2f);
        if (vy <= 0.5f && !swinging && !zipping) {
            for (int k = 0; k < c; k++) {
                CityMap.Solid b = map.hits[k];
                if (py > b.h + 0.35f || prevY < b.h - 1.2f || (floor != null && b.h <= floor.h)) continue;
                if (b.contains(px, pz)) floor = b;
                else { b.nearest(px, pz, nearOut); if (nearOut[4] < R * 0.6f) floor = b; }
            }
        }
        boolean landed = floor != null;
        if (landed) {
            if (!grounded && vy < -10f) {
                landSquash = clamp(-vy / 22f, 0.35f, 1.0f);
                if (listener != null) listener.onSfxLand(landSquash);
            }
            py = floor.h; vy = 0f;
            grounded = true; onBuilding = floor; wallRunning = false;
        }

        // 騎樓、高架橋底下往上跳：頭頂到天花板就停住
        for (int k = 0; k < c; k++) {
            CityMap.Solid b = map.hits[k];
            if (b.base > 2f && prevY + 1.6f <= b.base + 0.02f && py + 1.6f > b.base && b.contains(px, pz)) {
                py = b.base - 1.61f; if (vy > 0f) vy = 0f;
                if (swinging || zipping) {        // 絲隔著天花板拉不上去：鬆開，往騎樓外面衝出去
                    swinging = false; zipping = false;
                    CityMap.Solid w = null; float best = 9f;
                    for (int j = 0; j < c; j++) {
                        CityMap.Solid o = map.hits[j];
                        if (o.base > 1f || o.h < py + 1f) continue;
                        o.nearest(px, pz, nearOut);
                        if (nearOut[4] < best) { best = nearOut[4]; w = o; }
                    }
                    (w != null ? w : b).nearest(px, pz, nearOut);
                    vx = nearOut[2] * 11f; vz = nearOut[3] * 11f;
                }
            }
        }

        // 2. 牆壁：推回外側
        for (int pass = 0; pass < 3; pass++) {
            boolean moved = false;
            for (int k = 0; k < c; k++) {
                CityMap.Solid b = map.hits[k];
                if (py >= b.h - 0.4f || py + 1.6f <= b.base) continue;
                boolean in = b.contains(px, pz);
                b.nearest(px, pz, nearOut);
                if (!in && nearOut[4] >= R) continue;
                float nx = nearOut[2], nz = nearOut[3];
                if (!in && nearOut[4] > 0.01f) { nx = (px - nearOut[0]) / nearOut[4]; nz = (pz - nearOut[1]) / nearOut[4]; }
                px = nearOut[0] + nx * (R + 0.002f); pz = nearOut[1] + nz * (R + 0.002f);
                float vn = vx * nx + vz * nz;
                if (vn < 0f) { vx -= vn * nx * 1.15f; vz -= vn * nz * 1.15f; }
                if (hitB == null || b.h >= hitB.h) { hitNx = nx; hitNz = nz; hitB = b; }
                moved = true;
            }
            if (!moved) break;
        }
        // 3. 夾在相連的建築之間：退回上一個位置；真的卡在裡面就放到屋頂上
        float sx = px - prevX, sz = pz - prevZ;
        if (hitB != null && (insideAny() || sx * sx + sz * sz > 9f)) {
            px = prevX; pz = prevZ; vx *= 0.3f; vz *= 0.3f;
            CityMap.Solid top = null;
            c = map.query(px, pz, px, pz);
            for (int k = 0; k < c; k++) {
                CityMap.Solid b = map.hits[k];
                if (py < b.h - 0.4f && py + 1.6f > b.base && b.contains(px, pz) && (top == null || b.h > top.h)) top = b;
            }
            if (top != null) {
                py = top.h; vy = 0f; swinging = false; zipping = false; wallRunning = false;
                grounded = true; landed = true; onBuilding = top; hitB = null;
            }
        }

        if (!landed && !swinging && !zipping && hitB != null && (inputMoveZ > 0.15f || Math.abs(inputMoveX) > 0.2f)) {
            wallRunning = true;
            wallNx = hitNx; wallNz = hitNz; wallBld = hitB;
        } else if (hitB == null) {
            wallRunning = false;
            wallBld = null;
        }

        if (map.zone(px, pz) == CityMap.WATER) {
            if (py <= WATER_Y + 0.5f) {                     // 掉進基隆河：水花一濺彈回空中
                py = WATER_Y + 0.5f; vy = 24f; wallRunning = false; landed = false; grounded = false; onBuilding = null;
                flipT = 0.72f;
                spawnSparks(px, py, pz, 18, 0.55f, 0.8f, 0.95f);
                if (listener != null) { listener.onSfxLand(0.8f); if (time - waterToast > 6f) { waterToast = time; listener.onToast("撲通！快射蜘蛛絲飛過基隆河！", 1600); } }
            }
        } else {
            float floorY = map.ground(px, pz);
            if (py <= floorY + (grounded && vy <= 0f && onBuilding == null ? 0.45f : 0f)) {   // 下坡時貼著地面走
                if (!grounded && vy < -10f) {
                    float imp = clamp(-vy / 22f, 0.35f, 1.0f);
                    landSquash = imp;
                    shake = clamp(imp * 0.7f, 0.15f, 0.75f);
                    if (listener != null) listener.onSfxLand(imp);
                    spawnSparks(px, floorY + 0.1f, pz, 8, 0.8f, 0.85f, 0.9f);
                }
                py = floorY; vy = 0f; grounded = true; onBuilding = null; wallRunning = false; landed = true;
            }
        }
        if (!landed && grounded) { grounded = false; onBuilding = null; }
    }

    private boolean insideAny() {
        int c = map.query(px, pz, px, pz);
        for (int k = 0; k < c; k++) {
            CityMap.Solid b = map.hits[k];
            if (py < b.h - 0.4f && py + 1.6f > b.base && b.contains(px, pz)) return true;
        }
        return false;
    }

    /** 鏡頭不穿牆：回傳從 a 看向 b 可用的比例 */
    public float cameraClip(float ax, float ay, float az, float bx, float by, float bz) {
        float dx = bx - ax, dy = by - ay, dz = bz - az, l = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (l < 0.1f) return 1f;
        float t = map.raycast(ax, ay, az, dx / l, dy / l, dz / l, l + 0.5f);
        return t < 0f ? 1f : clamp((t - 0.5f) / l, 0.12f, 1f);
    }

    public void stepAmbient() {
        respawnCars = 2; respawnPeds = 3;
        for (Car c : cars) stepCar(c);
        for (Pedestrian p : pedestrians) stepPed(p);
        // 更新粒子
        for (int i = particles.size() - 1; i >= 0; i--) {
            Particle p = particles.get(i);
            p.x += p.vx * DT; p.y += p.vy * DT; p.z += p.vz * DT;
            p.vy -= 14f * DT;
            p.life -= DT;
            if (p.life <= 0f) particles.remove(i);
        }
    }

    private void spawnSparks(float x, float y, float z, int n, float r, float g, float b) {
        for (int i = 0; i < n; i++) {
            float a = (float) (Math.random() * T2);
            float e = (float) ((Math.random() - 0.3) * Math.PI);
            float sp = 3f + (float) Math.random() * 8f;
            Particle p = new Particle();
            p.x = x; p.y = y; p.z = z;
            p.vx = (float) (Math.cos(a) * Math.cos(e) * sp);
            p.vy = (float) (Math.sin(e) * sp + 2f);
            p.vz = (float) (Math.sin(a) * Math.cos(e) * sp);
            p.life = 0.45f + (float) Math.random() * 0.35f;
            p.maxLife = 0.8f;
            p.size = 0.14f + (float) Math.random() * 0.15f;
            p.r = r; p.g = g; p.b = b;
            particles.add(p);
        }
    }

    public static float clamp(float v, float a, float b) { return Math.max(a, Math.min(b, v)); }
    public static float lerp(float a, float b, float t) { return a + (b - a) * t; }
    public static float angDiff(float a, float b) {
        float d = ((b - a + (float) Math.PI) % T2 + T2) % T2 - (float) Math.PI;
        return d;
    }
}
