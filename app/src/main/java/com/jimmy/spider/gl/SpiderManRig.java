package com.jimmy.spider.gl;

import android.opengl.Matrix;

import com.jimmy.spider.game.CityWorld;

/**
 * 經典寫實 3D 蜘蛛人關節骨架 + 自然流暢動作阻尼混合系統（平滑過渡、落地緩衝、奔跑轉向傾角、動態擺盪）
 */
public final class SpiderManRig {
    public interface DrawCallback {
        void drawPart(Mesh mesh, float[] modelMat, int texId,
                      float r, float g, float b,
                      float rough, float metal,
                      float emiR, float emiG, float emiB, float emiInt);
    }

    private Mesh pelvisMesh, beltMesh, vPointMesh, torsoMesh;
    private Mesh neckMesh, headMesh, eyeLensMesh, eyeRimMesh;
    private Mesh shoulderMesh, upperArmMesh, forearmMesh, palmMesh, fingerLongMesh, fingerCurlMesh;
    private Mesh thighMesh, kneeMesh, calfMesh, footMesh;

    // 當前平滑插值後的關節角度（所有動作皆透過平滑阻尼過渡，絕不生硬跳幀）
    private float hipsY = 0.96f, hipsPitch = 0f, hipsRoll = 0f;
    private float torsoPitch = 0f, torsoYaw = 0f, torsoRoll = 0f;
    private float headPitch = 0f, headYaw = 0f, headRoll = 0f;
    private float armLPitch, armLYaw, armLRoll, elLPitch;
    private float armRPitch, armRYaw, armRRoll, elRPitch;
    private float legLPitch, legLYaw, legLRoll, kneeLPitch;
    private float legRPitch, legRYaw, legRRoll, kneeRPitch;

    // 即時世界座標手腕位置（供 3D 蛛絲精準對齊）
    public final float[] handLWorld = new float[3];
    public final float[] handRWorld = new float[3];

    private final float[] mRoot = new float[16];
    private final float[] mHips = new float[16];
    private final float[] mTorso = new float[16];
    private final float[] mHead = new float[16];
    private final float[] mLimb = new float[16];
    private final float[] mSub = new float[16];
    private final float[] mHand = new float[16];
    private final float[] mTmp = new float[16];

    public void createMeshes() {
        pelvisMesh = Mesh.capsule(0.148f, 0.13f, 16);
        beltMesh = Mesh.lathe(new float[][]{
            {0.142f, -0.045f}, {0.162f, 0.01f}, {0.156f, 0.068f}
        }, 20, 1.0f, 0.82f);
        vPointMesh = Mesh.cylinder(0.002f, 0.088f, 0.14f, 4);

        // V 型運動員雕塑軀幹（胸肌飽滿、背闊肌展開、腰線收緊）
        torsoMesh = Mesh.lathe(new float[][]{
            {0.140f, 0.00f},
            {0.154f, 0.12f},
            {0.188f, 0.27f},
            {0.230f, 0.42f},
            {0.214f, 0.50f},
            {0.090f, 0.54f}
        }, 24, 1.06f, 0.72f);

        neckMesh = Mesh.cylinder(0.062f, 0.078f, 0.11f, 14);
        headMesh = Mesh.sculptedHead(0.138f);
        eyeRimMesh = Mesh.spiderEye(1.18f);
        eyeLensMesh = Mesh.spiderEye(0.95f);

        shoulderMesh = Mesh.sphere(0.088f, 14, 10);
        upperArmMesh = Mesh.capsule(0.062f, 0.23f, 14);
        forearmMesh = Mesh.cylinder(0.056f, 0.044f, 0.25f, 14);
        palmMesh = Mesh.box(0.068f, 0.075f, 0.036f);
        fingerLongMesh = Mesh.capsule(0.011f, 0.052f, 6);
        fingerCurlMesh = Mesh.capsule(0.011f, 0.032f, 6);

        thighMesh = Mesh.cylinder(0.086f, 0.066f, 0.38f, 14);
        kneeMesh = Mesh.sphere(0.068f, 12, 8);
        calfMesh = Mesh.cylinder(0.066f, 0.048f, 0.38f, 14);
        footMesh = Mesh.capsule(0.046f, 0.15f, 10);
    }

    private static float damp(float cur, float target, float speed, float dt) {
        return cur + (target - cur) * (1f - (float) Math.exp(-speed * dt));
    }

    public void updatePose(CityWorld w, float dt, boolean isTitle) {
        // 目標關節姿態（角度單位：度，方便 GL Matrix.rotateM）
        float tHipsY = 0.96f, tHipsP = 0f, tHipsR = 0f;
        float tTorsoP = 0f, tTorsoY = 0f, tTorsoR = 0f;
        float tHeadP = 0f, tHeadY = 0f, tHeadR = 0f;
        float tALP = 0f, tALY = 0f, tALR = -16f, tELP = 28f;
        float tARP = 0f, tARY = 0f, tARR = 16f, tERP = 28f;
        float tLLP = 0f, tLLY = 0f, tLLR = 0f, tKLP = 0f;
        float tLRP = 0f, tLRY = 0f, tLRR = 0f, tKRP = 0f;

        float blend = 12f;
        float hSpd = (float) Math.hypot(w.vx, w.vz);

        if (isTitle) {
            // 經典參考圖英雄低蹲＋吐絲手勢＋微微呼吸起伏
            float br = (float) Math.sin(w.time * 2.6f) * 0.016f;
            tHipsY = 0.56f + br;
            tTorsoP = -35f; tTorsoY = -12f; tTorsoR = 4f;
            tHeadP = 30f; tHeadY = 14f; tHeadR = -3f;
            tLRP = 88f; tLRY = -14f; tLRR = 26f; tKRP = -116f;
            tLLP = 72f; tLLY = 18f; tLLR = -34f; tKLP = -94f;
            tARP = 60f; tARY = 12f; tARR = -8f; tERP = 22f;
            tALP = 38f; tALY = -16f; tALR = -76f; tELP = 14f;
            blend = 10f;
        } else if (w.zipping) {
            // 雙手拉絲流線飛躍
            tHipsP = -62f;
            tHeadP = 44f;
            tALP = 148f; tALR = -10f; tELP = 8f;
            tARP = 148f; tARR = 10f; tERP = 8f;
            tLLP = -18f; tKLP = -52f;
            tLRP = 24f; tKRP = -68f;
            blend = 15f;
        } else if (w.swinging) {
            // 3D 鐘擺擺盪：自然離心力傾斜、單手精準拉絲、雙腿隨上升/下衝動態收展
            float pitchArc = CityWorld.clamp(w.vy * 1.9f, -38f, 42f);
            tHipsP = -20f + pitchArc;
            tHipsR = w.webHand * -12f + w.turnRate * 16f;
            tTorsoY = w.webHand * -16f;
            tHeadP = 18f - pitchArc * 0.35f;

            if (w.webHand > 0) {
                tARP = 162f; tARR = 14f; tERP = 6f;
                tALP = -24f; tALR = -48f; tELP = 44f;
            } else {
                tALP = 162f; tALR = -14f; tELP = 6f;
                tARP = -24f; tARR = 48f; tERP = 44f;
            }
            float tuck = w.vy > 0f ? 66f : 26f;
            tLLP = tuck; tLLR = -7f; tKLP = -78f;
            tLRP = tuck * 0.58f; tLRR = 7f; tKRP = -54f;
            blend = 10f;
        } else if (w.wallRunning) {
            // 沿著摩天大樓玻璃帷幕垂直奔跑
            float s = (float) Math.sin(w.runCycle);
            float c = (float) Math.cos(w.runCycle);
            tHipsP = -76f;
            tTorsoY = -s * 12f;
            tHeadP = 38f;
            tLLP = s * 56f; tKLP = Math.min(0f, -c * 65f - 20f);
            tLRP = -s * 56f; tKRP = Math.min(0f, c * 65f - 20f);
            tALP = -s * 48f + 24f; tALR = -14f; tELP = 52f;
            tARP = s * 48f + 24f; tARR = 14f; tERP = 52f;
            blend = 16f;
        } else if (w.grounded) {
            if (hSpd > 0.6f) {
                // 自然流暢的運動員衝刺：帶骨盆上下律動、肩腰反向扭轉與過彎傾角
                float s = (float) Math.sin(w.runCycle);
                float c = (float) Math.cos(w.runCycle);
                float spdK = CityWorld.clamp(hSpd / 15.5f, 0.25f, 1.0f);
                tHipsY = 0.90f + Math.abs(c) * 0.08f * spdK - w.landSquash * 0.28f;
                tHipsR = w.turnRate * 14f;
                tTorsoP = -18f * spdK - w.landSquash * 18f;
                tTorsoY = -s * 14f * spdK;
                tHeadP = 12f * spdK;
                tLLP = s * 56f * spdK; tKLP = Math.min(-6f, (-c * 58f - 22f) * spdK);
                tLRP = -s * 56f * spdK; tKRP = Math.min(-6f, (c * 58f - 22f) * spdK);
                tALP = -s * 50f * spdK; tALR = -12f; tELP = 55f + Math.max(0f, -s) * 28f;
                tARP = s * 50f * spdK; tARR = 12f; tERP = 55f + Math.max(0f, s) * 28f;
                blend = 18f;
            } else {
                // 自然待命呼吸微蹲 + 落地緩衝下壓
                float br = (float) Math.sin(w.time * 2.4f) * 0.02f;
                float sq = w.landSquash;
                tHipsY = 0.86f + br - sq * 0.30f;
                tTorsoP = -12f - sq * 26f;
                tHeadP = 10f + sq * 20f;
                tHeadY = (float) Math.sin(w.time * 0.8f) * 10f;
                tLLP = 26f + sq * 52f; tLLR = -11f; tKLP = -44f - sq * 62f;
                tLRP = 18f + sq * 48f; tLRR = 11f; tKRP = -34f - sq * 56f;
                tALP = 10f + sq * 36f; tALR = -18f; tELP = 34f + sq * 20f;
                tARP = 14f + sq * 36f; tARR = 18f; tERP = 36f + sq * 20f;
                blend = 12f;
            }
        } else {
            // 空中自然動作：放手前空翻 -> 流線俯衝 -> 凌空躍起
            if (w.flipT > 0f) {
                tHipsP = -(1f - w.flipT / 0.72f) * 360f;
                tLLP = 72f; tKLP = -98f;
                tLRP = 72f; tKRP = -98f;
                tALP = 52f; tALR = -24f; tELP = 68f;
                tARP = 52f; tARR = 24f; tERP = 68f;
                blend = 26f;
            } else if (w.vy < -15f) {
                // 高空流線頭朝下俯衝
                tHipsP = -128f;
                tHeadP = 34f;
                tALP = -18f; tALR = -36f; tELP = 18f;
                tARP = -18f; tARR = 36f; tERP = 18f;
                tLLP = 14f; tLLR = -8f; tKLP = -24f;
                tLRP = 22f; tLRR = 8f; tKRP = -34f;
                blend = 7.5f;
            } else {
                // 凌空舒展飛躍
                tHipsP = -14f + CityWorld.clamp(w.vy * 0.9f, -18f, 18f);
                tHipsR = w.turnRate * 12f;
                tALP = 38f; tALR = -44f; tELP = 36f;
                tARP = 52f; tARR = 44f; tERP = 28f;
                tLLP = 54f; tLLR = -9f; tKLP = -76f;
                tLRP = -14f; tLRR = 9f; tKRP = -26f;
                blend = 9.5f;
            }
        }

        // 平滑阻尼插值（確保空翻不反向倒轉）
        hipsY = damp(hipsY, tHipsY, blend, dt);
        if (w.flipT > 0f) hipsPitch = tHipsP;
        else hipsPitch = damp(hipsPitch, tHipsP, blend, dt);
        hipsRoll = damp(hipsRoll, tHipsR, blend, dt);
        torsoPitch = damp(torsoPitch, tTorsoP, blend, dt);
        torsoYaw = damp(torsoYaw, tTorsoY, blend, dt);
        torsoRoll = damp(torsoRoll, tTorsoR, blend, dt);
        headPitch = damp(headPitch, tHeadP, blend, dt);
        headYaw = damp(headYaw, tHeadY, blend, dt);
        headRoll = damp(headRoll, tHeadR, blend, dt);

        armLPitch = damp(armLPitch, tALP, blend, dt);
        armLYaw = damp(armLYaw, tALY, blend, dt);
        armLRoll = damp(armLRoll, tALR, blend, dt);
        elLPitch = damp(elLPitch, tELP, blend, dt);

        armRPitch = damp(armRPitch, tARP, blend, dt);
        armRYaw = damp(armRYaw, tARY, blend, dt);
        armRRoll = damp(armRRoll, tARR, blend, dt);
        elRPitch = damp(elRPitch, tERP, blend, dt);

        legLPitch = damp(legLPitch, tLLP, blend, dt);
        legLYaw = damp(legLYaw, tLLY, blend, dt);
        legLRoll = damp(legLRoll, tLLR, blend, dt);
        kneeLPitch = damp(kneeLPitch, tKLP, blend, dt);

        legRPitch = damp(legRPitch, tLRP, blend, dt);
        legRYaw = damp(legRYaw, tLRY, blend, dt);
        legRRoll = damp(legRRoll, tLRR, blend, dt);
        kneeRPitch = damp(kneeRPitch, tKRP, blend, dt);
    }

    public void render(CityWorld w, TextureFactory tex, DrawCallback cb) {
        Matrix.setIdentityM(mRoot, 0);
        Matrix.translateM(mRoot, 0, w.px, w.py, w.pz);
        Matrix.rotateM(mRoot, 0, (float) Math.toDegrees(w.yaw), 0, 1, 0);

        // Hips
        System.arraycopy(mRoot, 0, mHips, 0, 16);
        Matrix.translateM(mHips, 0, 0, hipsY, 0);
        Matrix.rotateM(mHips, 0, hipsPitch, 1, 0, 0);
        Matrix.rotateM(mHips, 0, hipsRoll, 0, 0, 1);

        // 骨盆（光澤深藍）
        System.arraycopy(mHips, 0, mTmp, 0, 16);
        Matrix.translateM(mTmp, 0, 0, -0.01f, 0);
        Matrix.scaleM(mTmp, 0, 1.12f, 0.95f, 0.84f);
        cb.drawPart(pelvisMesh, mTmp, tex.blueSuitTex, 1, 1, 1, 0.28f, 0.36f, 0, 0, 0, 0);

        // 紅色 V 型腰帶
        System.arraycopy(mHips, 0, mTmp, 0, 16);
        Matrix.translateM(mTmp, 0, 0, 0.04f, 0);
        cb.drawPart(beltMesh, mTmp, tex.redWebTex, 1, 1, 1, 0.42f, 0.14f, 0, 0, 0, 0);

        System.arraycopy(mHips, 0, mTmp, 0, 16);
        Matrix.translateM(mTmp, 0, 0, -0.04f, -0.105f);
        Matrix.rotateM(mTmp, 0, 180f, 1, 0, 0);
        Matrix.rotateM(mTmp, 0, 45f, 0, 1, 0);
        Matrix.scaleM(mTmp, 0, 1.15f, 1.0f, 0.45f);
        cb.drawPart(vPointMesh, mTmp, tex.redWebTex, 1, 1, 1, 0.42f, 0.14f, 0, 0, 0, 0);

        // Torso
        System.arraycopy(mHips, 0, mTorso, 0, 16);
        Matrix.translateM(mTorso, 0, 0, 0.09f, 0);
        Matrix.rotateM(mTorso, 0, torsoPitch, 1, 0, 0);
        Matrix.rotateM(mTorso, 0, torsoYaw, 0, 1, 0);
        Matrix.rotateM(mTorso, 0, torsoRoll, 0, 0, 1);
        cb.drawPart(torsoMesh, mTorso, tex.chestTex, 1, 1, 1, 0.40f, 0.18f, 0, 0, 0, 0);

        // Head
        System.arraycopy(mTorso, 0, mHead, 0, 16);
        Matrix.translateM(mHead, 0, 0, 0.54f, 0);
        Matrix.rotateM(mHead, 0, headPitch, 1, 0, 0);
        Matrix.rotateM(mHead, 0, headYaw, 0, 1, 0);
        Matrix.rotateM(mHead, 0, headRoll, 0, 0, 1);

        System.arraycopy(mHead, 0, mTmp, 0, 16);
        Matrix.translateM(mTmp, 0, 0, 0.035f, 0);
        cb.drawPart(neckMesh, mTmp, tex.redWebTex, 1, 1, 1, 0.42f, 0.12f, 0, 0, 0, 0);

        System.arraycopy(mHead, 0, mTmp, 0, 16);
        Matrix.translateM(mTmp, 0, 0, 0.185f, 0);
        cb.drawPart(headMesh, mTmp, tex.maskTex, 1, 1, 1, 0.40f, 0.14f, 0, 0, 0, 0);

        // 經典鮮白杏仁狀大眼 + 粗黑框
        for (int s : new int[]{-1, 1}) {
            System.arraycopy(mHead, 0, mSub, 0, 16);
            Matrix.translateM(mSub, 0, s * 0.012f, 0.184f, -0.132f);
            Matrix.rotateM(mSub, 0, s * 19f, 0, 1, 0);
            Matrix.rotateM(mSub, 0, s * 6f, 0, 0, 1);
            Matrix.scaleM(mSub, 0, s, 1, 1);
            cb.drawPart(eyeRimMesh, mSub, 0, 0.04f, 0.045f, 0.055f, 0.25f, 0.3f, 0, 0, 0, 0);

            System.arraycopy(mSub, 0, mTmp, 0, 16);
            Matrix.translateM(mTmp, 0, 0.004f, 0.003f, -0.008f);
            cb.drawPart(eyeLensMesh, mTmp, 0, 1f, 1f, 1f, 0.10f, 0.15f, 1f, 1f, 1f, 0.72f);
        }

        // 雙臂與吐絲五指手
        drawArm(-1, armLPitch, armLYaw, armLRoll, elLPitch, tex, cb, handLWorld);
        drawArm(1, armRPitch, armRYaw, armRRoll, elRPitch, tex, cb, handRWorld);

        // 雙腿與經典高筒紅戰靴
        drawLeg(-1, legLPitch, legLYaw, legLRoll, kneeLPitch, tex, cb);
        drawLeg(1, legRPitch, legRYaw, legRRoll, kneeRPitch, tex, cb);
    }

    private void drawArm(int side, float p, float y, float r, float ep,
                         TextureFactory tex, DrawCallback cb, float[] outHandWorld) {
        System.arraycopy(mTorso, 0, mLimb, 0, 16);
        Matrix.translateM(mLimb, 0, side * 0.245f, 0.455f, 0);
        Matrix.rotateM(mLimb, 0, p, 1, 0, 0);
        Matrix.rotateM(mLimb, 0, y, 0, 1, 0);
        Matrix.rotateM(mLimb, 0, r, 0, 0, 1);

        // 三角肌紅肩甲
        System.arraycopy(mLimb, 0, mTmp, 0, 16);
        Matrix.scaleM(mTmp, 0, 1.02f, 1.08f, 0.96f);
        cb.drawPart(shoulderMesh, mTmp, tex.redWebTex, 1, 1, 1, 0.42f, 0.14f, 0, 0, 0, 0);

        // 外紅內藍上臂
        System.arraycopy(mLimb, 0, mTmp, 0, 16);
        Matrix.translateM(mTmp, 0, 0, -0.155f, 0);
        Matrix.rotateM(mTmp, 0, side > 0 ? -90f : 90f, 0, 1, 0);
        cb.drawPart(upperArmMesh, mTmp, tex.upperArmTex, 1, 1, 1, 0.34f, 0.24f, 0, 0, 0, 0);

        // 前臂（全紅手套）
        System.arraycopy(mLimb, 0, mSub, 0, 16);
        Matrix.translateM(mSub, 0, 0, -0.30f, 0);
        Matrix.rotateM(mSub, 0, ep, 1, 0, 0);

        System.arraycopy(mSub, 0, mTmp, 0, 16);
        Matrix.translateM(mTmp, 0, 0, -0.125f, 0);
        cb.drawPart(forearmMesh, mTmp, tex.redWebTex, 1, 1, 1, 0.42f, 0.14f, 0, 0, 0, 0);

        // 五指吐絲手掌
        System.arraycopy(mSub, 0, mHand, 0, 16);
        Matrix.translateM(mHand, 0, 0, -0.265f, 0);
        // 記錄精準世界座標手腕位置（供 3D 蛛絲連接）
        outHandWorld[0] = mHand[12];
        outHandWorld[1] = mHand[13];
        outHandWorld[2] = mHand[14];

        System.arraycopy(mHand, 0, mTmp, 0, 16);
        Matrix.translateM(mTmp, 0, 0, -0.025f, 0);
        cb.drawPart(palmMesh, mTmp, tex.redWebTex, 1, 1, 1, 0.42f, 0.14f, 0, 0, 0, 0);

        // 拇指、食指、小指伸展，中指與無名指彎向掌心
        drawFinger(mHand, -side * 0.042f, -0.030f, -0.012f, 0, side * 42f, fingerLongMesh, tex, cb);
        drawFinger(mHand, -side * 0.024f, -0.088f, -0.005f, 0, side * 8f, fingerLongMesh, tex, cb);
        drawFinger(mHand, -side * 0.006f, -0.064f, -0.026f, 72f, 0, fingerCurlMesh, tex, cb);
        drawFinger(mHand,  side * 0.012f, -0.062f, -0.026f, 72f, 0, fingerCurlMesh, tex, cb);
        drawFinger(mHand,  side * 0.028f, -0.084f, -0.005f, 0, -side * 12f, fingerLongMesh, tex, cb);
    }

    private void drawFinger(float[] handMat, float x, float y, float z, float rx, float rz,
                            Mesh m, TextureFactory tex, DrawCallback cb) {
        System.arraycopy(handMat, 0, mTmp, 0, 16);
        Matrix.translateM(mTmp, 0, x, y, z);
        if (rx != 0f) Matrix.rotateM(mTmp, 0, rx, 1, 0, 0);
        if (rz != 0f) Matrix.rotateM(mTmp, 0, rz, 0, 0, 1);
        cb.drawPart(m, mTmp, tex.redWebTex, 1, 1, 1, 0.42f, 0.14f, 0, 0, 0, 0);
    }

    private void drawLeg(int side, float p, float y, float r, float kp,
                         TextureFactory tex, DrawCallback cb) {
        System.arraycopy(mHips, 0, mLimb, 0, 16);
        Matrix.translateM(mLimb, 0, side * 0.112f, -0.04f, 0);
        Matrix.rotateM(mLimb, 0, p, 1, 0, 0);
        Matrix.rotateM(mLimb, 0, y, 0, 1, 0);
        Matrix.rotateM(mLimb, 0, r, 0, 0, 1);

        // 光澤深藍肌肉大腿
        System.arraycopy(mLimb, 0, mTmp, 0, 16);
        Matrix.translateM(mTmp, 0, 0, -0.21f, 0);
        Matrix.scaleM(mTmp, 0, 1.0f, 1.0f, 1.08f);
        cb.drawPart(thighMesh, mTmp, tex.blueSuitTex, 1, 1, 1, 0.26f, 0.38f, 0, 0, 0, 0);

        System.arraycopy(mLimb, 0, mTmp, 0, 16);
        Matrix.translateM(mTmp, 0, 0, -0.41f, -0.01f);
        cb.drawPart(kneeMesh, mTmp, tex.blueSuitTex, 1, 1, 1, 0.26f, 0.38f, 0, 0, 0, 0);

        // 高筒紅蛛網戰靴小腿與腳掌
        System.arraycopy(mLimb, 0, mSub, 0, 16);
        Matrix.translateM(mSub, 0, 0, -0.42f, 0);
        Matrix.rotateM(mSub, 0, kp, 1, 0, 0);

        System.arraycopy(mSub, 0, mTmp, 0, 16);
        Matrix.translateM(mTmp, 0, 0, -0.21f, 0);
        cb.drawPart(calfMesh, mTmp, tex.redWebTex, 1, 1, 1, 0.42f, 0.14f, 0, 0, 0, 0);

        System.arraycopy(mSub, 0, mTmp, 0, 16);
        Matrix.translateM(mTmp, 0, 0, -0.42f, -0.055f);
        Matrix.rotateM(mTmp, 0, 90f, 1, 0, 0);
        Matrix.scaleM(mTmp, 0, 1.1f, 1.0f, 0.78f);
        cb.drawPart(footMesh, mTmp, tex.redWebTex, 1, 1, 1, 0.42f, 0.14f, 0, 0, 0, 0);
    }
}
