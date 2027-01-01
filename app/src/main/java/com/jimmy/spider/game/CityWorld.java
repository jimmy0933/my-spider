package com.jimmy.spider.game;

import java.util.ArrayList;
import java.util.Random;

/**
 * 3D 寫實開放都市物理引擎：摩天大樓群、3D 鐘擺射絲擺盪、屋頂飛躍、飛簷走壁、
 * 街道寫實車流（含紐約計程車）與人行道漫步行人。
 */
public final class CityWorld {
    public static final float DT = 1f / 60f;
    public static final float GRAV = 27.5f;
    public static final float BLOCK = 58f;
    public static final int GRID_HALF = 5;
    public static final float CITY_LIMIT = (GRID_HALF + 0.65f) * BLOCK;
    public static final float WEB_RANGE = 122f;
    public static final float ZIP_RANGE = 98f;
    public static final float T2 = (float) (Math.PI * 2.0);

    public static final int MODE_TITLE = 0;
    public static final int MODE_PLAY = 1;
    public static final int MODE_PAUSE = 2;
    public static final int MODE_END = 3;

    public static final String[] LV_NAME = {"曼哈頓晨光", "夕陽金輝", "霓虹夜城"};
    public static final String[] LV_SUB  = {"MIDTOWN DAYLIGHT", "GOLDEN SUNSET", "MIDNIGHT NEON"};
    public static final int[] LV_SEED = {20271, 20272, 20273};

    public static final class Building {
        public int id;
        public float x, z, w, d, h, topH;
        public int style; // 0..5
        public boolean hasSetback;
        public float sbW, sbD, sbH;
        public float spire;
        public boolean waterTower, helipad, billboard;
        public int billboardColor;
        public float[][] zipPoints;
    }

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

    public static final class Car {
        public int type; // 0..5
        public boolean axisX;
        public float dir;
        public float x, z, speed, length;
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
        public float height;
        public float minCoord, maxCoord;
        public boolean alongX;
        public float coatR, coatG, coatB;
        public float pantsR, pantsG, pantsB;
        public float skinR, skinG, skinB;
        public float hairR, hairG, hairB;
        public int style;     // 0=商務西裝, 1=長大衣, 2=休閒連帽衣, 3=運動夾克
        public int accessory; // 0=無, 1=後背包, 2=手提公事包/托特包, 3=棒球帽/毛帽
    }

    public static final class TreeProp {
        public float x, z, scale;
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

    public final ArrayList<Building> buildings = new ArrayList<>();
    public final ArrayList<HoloRing> rings = new ArrayList<>();
    public final ArrayList<Car> cars = new ArrayList<>();
    public final ArrayList<Pedestrian> pedestrians = new ArrayList<>();
    public final ArrayList<TreeProp> trees = new ArrayList<>();
    public final ArrayList<Particle> particles = new ArrayList<>();

    public int mode = MODE_TITLE;
    public int level = 1;
    public float time = 0f;
    public int score = 0;
    public int ringsGot = 0;
    public int goal = 15;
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
    public Building onBuilding;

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
    public Building wallBld;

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

    public void loadLevel(int lv) {
        this.level = Math.max(0, Math.min(2, lv));
        generateCity(LV_SEED[this.level]);

        Building start = buildings.get(0);
        for (Building b : buildings) {
            if (b.x > 10 && b.z < 10 && b.z > -80 && b.h < 56) {
                start = b;
                break;
            }
        }
        px = start.x;
        py = start.h;
        pz = start.z + start.d * 0.35f;
        vx = vy = vz = 0f;
        yaw = 0f;
        camYaw = 0f;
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
        score = 0;
        ringsGot = 0;
        combo = 0;
        comboTimer = 0f;
        maxSpeed = 0f;
        swings = 0;
        completed = false;
        shake = 0f;
        particles.clear();
    }

    private void generateCity(int seed) {
        Random R = new Random(seed);
        buildings.clear();
        rings.clear();
        cars.clear();
        pedestrians.clear();
        trees.clear();

        int id = 0;
        for (int gx = -GRID_HALF; gx <= GRID_HALF; gx++) {
            for (int gz = -GRID_HALF; gz <= GRID_HALF; gz++) {
                if (gx == 0 && gz == 0) {
                    // 中央廣場種植四棵城市路樹
                    for (float sx : new float[]{-14f, 14f}) {
                        for (float sz : new float[]{-14f, 14f}) {
                            TreeProp tp = new TreeProp();
                            tp.x = sx; tp.z = sz; tp.scale = 0.9f + R.nextFloat() * 0.35f;
                            trees.add(tp);
                        }
                    }
                    continue;
                }

                float cx = gx * BLOCK, cz = gz * BLOCK;
                float distC = (float) Math.hypot(gx, gz);
                boolean landmark = (gx == 0 && gz == -1) || (gx == 1 && gz == -2) || (gx == -2 && gz == -1);
                float baseH = landmark
                    ? 114f + R.nextFloat() * 34f
                    : Math.max(24f, (98f - distC * 8.2f) * (0.55f + R.nextFloat() * 0.72f));
                float w = landmark ? 34f : 24f + R.nextFloat() * 13f;
                float d = landmark ? 34f : 24f + R.nextFloat() * 13f;
                float ox = (R.nextFloat() - 0.5f) * (36f - w);
                float oz = (R.nextFloat() - 0.5f) * (36f - d);

                Building b = new Building();
                b.id = id++;
                b.x = cx + ox;
                b.z = cz + oz;
                b.w = w;
                b.d = d;
                b.h = Math.round(baseH);
                if (landmark) b.style = R.nextFloat() < 0.6f ? 0 : 5;
                else if (b.h > 68) b.style = R.nextInt(3);
                else if (b.h > 46) b.style = R.nextInt(5);
                else b.style = R.nextFloat() < 0.55f ? 4 : 3;

                if (b.h > 60 && R.nextFloat() < 0.68f) {
                    b.hasSetback = true;
                    b.sbW = w * (0.62f + R.nextFloat() * 0.14f);
                    b.sbD = d * (0.62f + R.nextFloat() * 0.14f);
                    b.sbH = Math.round(12f + R.nextFloat() * 20f);
                    b.topH = b.h + b.sbH;
                } else {
                    b.topH = b.h;
                }

                if (landmark || (b.topH > 86 && R.nextFloat() < 0.6f)) b.spire = 16f + R.nextFloat() * 18f;
                if ((b.style == 3 || b.style == 4) && b.h < 68 && R.nextFloat() < 0.58f) b.waterTower = true;
                if (b.style <= 2 && b.spire == 0 && b.topH > 60 && R.nextFloat() < 0.45f) b.helipad = true;
                if (distC <= 3.3f && R.nextFloat() < 0.35f) {
                    b.billboard = true;
                    b.billboardColor = R.nextInt(4);
                }

                float hw = w * 0.5f, hd = d * 0.5f;
                if (b.hasSetback) {
                    b.zipPoints = new float[][]{
                        {b.x - hw + 1.2f, b.h, b.z - hd + 1.2f},
                        {b.x + hw - 1.2f, b.h, b.z - hd + 1.2f},
                        {b.x - hw + 1.2f, b.h, b.z + hd - 1.2f},
                        {b.x + hw - 1.2f, b.h, b.z + hd - 1.2f},
                        {b.x, b.topH, b.z}
                    };
                } else {
                    b.zipPoints = new float[][]{
                        {b.x - hw + 1.2f, b.h, b.z - hd + 1.2f},
                        {b.x + hw - 1.2f, b.h, b.z - hd + 1.2f},
                        {b.x - hw + 1.2f, b.h, b.z + hd - 1.2f},
                        {b.x + hw - 1.2f, b.h, b.z + hd - 1.2f}
                    };
                }
                buildings.add(b);

                // 人行道街樹（市中心街區外緣）
                if (Math.abs(gx) <= 3 && Math.abs(gz) <= 3 && R.nextFloat() < 0.65f) {
                    TreeProp tp = new TreeProp();
                    tp.x = cx + (R.nextBoolean() ? 19.5f : -19.5f);
                    tp.z = cz + (R.nextFloat() - 0.5f) * 28f;
                    tp.scale = 0.8f + R.nextFloat() * 0.4f;
                    trees.add(tp);
                }
            }
        }

        // 高空光環檢查點
        for (int i = 0; i < 24; i++) {
            float lane = (R.nextInt(7) - 3) * BLOCK + BLOCK * 0.5f;
            float along = (R.nextFloat() * 6f - 3f) * BLOCK;
            boolean horiz = (i % 2 == 0);
            HoloRing r = new HoloRing();
            r.x = horiz ? along : lane;
            r.z = horiz ? lane : along;
            r.y = 26f + R.nextFloat() * 52f;
            r.rotY = horiz ? (float) (Math.PI * 0.5) : 0f;
            r.pulse = R.nextFloat() * T2;
            rings.add(r);
        }

        // 72 輛多樣化寫實紐約車流（房車 / 黃色計程車 / SUV / NYPD 警車 / MTA 都會公車 / 物流貨車）
        float[][] sedanCols = {
            {0.88f, 0.90f, 0.94f}, {0.10f, 0.13f, 0.18f}, {0.68f, 0.11f, 0.14f},
            {0.12f, 0.28f, 0.52f}, {0.34f, 0.38f, 0.44f}, {0.18f, 0.44f, 0.36f},
            {0.58f, 0.56f, 0.52f}
        };
        for (int i = 0; i < 72; i++) {
            Car c = new Car();
            c.axisX = (i % 2 == 0);
            int laneIdx = (i / 2) % 9 - 4;
            c.dir = ((i / 18) % 2 == 0) ? 1f : -1f;
            float roadCenter = laneIdx * BLOCK + BLOCK * 0.5f;
            float laneOff = c.dir * 3.5f;
            // 同車道均勻錯開間距，避免車輛重疊穿模
            int slotInLane = (i / 36);
            float basePos = -CITY_LIMIT + 40f + slotInLane * 145f + R.nextFloat() * 75f + (laneIdx * 23f);
            float pos = ((basePos + CITY_LIMIT) % (CITY_LIMIT * 2f)) - CITY_LIMIT;
            c.x = c.axisX ? pos : roadCenter + laneOff;
            c.z = c.axisX ? roadCenter + laneOff : pos;

            int roll = i % 12;
            if (roll == 0 || roll == 6) c.type = VEH_TAXI;
            else if (roll == 1) c.type = VEH_POLICE;
            else if (roll == 2) c.type = VEH_BUS;
            else if (roll == 3) c.type = VEH_TRUCK;
            else if (roll == 4 || roll == 8 || roll == 10) c.type = VEH_SUV;
            else c.type = VEH_SEDAN;

            if (c.type == VEH_TAXI) {
                c.r = 0.96f; c.g = 0.72f; c.b = 0.08f; c.speed = 13.5f + R.nextFloat() * 5f; c.length = 4.6f;
            } else if (c.type == VEH_POLICE) {
                c.r = 0.92f; c.g = 0.94f; c.b = 0.98f; c.speed = 16.5f + R.nextFloat() * 4.5f; c.length = 4.8f;
            } else if (c.type == VEH_BUS) {
                c.r = 0.90f; c.g = 0.93f; c.b = 0.96f; c.speed = 9.5f + R.nextFloat() * 2.5f; c.length = 10.2f;
            } else if (c.type == VEH_TRUCK) {
                c.r = 0.86f; c.g = 0.88f; c.b = 0.90f; c.speed = 10.5f + R.nextFloat() * 3f; c.length = 7.4f;
            } else if (c.type == VEH_SUV) {
                float[] col = sedanCols[R.nextInt(sedanCols.length)];
                c.r = col[0]; c.g = col[1]; c.b = col[2]; c.speed = 12.5f + R.nextFloat() * 5.5f; c.length = 4.9f;
            } else {
                float[] col = sedanCols[R.nextInt(sedanCols.length)];
                c.r = col[0]; c.g = col[1]; c.b = col[2]; c.speed = 14.0f + R.nextFloat() * 6.5f; c.length = 4.5f;
            }
            c.sirenPhase = R.nextFloat() * T2;
            cars.add(c);
        }

        // 112 位多樣化都會街頭行人（西裝 / 長大衣 / 連帽衣 / 夾克 + 髮色 + 後背包 / 公事包 / 帽子）
        float[][] coats = {
            {0.14f, 0.17f, 0.24f}, {0.56f, 0.15f, 0.18f}, {0.18f, 0.38f, 0.34f},
            {0.70f, 0.56f, 0.40f}, {0.26f, 0.28f, 0.34f}, {0.14f, 0.28f, 0.52f},
            {0.66f, 0.32f, 0.18f}, {0.82f, 0.80f, 0.76f}, {0.22f, 0.22f, 0.24f},
            {0.34f, 0.46f, 0.28f}
        };
        float[][] skins = {
            {0.89f, 0.73f, 0.61f}, {0.77f, 0.57f, 0.43f}, {0.50f, 0.34f, 0.24f}, {0.93f, 0.80f, 0.70f}
        };
        float[][] hairs = {
            {0.08f, 0.07f, 0.07f}, {0.26f, 0.16f, 0.10f}, {0.58f, 0.44f, 0.24f},
            {0.42f, 0.42f, 0.44f}, {0.36f, 0.14f, 0.09f}
        };
        for (int i = 0; i < 112; i++) {
            int gx = R.nextInt(7) - 3;
            int gz = R.nextInt(7) - 3;
            float bx = gx * BLOCK, bz = gz * BLOCK;
            Pedestrian ped = new Pedestrian();
            ped.alongX = R.nextBoolean();
            float sideSign = R.nextBoolean() ? 1f : -1f;
            float sidewalkOff = sideSign * (19.0f + R.nextFloat() * 1.6f);
            float dir = R.nextBoolean() ? 1f : -1f;
            if (ped.alongX) {
                ped.minCoord = bx - 18.5f;
                ped.maxCoord = bx + 18.5f;
                ped.x = ped.minCoord + R.nextFloat() * 37f;
                ped.z = bz + sidewalkOff;
                ped.dirX = dir; ped.dirZ = 0f;
            } else {
                ped.minCoord = bz - 18.5f;
                ped.maxCoord = bz + 18.5f;
                ped.x = bx + sidewalkOff;
                ped.z = ped.minCoord + R.nextFloat() * 37f;
                ped.dirX = 0f; ped.dirZ = dir;
            }
            ped.speed = 1.15f + R.nextFloat() * 0.85f;
            ped.walkPhase = R.nextFloat() * T2;
            ped.pauseTimer = 0f;
            ped.height = 1.60f + R.nextFloat() * 0.24f;
            float[] ct = coats[R.nextInt(coats.length)];
            ped.coatR = ct[0]; ped.coatG = ct[1]; ped.coatB = ct[2];
            float pShade = 0.12f + R.nextFloat() * 0.20f;
            ped.pantsR = pShade; ped.pantsG = pShade + 0.02f; ped.pantsB = pShade + 0.09f;
            float[] sk = skins[R.nextInt(skins.length)];
            ped.skinR = sk[0]; ped.skinG = sk[1]; ped.skinB = sk[2];
            float[] hr = hairs[R.nextInt(hairs.length)];
            ped.hairR = hr[0]; ped.hairG = hr[1]; ped.hairB = hr[2];
            ped.style = R.nextInt(4);
            ped.accessory = R.nextInt(4);
            pedestrians.add(ped);
        }
    }

    /* ---------- 射絲擺盪 / 飛躍 / 跳躍指令 ---------- */
    private float[] closestPointOnWall(Building b, float tx, float ty, float tz) {
        float minX = b.x - b.w * 0.5f, maxX = b.x + b.w * 0.5f;
        float minZ = b.z - b.d * 0.5f, maxZ = b.z + b.d * 0.5f;
        float cx = clamp(tx, minX, maxX);
        float cz = clamp(tz, minZ, maxZ);
        if (cx > minX && cx < maxX && cz > minZ && cz < maxZ) {
            float dl = cx - minX, dr = maxX - cx, df = cz - minZ, db = maxZ - cz;
            float m = Math.min(Math.min(dl, dr), Math.min(df, db));
            if (m == dl) cx = minX;
            else if (m == dr) cx = maxX;
            else if (m == df) cz = minZ;
            else cz = maxZ;
        }
        float cy = clamp(ty, 10f, b.h - 1.5f);
        return new float[]{cx, cy, cz};
    }

    public boolean startAutoSwing(int pointerId) {
        if (mode != MODE_PLAY || swinging) return false;
        float fx = (float) -Math.sin(camYaw), fz = (float) -Math.cos(camYaw);
        float rx = (float) Math.cos(camYaw), rz = (float) -Math.sin(camYaw);
        float lookAhead = 28f + clamp((float) Math.hypot(vx, vz) * 0.65f, 0f, 26f);
        float tx = px + fx * lookAhead, tz = pz + fz * lookAhead, ty = py + 34f;

        float[] best = null;
        float bestScore = 1e9f;
        for (Building b : buildings) {
            if (b.h < py + 6f && b.h < 22f) continue;
            float[] pt = closestPointOnWall(b, tx, Math.min(b.h - 2f, ty), tz);
            float dx = pt[0] - px, dy = pt[1] - (py + 1.4f), dz = pt[2] - pz;
            float dist = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (dist < 11f || dist > WEB_RANGE || dy < 4f) continue;
            float hDist = Math.max(1f, (float) Math.hypot(dx, dz));
            float fwdDot = (dx * fx + dz * fz) / hDist;
            if (fwdDot < 0.08f) continue;
            float side = Math.abs((dx * rx + dz * rz) / hDist);
            float sc = Math.abs(dist - 46f) * 0.9f + (1f - fwdDot) * 58f + Math.abs(dy - 30f) * 0.6f - side * 6f;
            if (sc < bestScore) {
                bestScore = sc;
                best = pt;
            }
        }
        if (best == null) {
            hasMissWeb = true;
            missX = px + fx * 35f; missY = py + 22f; missZ = pz + fz * 35f; missT = 0.2f;
            if (listener != null) {
                listener.onSfxThwip();
                listener.onToast("附近沒有夠高的大樓，往市中心方向試試！", 2000);
            }
            return false;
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
        float bestT = WEB_RANGE + 30f;
        float[] hit = null;
        for (Building b : buildings) {
            float t = intersectAABB(ox, oy, oz, dx, dy, dz,
                b.x - b.w * 0.5f, 0f, b.z - b.d * 0.5f,
                b.x + b.w * 0.5f, b.h, b.z + b.d * 0.5f);
            if (t > 2f && t < bestT) {
                bestT = t;
                hit = new float[]{ox + dx * t, oy + dy * t, oz + dz * t};
            }
            if (b.hasSetback) {
                float t2 = intersectAABB(ox, oy, oz, dx, dy, dz,
                    b.x - b.sbW * 0.5f, b.h, b.z - b.sbD * 0.5f,
                    b.x + b.sbW * 0.5f, b.topH, b.z + b.sbD * 0.5f);
                if (t2 > 2f && t2 < bestT) {
                    bestT = t2;
                    hit = new float[]{ox + dx * t2, oy + dy * t2, oz + dz * t2};
                }
            }
        }
        return hit;
    }

    private static float intersectAABB(float ox, float oy, float oz, float dx, float dy, float dz,
                                       float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
        float tmin = 0f, tmax = 1e9f;
        float[] o = {ox, oy, oz}, d = {dx, dy, dz}, mn = {minX, minY, minZ}, mx = {maxX, maxY, maxZ};
        for (int i = 0; i < 3; i++) {
            if (Math.abs(d[i]) < 1e-6f) {
                if (o[i] < mn[i] || o[i] > mx[i]) return -1f;
            } else {
                float inv = 1f / d[i];
                float t1 = (mn[i] - o[i]) * inv;
                float t2 = (mx[i] - o[i]) * inv;
                if (t1 > t2) { float tmp = t1; t1 = t2; t2 = tmp; }
                tmin = Math.max(tmin, t1);
                tmax = Math.min(tmax, t2);
                if (tmin > tmax) return -1f;
            }
        }
        return tmin;
    }

    private void updateZipTarget() {
        if (zipping) { hasZipTarget = false; return; }
        float fx = (float) (-Math.sin(camYaw) * Math.cos(camPitch));
        float fy = (float) Math.sin(camPitch);
        float fz = (float) (-Math.cos(camYaw) * Math.cos(camPitch));
        float bestSc = 1e9f;
        boolean found = false;
        for (Building b : buildings) {
            if (Math.abs(b.x - px) > ZIP_RANGE + 25f || Math.abs(b.z - pz) > ZIP_RANGE + 25f) continue;
            for (float[] zp : b.zipPoints) {
                float dx = zp[0] - px, dy = zp[1] - (py + 1.5f), dz = zp[2] - pz;
                float dist = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (dist < 12f || dist > ZIP_RANGE) continue;
                float dot = (dx * fx + dy * fy + dz * fz) / dist;
                if (dot < 0.78f) continue;
                float sc = (1f - dot) * 140f + dist * 0.45f;
                if (sc < bestSc) {
                    bestSc = sc;
                    ztX = zp[0]; ztY = zp[1]; ztZ = zp[2];
                    found = true;
                }
            }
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

        float prevY = py;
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

            if (py < 11f && ropeLen > 12f) ropeLen = Math.max(11f, ropeLen - 18f * DT);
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

        if (Math.abs(px) > CITY_LIMIT) { px = Math.signum(px) * CITY_LIMIT; vx = -Math.signum(px) * Math.max(10f, Math.abs(vx) * 0.6f); }
        if (Math.abs(pz) > CITY_LIMIT) { pz = Math.signum(pz) * CITY_LIMIT; vz = -Math.signum(pz) * Math.max(10f, Math.abs(vz) * 0.6f); }

        resolveBuildings(prevY);
        updateZipTarget();

        float totalSpd = (float) Math.sqrt(vx * vx + vy * vy + vz * vz);
        if (totalSpd > maxSpeed) maxSpeed = totalSpd;

        // 收集高空光環
        for (HoloRing r : rings) {
            if (r.collected) continue;
            float d = (float) Math.sqrt((px - r.x) * (px - r.x) + (py + 0.9f - r.y) * (py + 0.9f - r.y) + (pz - r.z) * (pz - r.z));
            if (d < 5.6f) {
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

    private void resolveBuildings(float prevY) {
        float R = 0.55f;
        boolean landed = false;
        Building hitB = null;
        float hitNx = 0f, hitNz = 0f;

        for (Building b : buildings) {
            float hw = b.w * 0.5f + R, hd = b.d * 0.5f + R;
            if (Math.abs(px - b.x) > hw || Math.abs(pz - b.z) > hd) continue;

            if (py <= b.h + 0.35f && prevY >= b.h - 1.2f && vy <= 0.5f && !swinging) {
                if (!grounded && vy < -10f) {
                    landSquash = clamp(-vy / 22f, 0.35f, 1.0f);
                    if (listener != null) listener.onSfxLand(landSquash);
                }
                py = b.h; vy = 0f;
                grounded = true; onBuilding = b; wallRunning = false;
                landed = true;
                continue;
            }
            if (py < b.h - 0.4f) {
                float dx = px - b.x, dz = pz - b.z;
                float penX = hw - Math.abs(dx), penZ = hd - Math.abs(dz);
                if (penX < penZ) {
                    hitNx = dx >= 0 ? 1f : -1f; hitNz = 0f;
                    px = b.x + hitNx * hw;
                    if (vx * hitNx < 0) vx *= -0.15f;
                } else {
                    hitNx = 0f; hitNz = dz >= 0 ? 1f : -1f;
                    pz = b.z + hitNz * hd;
                    if (vz * hitNz < 0) vz *= -0.15f;
                }
                hitB = b;
            }
            if (b.hasSetback && py >= b.h - 0.5f) {
                float shw = b.sbW * 0.5f + R, shd = b.sbD * 0.5f + R;
                if (Math.abs(px - b.x) < shw && Math.abs(pz - b.z) < shd) {
                    if (py <= b.topH + 0.35f && prevY >= b.topH - 1.2f && vy <= 0.5f && !swinging) {
                        py = b.topH; vy = 0f; grounded = true; onBuilding = b; wallRunning = false; landed = true;
                    } else if (py < b.topH - 0.4f) {
                        float dx = px - b.x, dz = pz - b.z;
                        if (shw - Math.abs(dx) < shd - Math.abs(dz)) {
                            float nx = dx >= 0 ? 1f : -1f; px = b.x + nx * shw; if (vx * nx < 0) vx = 0f;
                        } else {
                            float nz = dz >= 0 ? 1f : -1f; pz = b.z + nz * shd; if (vz * nz < 0) vz = 0f;
                        }
                    }
                }
            }
        }

        if (!landed && !swinging && !zipping && hitB != null && (inputMoveZ > 0.15f || Math.abs(inputMoveX) > 0.2f)) {
            wallRunning = true;
            wallNx = hitNx; wallNz = hitNz; wallBld = hitB;
        } else if (hitB == null) {
            wallRunning = false;
            wallBld = null;
        }

        if (py <= 0f) {
            if (!grounded && vy < -10f) {
                float imp = clamp(-vy / 22f, 0.35f, 1.0f);
                landSquash = imp;
                shake = clamp(imp * 0.7f, 0.15f, 0.75f);
                if (listener != null) listener.onSfxLand(imp);
                spawnSparks(px, 0.1f, pz, 8, 0.8f, 0.85f, 0.9f);
            }
            py = 0f; vy = 0f; grounded = true; onBuilding = null; wallRunning = false; landed = true;
        }
        if (!landed && grounded) { grounded = false; onBuilding = null; }
    }

    public void stepAmbient() {
        // 更新街道車流 + 輪胎滾動與警燈閃爍相位
        for (Car c : cars) {
            c.wheelSpin += c.speed * DT * 145f;
            c.sirenPhase += DT * 9.5f;
            if (c.axisX) {
                c.x += c.dir * c.speed * DT;
                if (Math.abs(c.x) > CITY_LIMIT) c.x = -c.dir * CITY_LIMIT;
            } else {
                c.z += c.dir * c.speed * DT;
                if (Math.abs(c.z) > CITY_LIMIT) c.z = -c.dir * CITY_LIMIT;
            }
        }
        // 更新人行道漫步行人（自然走動＋偶爾在街角短暫駐足張望）
        for (Pedestrian ped : pedestrians) {
            if (ped.pauseTimer > 0f) {
                ped.pauseTimer -= DT;
                continue;
            }
            ped.walkPhase += ped.speed * DT * 4.6f;
            if (ped.alongX) {
                ped.x += ped.dirX * ped.speed * DT;
                if (ped.x < ped.minCoord) { ped.x = ped.minCoord; ped.dirX = 1f; ped.pauseTimer = 0.7f; }
                else if (ped.x > ped.maxCoord) { ped.x = ped.maxCoord; ped.dirX = -1f; ped.pauseTimer = 0.7f; }
            } else {
                ped.z += ped.dirZ * ped.speed * DT;
                if (ped.z < ped.minCoord) { ped.z = ped.minCoord; ped.dirZ = 1f; ped.pauseTimer = 0.7f; }
                else if (ped.z > ped.maxCoord) { ped.z = ped.maxCoord; ped.dirZ = -1f; ped.pauseTimer = 0.7f; }
            }
        }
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
