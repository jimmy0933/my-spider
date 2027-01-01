package com.jimmy.spider.gl;

import android.content.Context;
import android.opengl.GLES30;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;

import com.jimmy.spider.game.CityWorld;
import com.jimmy.spider.game.SoundEngine;

import java.util.ArrayList;
import java.util.Random;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/**
 * 原生 OpenGL ES 3.0 電影寫實級 3D 渲染器：
 * - 內建 1024px 實景建築照片 + Sobel 法線貼圖 + 精準窗光貼圖（各向異性過濾）
 * - Cook-Torrance GGX PBR + 2048px PCF 軟陰影 + 高度 AO + 動態波光河面
 * - 電影級 HDR Bloom 泛光後處理管線 + ACES 色調映射 + 柔和暗角
 */
public final class CityRenderer implements GLSurfaceView.Renderer {
    public interface FrameCallback {
        void onFrameUpdated(int speedKmh, int altM, int ringsGot, int goal, int score, int combo,
                            boolean hasZip, float zipScreenX, float zipScreenY);
    }

    private static final int SHADOW_SIZE = 2048;

    private final Context appContext;
    private final CityWorld world;
    private final SoundEngine sound;
    public FrameCallback frameCallback;

    private ShaderProgram pbrProg, shadowProg, skyProg;
    private ShaderProgram bloomExtProg, blurProg, compProg;
    private final TextureFactory tex = new TextureFactory();
    private final SpiderManRig heroRig = new SpiderManRig();

    // 共用 3D 幾何模型
    private Mesh skyMesh, groundMesh, waterPlaneMesh;
    private Mesh unitBox, unitCyl, unitSphere, unitCone, ringMesh, webCylMesh, helipadMesh;
    private Mesh carBodyMesh, carCabinMesh, carLightMesh;
    private Mesh pedHeadMesh, pedTorsoMesh, pedLimbMesh;
    private Mesh treeTrunkMesh, treeLeafMesh;

    private static final class BuildingRender {
        CityWorld.Building b;
        Mesh mainMesh;
        Mesh podiumMesh;
        Mesh setbackMesh;
    }
    private final ArrayList<BuildingRender> bldRenders = new ArrayList<>();

    private static final class HorizonTower {
        float x, z, w, d, h;
        int style;
    }
    private final ArrayList<HorizonTower> horizonTowers = new ArrayList<>();

    private volatile boolean needRebuildCity = true;
    private volatile boolean needResetCam = true;

    // 陰影貼圖 FBO
    private int shadowFbo, shadowDepthTex;

    // HDR Bloom 後處理 FBO
    private boolean hdrReady = false;
    private int hdrFbo, hdrColorTex, hdrDepthRb;
    private int bloomFboA, bloomTexA, bloomFboB, bloomTexB;
    private int bloomW = 320, bloomH = 180;
    private int emptyVao;

    // 攝影機與矩陣
    private int viewW = 1280, viewH = 720;
    private float camX, camY = 30f, camZ = 25f;
    private float lookX, lookY = 18f, lookZ;
    private float curFov = 54f;
    private boolean camInit = false;

    private final float[] projM = new float[16];
    private final float[] viewM = new float[16];
    private final float[] vpM = new float[16];
    private final float[] invVpM = new float[16];
    private final float[] lightViewM = new float[16];
    private final float[] lightProjM = new float[16];
    private final float[] lightVpM = new float[16];
    private final float[] mvpM = new float[16];
    private final float[] modelM = new float[16];
    private final float[] tmpM = new float[16];

    // Uniform 位置快取
    private int uMVP, uModel, uLightVP, uAlbedoMap, uEmissiveMap, uShadowMap, uNormalMap;
    private int uBaseColor, uEmissiveColor, uRoughness, uMetalness, uEmissiveInt;
    private int uUseTex, uUseEmiMap, uUseNormMap, uReceiveShadow, uWaterMode, uTime, uLinearOut;
    private int uCamPos, uSunDir, uSunColor, uHemiSky, uHemiGnd, uRimColor, uFogColor, uFogNear, uFogFar, uExposure, uSkyZenith, uSkyHorizon;
    private int uShadowMVP;
    private int uSkyVP, uSkyZen, uSkyMid, uSkyHor, uSkySunDir, uSkySunCol, uSkyStar, uSkyTime, uSkyExp, uSkyLinear;
    private int uExtScene, uBlurTex, uBlurDir, uCompScene, uCompBloom, uCompStrength;

    // 三種寫實時段光影參數（晨光 / 夕陽 / 霓虹夜城）
    private static final float[][] SKY_Z = {{0.11f, 0.35f, 0.68f}, {0.10f, 0.16f, 0.34f}, {0.015f, 0.03f, 0.08f}};
    private static final float[][] SKY_M = {{0.38f, 0.64f, 0.88f}, {0.74f, 0.30f, 0.24f}, {0.045f, 0.09f, 0.20f}};
    private static final float[][] SKY_H = {{0.82f, 0.90f, 0.97f}, {1.00f, 0.64f, 0.33f}, {0.10f, 0.16f, 0.32f}};
    private static final float[][] FOG_C = {{0.74f, 0.84f, 0.93f}, {0.86f, 0.49f, 0.32f}, {0.06f, 0.10f, 0.20f}};
    private static final float[][] SUN_D = {{110f, 165f, 85f}, {-160f, 44f, -95f}, {90f, 130f, -80f}};
    private static final float[][] SUN_C = {{2.85f, 2.75f, 2.55f}, {3.50f, 1.92f, 0.94f}, {0.90f, 1.10f, 1.55f}};
    private static final float[][] HEMI_S = {{0.74f, 0.90f, 1.06f}, {0.95f, 0.58f, 0.42f}, {0.22f, 0.32f, 0.58f}};
    private static final float[][] HEMI_G = {{0.26f, 0.30f, 0.36f}, {0.22f, 0.16f, 0.24f}, {0.09f, 0.11f, 0.18f}};
    private static final float[][] RIM_C = {{0.62f, 0.82f, 1.0f}, {1.0f, 0.72f, 0.44f}, {0.25f, 0.72f, 1.0f}};
    private static final float[] EMI_INT = {0.08f, 0.72f, 1.65f};
    private static final float[] BLOOM_STR = {0.22f, 0.42f, 0.58f};
    private static final float[] FOG_NEAR = {155f, 115f, 95f};
    private static final float[] FOG_FAR = {700f, 640f, 590f};
    private static final float[] EXPOS = {1.06f, 1.08f, 1.24f};
    private static final float[] STARS = {0f, 0.22f, 1.0f};

    private long lastNs = 0L;
    private float accum = 0f;

    public CityRenderer(Context ctx, CityWorld world, SoundEngine sound) {
        this.appContext = ctx.getApplicationContext();
        this.world = world;
        this.sound = sound;
        buildHorizonSkyline();
    }

    private void buildHorizonSkyline() {
        horizonTowers.clear();
        Random r = new Random(90210);
        for (int i = 0; i < 72; i++) {
            double ang = (i / 72.0) * Math.PI * 2.0 + (r.nextDouble() - 0.5) * 0.04;
            float dist = 500f + r.nextFloat() * 140f;
            HorizonTower ht = new HorizonTower();
            ht.x = (float) Math.cos(ang) * dist;
            ht.z = (float) Math.sin(ang) * dist;
            ht.w = 24f + r.nextFloat() * 26f;
            ht.d = 24f + r.nextFloat() * 26f;
            ht.h = 42f + r.nextFloat() * 105f;
            ht.style = r.nextInt(6);
            horizonTowers.add(ht);
        }
    }

    public void requestRebuildCity() {
        needRebuildCity = true;
        needResetCam = true;
    }

    @Override
    public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        GLES30.glEnable(GLES30.GL_DEPTH_TEST);
        GLES30.glEnable(GLES30.GL_CULL_FACE);
        GLES30.glCullFace(GLES30.GL_BACK);

        pbrProg = new ShaderProgram(ShaderProgram.PBR_VERT, ShaderProgram.PBR_FRAG);
        shadowProg = new ShaderProgram(ShaderProgram.SHADOW_VERT, ShaderProgram.SHADOW_FRAG);
        skyProg = new ShaderProgram(ShaderProgram.SKY_VERT, ShaderProgram.SKY_FRAG);
        bloomExtProg = new ShaderProgram(ShaderProgram.POST_VERT, ShaderProgram.BLOOM_EXTRACT_FRAG);
        blurProg = new ShaderProgram(ShaderProgram.POST_VERT, ShaderProgram.BLUR_FRAG);
        compProg = new ShaderProgram(ShaderProgram.POST_VERT, ShaderProgram.COMPOSITE_FRAG);
        cacheUniforms();

        int[] vaos = new int[1];
        GLES30.glGenVertexArrays(1, vaos, 0);
        emptyVao = vaos[0];

        tex.createAll(appContext);
        heroRig.createMeshes();
        createSharedMeshes();
        createShadowFbo();
        rebuildCityMeshes();
        lastNs = System.nanoTime();
    }

    private void cacheUniforms() {
        uMVP = pbrProg.loc("uMVP");
        uModel = pbrProg.loc("uModel");
        uLightVP = pbrProg.loc("uLightVP");
        uAlbedoMap = pbrProg.loc("uAlbedoMap");
        uEmissiveMap = pbrProg.loc("uEmissiveMap");
        uShadowMap = pbrProg.loc("uShadowMap");
        uNormalMap = pbrProg.loc("uNormalMap");
        uBaseColor = pbrProg.loc("uBaseColor");
        uEmissiveColor = pbrProg.loc("uEmissiveColor");
        uRoughness = pbrProg.loc("uRoughness");
        uMetalness = pbrProg.loc("uMetalness");
        uEmissiveInt = pbrProg.loc("uEmissiveInt");
        uUseTex = pbrProg.loc("uUseTex");
        uUseEmiMap = pbrProg.loc("uUseEmiMap");
        uUseNormMap = pbrProg.loc("uUseNormMap");
        uReceiveShadow = pbrProg.loc("uReceiveShadow");
        uWaterMode = pbrProg.loc("uWaterMode");
        uTime = pbrProg.loc("uTime");
        uLinearOut = pbrProg.loc("uLinearOutput");
        uCamPos = pbrProg.loc("uCamPos");
        uSunDir = pbrProg.loc("uSunDir");
        uSunColor = pbrProg.loc("uSunColor");
        uHemiSky = pbrProg.loc("uHemiSky");
        uHemiGnd = pbrProg.loc("uHemiGnd");
        uRimColor = pbrProg.loc("uRimColor");
        uFogColor = pbrProg.loc("uFogColor");
        uFogNear = pbrProg.loc("uFogNear");
        uFogFar = pbrProg.loc("uFogFar");
        uExposure = pbrProg.loc("uExposure");
        uSkyZenith = pbrProg.loc("uSkyZenith");
        uSkyHorizon = pbrProg.loc("uSkyHorizon");

        uShadowMVP = shadowProg.loc("uLightMVP");

        uSkyVP = skyProg.loc("uVP");
        uSkyZen = skyProg.loc("uZenith");
        uSkyMid = skyProg.loc("uMid");
        uSkyHor = skyProg.loc("uHorizon");
        uSkySunDir = skyProg.loc("uSunDir");
        uSkySunCol = skyProg.loc("uSunCol");
        uSkyStar = skyProg.loc("uStarAlpha");
        uSkyTime = skyProg.loc("uTime");
        uSkyExp = skyProg.loc("uExposure");
        uSkyLinear = skyProg.loc("uLinearOutput");

        uExtScene = bloomExtProg.loc("uSceneTex");
        uBlurTex = blurProg.loc("uTex");
        uBlurDir = blurProg.loc("uDir");
        uCompScene = compProg.loc("uSceneTex");
        uCompBloom = compProg.loc("uBloomTex");
        uCompStrength = compProg.loc("uBloomStrength");
    }

    private void createSharedMeshes() {
        skyMesh = Mesh.sphere(1f, 28, 18);
        float gSize = (CityWorld.GRID_HALF * 2 + 2) * CityWorld.BLOCK;
        groundMesh = Mesh.plane(gSize, gSize, CityWorld.GRID_HALF * 2 + 2, CityWorld.GRID_HALF * 2 + 2);
        waterPlaneMesh = Mesh.plane(2800f, 2800f, 1f, 1f);

        unitBox = Mesh.box(1f, 1f, 1f);
        unitCyl = Mesh.cylinder(1f, 1f, 1f, 12);
        unitSphere = Mesh.sphere(1f, 12, 10);
        unitCone = Mesh.cylinder(0.01f, 1f, 1f, 12);
        ringMesh = Mesh.torus(4.2f, 0.28f, 32, 12);
        webCylMesh = Mesh.cylinder(0.052f, 0.036f, 1f, 8);
        helipadMesh = Mesh.plane(1f, 1f, 1f, 1f);

        carBodyMesh = Mesh.box(2.05f, 0.72f, 4.45f);
        carCabinMesh = Mesh.box(1.75f, 0.58f, 2.25f);
        carLightMesh = Mesh.box(0.42f, 0.20f, 0.14f);

        pedHeadMesh = Mesh.sphere(0.125f, 10, 8);
        pedTorsoMesh = Mesh.box(0.38f, 0.56f, 0.22f);
        pedLimbMesh = Mesh.capsule(0.068f, 0.48f, 8);

        treeTrunkMesh = Mesh.cylinder(0.18f, 0.28f, 3.0f, 8);
        treeLeafMesh = Mesh.sphere(1.45f, 12, 8);
    }

    private void createShadowFbo() {
        int[] fbos = new int[1];
        int[] texs = new int[1];
        GLES30.glGenFramebuffers(1, fbos, 0);
        GLES30.glGenTextures(1, texs, 0);
        shadowFbo = fbos[0];
        shadowDepthTex = texs[0];

        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, shadowDepthTex);
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_DEPTH_COMPONENT24,
            SHADOW_SIZE, SHADOW_SIZE, 0, GLES30.GL_DEPTH_COMPONENT, GLES30.GL_UNSIGNED_INT, null);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE);

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, shadowFbo);
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT, GLES30.GL_TEXTURE_2D, shadowDepthTex, 0);
        GLES30.glDrawBuffers(1, new int[]{GLES30.GL_NONE}, 0);
        GLES30.glReadBuffer(GLES30.GL_NONE);
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0);
    }

    /** 建立離屏 HDR + Bloom FBO（優先使用 RGBA16F，若部分行動 GPU 不支援則自動退回 RGBA8，保證 100% 相容） */
    private void recreatePostFbos(int w, int h) {
        if (hdrFbo != 0) {
            GLES30.glDeleteFramebuffers(3, new int[]{hdrFbo, bloomFboA, bloomFboB}, 0);
            GLES30.glDeleteTextures(3, new int[]{hdrColorTex, bloomTexA, bloomTexB}, 0);
            GLES30.glDeleteRenderbuffers(1, new int[]{hdrDepthRb}, 0);
        }
        hdrReady = false;
        bloomW = Math.max(64, w / 4);
        bloomH = Math.max(64, h / 4);

        int[] fbos = new int[3], texs = new int[3], rbs = new int[1];
        GLES30.glGenFramebuffers(3, fbos, 0);
        GLES30.glGenTextures(3, texs, 0);
        GLES30.glGenRenderbuffers(1, rbs, 0);
        hdrFbo = fbos[0]; bloomFboA = fbos[1]; bloomFboB = fbos[2];
        hdrColorTex = texs[0]; bloomTexA = texs[1]; bloomTexB = texs[2];
        hdrDepthRb = rbs[0];

        int[][] formats = {
            {GLES30.GL_RGBA16F, GLES30.GL_RGBA, GLES30.GL_HALF_FLOAT},
            {GLES30.GL_RGBA8, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE}
        };
        for (int[] fmt : formats) {
            setupColorTex(hdrColorTex, w, h, fmt[0], fmt[1], fmt[2]);
            GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, hdrDepthRb);
            GLES30.glRenderbufferStorage(GLES30.GL_RENDERBUFFER, GLES30.GL_DEPTH_COMPONENT24, w, h);
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, hdrFbo);
            GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, hdrColorTex, 0);
            GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT, GLES30.GL_RENDERBUFFER, hdrDepthRb);
            int st0 = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER);

            setupColorTex(bloomTexA, bloomW, bloomH, fmt[0], fmt[1], fmt[2]);
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, bloomFboA);
            GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, bloomTexA, 0);
            int st1 = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER);

            setupColorTex(bloomTexB, bloomW, bloomH, fmt[0], fmt[1], fmt[2]);
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, bloomFboB);
            GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, bloomTexB, 0);
            int st2 = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER);

            if (st0 == GLES30.GL_FRAMEBUFFER_COMPLETE && st1 == GLES30.GL_FRAMEBUFFER_COMPLETE && st2 == GLES30.GL_FRAMEBUFFER_COMPLETE) {
                hdrReady = true;
                break;
            }
        }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0);
    }

    private static void setupColorTex(int id, int w, int h, int internalFmt, int fmt, int type) {
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, id);
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, internalFmt, w, h, 0, fmt, type, null);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE);
    }

    private void rebuildCityMeshes() {
        for (BuildingRender br : bldRenders) {
            if (br.mainMesh != null) br.mainMesh.destroy();
            if (br.podiumMesh != null) br.podiumMesh.destroy();
            if (br.setbackMesh != null) br.setbackMesh.destroy();
        }
        bldRenders.clear();
        synchronized (world) {
            for (CityWorld.Building b : world.buildings) {
                BuildingRender br = new BuildingRender();
                br.b = b;
                br.mainMesh = Mesh.box(b.w, b.h, b.d, 20f, 24f);
                br.podiumMesh = Mesh.box(b.w + 0.6f, 6.2f, b.d + 0.6f, 14f, 6.2f);
                if (b.hasSetback) br.setbackMesh = Mesh.box(b.sbW, b.sbH, b.sbD, 20f, 24f);
                bldRenders.add(br);
            }
        }
        needRebuildCity = false;
    }

    @Override
    public void onSurfaceChanged(GL10 gl, int width, int height) {
        viewW = Math.max(1, width);
        viewH = Math.max(1, height);
        GLES30.glViewport(0, 0, viewW, viewH);
        recreatePostFbos(viewW, viewH);
    }

    @Override
    public void onDrawFrame(GL10 gl) {
        long now = System.nanoTime();
        float dt = Math.min(0.08f, (now - lastNs) / 1e9f);
        lastNs = now;

        if (needRebuildCity) rebuildCityMeshes();
        if (needResetCam) { camInit = false; needResetCam = false; }

        synchronized (world) {
            accum += dt;
            while (accum >= CityWorld.DT) {
                accum -= CityWorld.DT;
                if (world.mode == CityWorld.MODE_PLAY) world.stepPhysics();
                else if (world.mode != CityWorld.MODE_PAUSE) world.stepAmbient();
            }
            float spd = (float) Math.sqrt(world.vx * world.vx + world.vy * world.vy + world.vz * world.vz);
            sound.setWindSpeed(spd, world.mode == CityWorld.MODE_PLAY);

            boolean isTitle = (world.mode == CityWorld.MODE_TITLE);
            heroRig.updatePose(world, dt, isTitle);
            updateCamera(isTitle, spd);
            renderShadowPass();
            renderMainPass();
            if (hdrReady) renderPostBloom();

            if (frameCallback != null) {
                float[] zScr = null;
                if (world.hasZipTarget && world.mode == CityWorld.MODE_PLAY) {
                    zScr = projectToScreen(world.ztX, world.ztY, world.ztZ);
                }
                frameCallback.onFrameUpdated(
                    Math.round(spd * 3.6f),
                    Math.max(0, Math.round(world.py)),
                    world.ringsGot, world.goal, world.score, world.combo,
                    zScr != null, zScr != null ? zScr[0] : 0f, zScr != null ? zScr[1] : 0f
                );
            }
        }
    }

    private void updateCamera(boolean isTitle, float spd) {
        float desX, desY, desZ, lx, ly, lz, desFov;
        if (isTitle) {
            float a = (float) Math.sin(world.time * 0.45f) * 0.40f - 0.30f;
            desX = world.px + (float) Math.sin(a) * 4.1f;
            desY = world.py + 1.52f + (float) Math.sin(world.time * 0.6f) * 0.14f;
            desZ = world.pz - (float) Math.cos(a) * 4.1f;
            lx = world.px + 0.55f;
            ly = world.py + 0.72f;
            lz = world.pz;
            desFov = 46f;
        } else {
            float dist = 7.6f + CityWorld.clamp(spd * 0.13f, 0f, 4.8f);
            desFov = 55f + CityWorld.clamp((spd - 14f) * 0.52f, 0f, 15f);
            float cp = (float) Math.cos(world.camPitch), sp = (float) Math.sin(world.camPitch);
            desX = world.px + (float) Math.sin(world.camYaw) * cp * dist;
            desY = Math.max(1.2f, world.py + Math.max(1.1f, sp * dist + 2.2f));
            desZ = world.pz + (float) Math.cos(world.camYaw) * cp * dist;
            lx = world.px - (float) Math.sin(world.camYaw) * 4.5f;
            ly = world.py + 1.65f;
            lz = world.pz - (float) Math.cos(world.camYaw) * 4.5f;
        }
        if (!camInit) {
            camX = desX; camY = desY; camZ = desZ;
            lookX = lx; lookY = ly; lookZ = lz;
            curFov = desFov;
            camInit = true;
        } else {
            camX = CityWorld.lerp(camX, desX, 0.16f);
            camY = CityWorld.lerp(camY, desY, 0.16f);
            camZ = CityWorld.lerp(camZ, desZ, 0.16f);
            lookX = CityWorld.lerp(lookX, lx, 0.22f);
            lookY = CityWorld.lerp(lookY, ly, 0.22f);
            lookZ = CityWorld.lerp(lookZ, lz, 0.22f);
            curFov = CityWorld.lerp(curFov, desFov, 0.08f);
        }
        if (world.shake > 0.02f) {
            camX += ((float) Math.random() - 0.5f) * world.shake * 0.38f;
            camY += ((float) Math.random() - 0.5f) * world.shake * 0.38f;
        }

        Matrix.perspectiveM(projM, 0, curFov, (float) viewW / viewH, 0.3f, 1100f);
        Matrix.setLookAtM(viewM, 0, camX, camY, camZ, lookX, lookY, lookZ, 0f, 1f, 0f);
        Matrix.multiplyMM(vpM, 0, projM, 0, viewM, 0);
        Matrix.invertM(invVpM, 0, vpM, 0);
    }

    /* ==================== Pass 1: 陰影貼圖 ==================== */
    private void renderShadowPass() {
        int lv = world.level;
        float[] sd = SUN_D[lv];
        Matrix.orthoM(lightProjM, 0, -95f, 95f, -95f, 95f, 10f, 430f);
        Matrix.setLookAtM(lightViewM, 0,
            world.px + sd[0], world.py + sd[1], world.pz + sd[2],
            world.px, world.py, world.pz,
            0f, 1f, 0f);
        Matrix.multiplyMM(lightVpM, 0, lightProjM, 0, lightViewM, 0);

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, shadowFbo);
        GLES30.glViewport(0, 0, SHADOW_SIZE, SHADOW_SIZE);
        GLES30.glClear(GLES30.GL_DEPTH_BUFFER_BIT);
        GLES30.glCullFace(GLES30.GL_FRONT);

        shadowProg.use();
        for (BuildingRender br : bldRenders) {
            CityWorld.Building b = br.b;
            if (Math.abs(b.x - world.px) > 135f || Math.abs(b.z - world.pz) > 135f) continue;
            Matrix.setIdentityM(modelM, 0);
            Matrix.translateM(modelM, 0, b.x, b.h * 0.5f, b.z);
            drawShadow(br.mainMesh, modelM);
            if (b.hasSetback) {
                Matrix.setIdentityM(modelM, 0);
                Matrix.translateM(modelM, 0, b.x, b.h + b.sbH * 0.5f, b.z);
                drawShadow(br.setbackMesh, modelM);
            }
        }
        heroRig.render(world, tex, (mesh, mat, t, r, g, b, rg, mt, er, eg, eb, ei) -> drawShadow(mesh, mat));

        GLES30.glCullFace(GLES30.GL_BACK);
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0);
    }

    private void drawShadow(Mesh mesh, float[] m) {
        Matrix.multiplyMM(mvpM, 0, lightVpM, 0, m, 0);
        GLES30.glUniformMatrix4fv(uShadowMVP, 1, false, mvpM, 0);
        mesh.draw();
    }

    /* ==================== Pass 2: 主寫實 PBR 場景 ==================== */
    private void renderMainPass() {
        int lv = world.level;
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, hdrReady ? hdrFbo : 0);
        GLES30.glViewport(0, 0, viewW, viewH);
        GLES30.glClearColor(FOG_C[lv][0], FOG_C[lv][1], FOG_C[lv][2], 1f);
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT | GLES30.GL_DEPTH_BUFFER_BIT);

        pbrProg.use();
        GLES30.glUniformMatrix4fv(uLightVP, 1, false, lightVpM, 0);
        GLES30.glUniform3f(uCamPos, camX, camY, camZ);
        float[] sd = SUN_D[lv];
        float sLen = (float) Math.sqrt(sd[0] * sd[0] + sd[1] * sd[1] + sd[2] * sd[2]);
        GLES30.glUniform3f(uSunDir, sd[0] / sLen, sd[1] / sLen, sd[2] / sLen);
        GLES30.glUniform3fv(uSunColor, 1, SUN_C[lv], 0);
        GLES30.glUniform3fv(uHemiSky, 1, HEMI_S[lv], 0);
        GLES30.glUniform3fv(uHemiGnd, 1, HEMI_G[lv], 0);
        GLES30.glUniform3fv(uRimColor, 1, RIM_C[lv], 0);
        GLES30.glUniform3fv(uFogColor, 1, FOG_C[lv], 0);
        GLES30.glUniform1f(uFogNear, FOG_NEAR[lv]);
        GLES30.glUniform1f(uFogFar, FOG_FAR[lv]);
        GLES30.glUniform1f(uExposure, EXPOS[lv]);
        GLES30.glUniform3fv(uSkyZenith, 1, SKY_Z[lv], 0);
        GLES30.glUniform3fv(uSkyHorizon, 1, SKY_H[lv], 0);
        GLES30.glUniform1f(uWaterMode, 0f);
        GLES30.glUniform1f(uTime, world.time);
        GLES30.glUniform1f(uLinearOut, hdrReady ? 1f : 0f);

        GLES30.glActiveTexture(GLES30.GL_TEXTURE2);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, shadowDepthTex);
        GLES30.glUniform1i(uShadowMap, 2);
        GLES30.glUniform1i(uAlbedoMap, 0);
        GLES30.glUniform1i(uEmissiveMap, 1);
        GLES30.glUniform1i(uNormalMap, 3);

        // 1. 1024px 寫實柏油路面（含法線貼圖與濕面反光）+ 海岸堤防 + 波光河面
        Matrix.setIdentityM(modelM, 0);
        drawPbr(groundMesh, modelM, tex.roadTex, 0, tex.roadNormal, 1, 1, 1, 0.62f, 0.14f, 0, 0, 0, 0, true);

        float gSize = (CityWorld.GRID_HALF * 2 + 2) * CityWorld.BLOCK;
        drawBox(0, -1.6f, 0, gSize + 6f, 3.0f, gSize + 6f, 0.34f, 0.37f, 0.42f, 0.85f, 0.08f);

        GLES30.glUniform1f(uWaterMode, 1f);
        Matrix.setIdentityM(modelM, 0);
        Matrix.translateM(modelM, 0, 0, -2.6f, 0);
        float wr = lv == 2 ? 0.04f : (lv == 1 ? 0.14f : 0.08f);
        float wg = lv == 2 ? 0.08f : (lv == 1 ? 0.16f : 0.24f);
        float wb = lv == 2 ? 0.18f : (lv == 1 ? 0.24f : 0.38f);
        drawPbr(waterPlaneMesh, modelM, 0, 0, 0, wr, wg, wb, 0.07f, 0.88f, 0, 0, 0, 0, false);
        GLES30.glUniform1f(uWaterMode, 0f);

        // 2. 隔岸 360° 摩天樓天際線 + 跨河大吊橋
        float emiInt = EMI_INT[lv];
        renderHorizonAndBridge(lv, emiInt);

        // 3. 中央都會噴泉廣場
        renderCentralPlaza(lv);

        // 4. 實景照片 + 法線貼圖 + 精準窗光摩天大樓群
        boolean blink = Math.sin(world.time * 4.5f) > 0.0;
        float[][] crownCols = {{0.22f, 0.78f, 1.0f}, {1.0f, 0.72f, 0.28f}, {0.95f, 0.32f, 0.45f}};

        for (BuildingRender br : bldRenders) {
            CityWorld.Building b = br.b;
            float rough = b.style <= 2 ? 0.16f : 0.78f;
            float metal = b.style <= 2 ? 0.78f : 0.08f;

            Matrix.setIdentityM(modelM, 0);
            Matrix.translateM(modelM, 0, b.x, b.h * 0.5f, b.z);
            drawPbr(br.mainMesh, modelM, tex.bldAlbedo[b.style], tex.bldEmissive[b.style], tex.bldNormal[b.style],
                1, 1, 1, rough, metal, 0, 0, 0, emiInt, true);

            float topY = b.h, topW = b.w, topD = b.d;
            if (b.hasSetback) {
                Matrix.setIdentityM(modelM, 0);
                Matrix.translateM(modelM, 0, b.x, b.h + b.sbH * 0.5f, b.z);
                drawPbr(br.setbackMesh, modelM, tex.bldAlbedo[b.style], tex.bldEmissive[b.style], tex.bldNormal[b.style],
                    1, 1, 1, rough, metal, 0, 0, 0, emiInt, true);
                topY = b.topH; topW = b.sbW; topD = b.sbD;
            }

            if (Math.abs(b.x - camX) < 250f && Math.abs(b.z - camZ) < 250f) {
                // 一樓商場落地玻璃大廳
                Matrix.setIdentityM(modelM, 0);
                Matrix.translateM(modelM, 0, b.x, 3.1f, b.z);
                drawPbr(br.podiumMesh, modelM, tex.storefrontTex, tex.storefrontEmi, 0,
                    1, 1, 1, 0.32f, 0.30f, 0, 0, 0, 0.35f + emiInt * 0.85f, true);

                // 寫實瀝青礫石屋頂（含法線貼圖）+ 屋頂線腳與女兒牆
                Matrix.setIdentityM(modelM, 0);
                Matrix.translateM(modelM, 0, b.x, b.h + 0.06f, b.z);
                Matrix.scaleM(modelM, 0, b.w - 0.4f, 0.12f, b.d - 0.4f);
                drawPbr(unitBox, modelM, tex.roofTex, 0, tex.roofNormal, 1, 1, 1, 0.88f, 0.05f, 0, 0, 0, 0, true);

                drawBox(b.x, b.h + 0.08f, b.z, b.w + 0.9f, 0.55f, b.d + 0.9f, 0.38f, 0.42f, 0.48f, 0.72f, 0.18f);
                drawBox(b.x, b.h + 0.7f, b.z + b.d * 0.5f - 0.35f, b.w + 0.2f, 1.2f, 0.7f, 0.34f, 0.38f, 0.43f, 0.8f, 0.12f);
                drawBox(b.x, b.h + 0.7f, b.z - b.d * 0.5f + 0.35f, b.w + 0.2f, 1.2f, 0.7f, 0.34f, 0.38f, 0.43f, 0.8f, 0.12f);

                if (b.style <= 2 && topY > 64f) {
                    float[] cc = crownCols[b.id % 3];
                    float cGlow = 0.25f + emiInt * 1.25f;
                    Matrix.setIdentityM(modelM, 0);
                    Matrix.translateM(modelM, 0, b.x, topY + 0.25f, b.z);
                    Matrix.scaleM(modelM, 0, topW + 0.45f, 0.48f, topD + 0.45f);
                    drawPbr(unitBox, modelM, 0, 0, 0, cc[0], cc[1], cc[2], 0.2f, 0.3f, cc[0], cc[1], cc[2], cGlow, false);
                }

                if (b.helipad) {
                    Matrix.setIdentityM(modelM, 0);
                    Matrix.translateM(modelM, 0, b.x, topY + 0.16f, b.z);
                    float ps = Math.min(topW, topD) * 0.65f;
                    Matrix.scaleM(modelM, 0, ps, 1f, ps);
                    drawPbr(helipadMesh, modelM, tex.helipadTex, 0, 0, 1, 1, 1, 0.85f, 0.05f, 0, 0, 0, 0, true);
                } else {
                    drawBox(b.x + topW * 0.16f, topY + 1.6f, b.z - topD * 0.14f, topW * 0.30f, 3.2f, topD * 0.26f,
                        0.36f, 0.39f, 0.44f, 0.75f, 0.22f);
                    drawBox(b.x - topW * 0.18f, topY + 0.9f, b.z - topD * 0.22f, 2.8f, 1.8f, 2.2f,
                        0.46f, 0.50f, 0.55f, 0.62f, 0.45f);
                }

                if (b.waterTower) {
                    float wx = b.x - topW * 0.22f, wz = b.z + topD * 0.20f;
                    Matrix.setIdentityM(modelM, 0);
                    Matrix.translateM(modelM, 0, wx, topY + 4.4f, wz);
                    Matrix.scaleM(modelM, 0, 2.1f, 4.0f, 2.1f);
                    drawPbr(unitCyl, modelM, 0, 0, 0, 0.44f, 0.32f, 0.22f, 0.88f, 0.05f, 0, 0, 0, 0, true);
                    Matrix.setIdentityM(modelM, 0);
                    Matrix.translateM(modelM, 0, wx, topY + 7.2f, wz);
                    Matrix.scaleM(modelM, 0, 2.4f, 1.8f, 2.4f);
                    drawPbr(unitCone, modelM, 0, 0, 0, 0.34f, 0.37f, 0.42f, 0.8f, 0.15f, 0, 0, 0, 0, true);
                    drawBox(wx, topY + 1.2f, wz, 2.6f, 2.4f, 0.28f, 0.32f, 0.36f, 0.40f, 0.4f, 0.7f);
                }

                if (b.billboard) {
                    float by = Math.min(b.h * 0.55f, 34f);
                    float bw = b.w * 0.62f, bh = 6.2f;
                    drawBox(b.x, by, b.z + b.d * 0.5f + 0.2f, bw + 0.7f, bh + 0.7f, 0.35f, 0.16f, 0.18f, 0.22f, 0.4f, 0.8f);
                    Matrix.setIdentityM(modelM, 0);
                    Matrix.translateM(modelM, 0, b.x, by, b.z + b.d * 0.5f + 0.45f);
                    Matrix.scaleM(modelM, 0, bw, bh, 0.18f);
                    int bTex = tex.billboardTex[b.billboardColor % 4];
                    drawPbr(unitBox, modelM, bTex, bTex, 0, 1, 1, 1, 0.2f, 0.1f, 0, 0, 0, 0.75f + emiInt * 0.85f, false);
                }
            }

            if (b.spire > 0f) {
                Matrix.setIdentityM(modelM, 0);
                Matrix.translateM(modelM, 0, b.x, topY + b.spire * 0.5f, b.z);
                Matrix.scaleM(modelM, 0, 0.48f, b.spire, 0.48f);
                drawPbr(unitCyl, modelM, 0, 0, 0, 0.64f, 0.70f, 0.78f, 0.28f, 0.88f, 0, 0, 0, 0, false);
                if (blink) {
                    Matrix.setIdentityM(modelM, 0);
                    Matrix.translateM(modelM, 0, b.x, topY + b.spire + 0.35f, b.z);
                    Matrix.scaleM(modelM, 0, 0.68f, 0.68f, 0.68f);
                    drawPbr(unitSphere, modelM, 0, 0, 0, 1, 0.15f, 0.15f, 0.2f, 0, 1, 0.1f, 0.1f, 2.8f, false);
                }
            }
        }

        renderStreetProps(lv);
        renderHelicopters(blink);
        renderCars(lv);
        renderPedestrians();

        for (CityWorld.HoloRing r : world.rings) {
            if (r.collected) continue;
            Matrix.setIdentityM(modelM, 0);
            Matrix.translateM(modelM, 0, r.x, r.y + (float) Math.sin(world.time * 2.4f + r.pulse) * 0.65f, r.z);
            Matrix.rotateM(modelM, 0, (float) Math.toDegrees(r.rotY), 0, 1, 0);
            Matrix.rotateM(modelM, 0, world.time * 45f, 0, 0, 1);
            drawPbr(ringMesh, modelM, 0, 0, 0, 0.22f, 0.74f, 0.98f, 0.2f, 0.8f, 0.06f, 0.65f, 0.92f, 1.8f, false);
        }

        heroRig.render(world, tex, (mesh, mat, tId, r, g, b, rg, mt, er, eg, eb, ei) ->
            drawPbr(mesh, mat, tId, 0, 0, r, g, b, rg, mt, er, eg, eb, ei, true));
        renderWebLines();

        for (CityWorld.Particle p : world.particles) {
            float k = CityWorld.clamp(p.life / p.maxLife, 0f, 1f);
            Matrix.setIdentityM(modelM, 0);
            Matrix.translateM(modelM, 0, p.x, p.y, p.z);
            Matrix.scaleM(modelM, 0, p.size * k, p.size * k, p.size * k);
            drawPbr(unitSphere, modelM, 0, 0, 0, p.r, p.g, p.b, 0.2f, 0, p.r, p.g, p.b, 1.6f, false);
        }

        renderSkyDome(lv, sd, sLen);
    }

    /* ==================== Pass 3: 電影級 HDR Bloom 泛光後處理 ==================== */
    private void renderPostBloom() {
        GLES30.glDisable(GLES30.GL_DEPTH_TEST);
        GLES30.glDisable(GLES30.GL_CULL_FACE);
        GLES30.glBindVertexArray(emptyVao);

        // 3a. 擷取高光區域至 1/4 解析度緩衝
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, bloomFboA);
        GLES30.glViewport(0, 0, bloomW, bloomH);
        bloomExtProg.use();
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, hdrColorTex);
        GLES30.glUniform1i(uExtScene, 0);
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3);

        // 3b. 水平 + 垂直高斯模糊（兩輪柔和光暈）
        blurProg.use();
        GLES30.glUniform1i(uBlurTex, 0);
        for (int pass = 0; pass < 2; pass++) {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, bloomFboB);
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, bloomTexA);
            GLES30.glUniform2f(uBlurDir, 1f / bloomW, 0f);
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3);

            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, bloomFboA);
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, bloomTexB);
            GLES30.glUniform2f(uBlurDir, 0f, 1f / bloomH);
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3);
        }

        // 3c. 最終合成至螢幕（HDR + Bloom + ACES 電影色調映射 + 柔和暗角）
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0);
        GLES30.glViewport(0, 0, viewW, viewH);
        compProg.use();
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, hdrColorTex);
        GLES30.glUniform1i(uCompScene, 0);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, bloomTexA);
        GLES30.glUniform1i(uCompBloom, 1);
        GLES30.glUniform1f(uCompStrength, BLOOM_STR[world.level]);
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3);

        GLES30.glBindVertexArray(0);
        GLES30.glEnable(GLES30.GL_CULL_FACE);
        GLES30.glEnable(GLES30.GL_DEPTH_TEST);
    }

    private void renderHorizonAndBridge(int lv, float emiInt) {
        for (HorizonTower ht : horizonTowers) {
            Matrix.setIdentityM(modelM, 0);
            Matrix.translateM(modelM, 0, ht.x, ht.h * 0.5f - 2.6f, ht.z);
            Matrix.scaleM(modelM, 0, ht.w, ht.h, ht.d);
            drawPbr(unitBox, modelM, tex.bldAlbedo[ht.style], tex.bldEmissive[ht.style], 0,
                0.85f, 0.88f, 0.94f, 0.45f, 0.45f, 0, 0, 0, emiInt * 0.85f, false);
        }

        float bz = -435f, deckY = 26f;
        drawBox(0, deckY, bz, 560f, 3.6f, 16f, 0.26f, 0.29f, 0.34f, 0.65f, 0.55f);
        float deckGlow = lv == 0 ? 0.15f : (lv == 1 ? 1.0f : 1.9f);
        Matrix.setIdentityM(modelM, 0);
        Matrix.translateM(modelM, 0, 0, deckY + 2.2f, bz + 7.5f);
        Matrix.scaleM(modelM, 0, 540f, 0.8f, 0.6f);
        drawPbr(unitBox, modelM, 0, 0, 0, 1f, 0.86f, 0.55f, 0.2f, 0, 1f, 0.82f, 0.48f, deckGlow, false);

        for (float tx : new float[]{-125f, 125f}) {
            drawBox(tx, 46f, bz - 6.5f, 10f, 96f, 6f, 0.52f, 0.50f, 0.47f, 0.82f, 0.08f);
            drawBox(tx, 46f, bz + 6.5f, 10f, 96f, 6f, 0.52f, 0.50f, 0.47f, 0.82f, 0.08f);
            drawBox(tx, 86f, bz, 11f, 9f, 19f, 0.56f, 0.54f, 0.50f, 0.80f, 0.08f);
            drawBox(tx, 54f, bz, 10f, 6f, 18f, 0.52f, 0.50f, 0.47f, 0.82f, 0.08f);
            drawBridgeCable(tx, 90f, bz + 6.5f, tx * 2.15f, deckY + 2f, bz + 6.5f);
            drawBridgeCable(tx, 90f, bz - 6.5f, tx * 2.15f, deckY + 2f, bz - 6.5f);
        }
        drawBridgeCable(-125f, 90f, bz + 6.5f, 0f, deckY + 6f, bz + 6.5f);
        drawBridgeCable(125f, 90f, bz + 6.5f, 0f, deckY + 6f, bz + 6.5f);
    }

    private void drawBridgeCable(float ax, float ay, float az, float bx, float by, float bz) {
        float dx = bx - ax, dy = by - ay, dz = bz - az;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        float mx = (ax + bx) * 0.5f, my = (ay + by) * 0.5f, mz = (az + bz) * 0.5f;
        float angZ = (float) Math.toDegrees(Math.atan2(dy, dx));
        Matrix.setIdentityM(modelM, 0);
        Matrix.translateM(modelM, 0, mx, my, mz);
        Matrix.rotateM(modelM, 0, angZ, 0, 0, 1);
        Matrix.scaleM(modelM, 0, len, 1.15f, 1.15f);
        drawPbr(unitBox, modelM, 0, 0, 0, 0.62f, 0.66f, 0.72f, 0.35f, 0.75f, 0, 0, 0, 0, false);
    }

    private void renderCentralPlaza(int lv) {
        if (Math.abs(camX) > 190f || Math.abs(camZ) > 190f) return;
        for (float sx : new float[]{-12f, 12f}) {
            for (float sz : new float[]{-12f, 12f}) {
                drawBox(sx, 0.16f, sz, 11.5f, 0.32f, 11.5f, 0.20f, 0.42f, 0.19f, 0.90f, 0.02f);
            }
        }
        Matrix.setIdentityM(modelM, 0);
        Matrix.translateM(modelM, 0, 0, 0.45f, 0);
        Matrix.scaleM(modelM, 0, 6.2f, 0.9f, 6.2f);
        drawPbr(unitCyl, modelM, 0, 0, 0, 0.58f, 0.60f, 0.64f, 0.78f, 0.1f, 0, 0, 0, 0, true);

        GLES30.glUniform1f(uWaterMode, 1f);
        Matrix.setIdentityM(modelM, 0);
        Matrix.translateM(modelM, 0, 0, 0.78f, 0);
        Matrix.scaleM(modelM, 0, 5.4f, 0.15f, 5.4f);
        drawPbr(unitCyl, modelM, 0, 0, 0, 0.14f, 0.46f, 0.68f, 0.06f, 0.85f, 0.08f, 0.35f, 0.55f, lv == 2 ? 0.55f : 0.1f, false);
        GLES30.glUniform1f(uWaterMode, 0f);

        float jetH = 2.8f + (float) Math.sin(world.time * 5.2f) * 0.45f;
        Matrix.setIdentityM(modelM, 0);
        Matrix.translateM(modelM, 0, 0, 0.9f + jetH * 0.5f, 0);
        Matrix.scaleM(modelM, 0, 0.42f, jetH, 0.42f);
        drawPbr(unitCyl, modelM, 0, 0, 0, 0.82f, 0.94f, 1.0f, 0.15f, 0.2f, 0.55f, 0.82f, 1.0f, 0.55f, false);
    }

    private void renderStreetProps(int lv) {
        float lampGlow = lv == 0 ? 0.2f : (lv == 1 ? 1.4f : 2.6f);
        boolean greenPhase = ((int) (world.time * 0.25f) % 2) == 0;

        for (int gx = -3; gx <= 3; gx++) {
            for (int gz = -3; gz <= 3; gz++) {
                float lx = gx * CityWorld.BLOCK + 21.5f, lz = gz * CityWorld.BLOCK + 21.5f;
                if (Math.abs(lx - camX) > 145f || Math.abs(lz - camZ) > 145f) continue;

                Matrix.setIdentityM(modelM, 0);
                Matrix.translateM(modelM, 0, lx, 3.8f, lz);
                Matrix.scaleM(modelM, 0, 0.15f, 7.6f, 0.15f);
                drawPbr(unitCyl, modelM, 0, 0, 0, 0.36f, 0.40f, 0.46f, 0.35f, 0.8f, 0, 0, 0, 0, false);

                drawBox(lx + 0.8f, 7.4f, lz, 1.7f, 0.14f, 0.14f, 0.36f, 0.40f, 0.46f, 0.35f, 0.8f);
                Matrix.setIdentityM(modelM, 0);
                Matrix.translateM(modelM, 0, lx + 1.55f, 7.25f, lz);
                Matrix.scaleM(modelM, 0, 0.38f, 0.22f, 0.38f);
                drawPbr(unitSphere, modelM, 0, 0, 0, 1f, 0.88f, 0.62f, 0.2f, 0, 1f, 0.82f, 0.48f, lampGlow, false);

                drawBox(lx, 5.6f, lz + 0.32f, 0.45f, 1.15f, 0.38f, 0.12f, 0.13f, 0.15f, 0.5f, 0.3f);
                Matrix.setIdentityM(modelM, 0);
                Matrix.translateM(modelM, 0, lx, greenPhase ? 5.32f : 5.88f, lz + 0.54f);
                Matrix.scaleM(modelM, 0, 0.14f, 0.14f, 0.08f);
                if (greenPhase) drawPbr(unitSphere, modelM, 0, 0, 0, 0.15f, 1f, 0.45f, 0.2f, 0, 0.1f, 1f, 0.4f, 2.4f, false);
                else drawPbr(unitSphere, modelM, 0, 0, 0, 1f, 0.18f, 0.15f, 0.2f, 0, 1f, 0.12f, 0.1f, 2.4f, false);
            }
        }

        for (CityWorld.TreeProp t : world.trees) {
            if (Math.abs(t.x - camX) > 165f || Math.abs(t.z - camZ) > 165f) continue;
            float s = t.scale;
            Matrix.setIdentityM(modelM, 0);
            Matrix.translateM(modelM, 0, t.x, 1.5f * s, t.z);
            Matrix.scaleM(modelM, 0, s, s, s);
            drawPbr(treeTrunkMesh, modelM, 0, 0, 0, 0.32f, 0.22f, 0.15f, 0.92f, 0.02f, 0, 0, 0, 0, true);

            float[][] leaves = {
                {0f, 3.8f, 0f, 1.05f, 0.18f, 0.40f, 0.17f},
                {0.85f, 3.2f, 0.55f, 0.78f, 0.14f, 0.33f, 0.14f},
                {-0.75f, 3.3f, -0.50f, 0.82f, 0.22f, 0.46f, 0.19f}
            };
            for (float[] lf : leaves) {
                Matrix.setIdentityM(modelM, 0);
                Matrix.translateM(modelM, 0, t.x + lf[0] * s, lf[1] * s, t.z + lf[2] * s);
                Matrix.scaleM(modelM, 0, lf[3] * s, lf[3] * 0.88f * s, lf[3] * s);
                drawPbr(treeLeafMesh, modelM, 0, 0, 0, lf[4], lf[5], lf[6], 0.86f, 0.02f, 0, 0, 0, 0, true);
            }
        }
    }

    private void renderHelicopters(boolean blink) {
        for (int i = 0; i < 2; i++) {
            float ang = world.time * (i == 0 ? 0.11f : -0.09f) + i * 3.14f;
            float rad = i == 0 ? 155f : 230f;
            float hx = (float) Math.cos(ang) * rad;
            float hz = (float) Math.sin(ang) * rad;
            float hy = i == 0 ? 118f : 142f;
            float yawDeg = (float) Math.toDegrees(-ang + (i == 0 ? 0f : (float) Math.PI));

            Matrix.setIdentityM(modelM, 0);
            Matrix.translateM(modelM, 0, hx, hy, hz);
            Matrix.rotateM(modelM, 0, yawDeg, 0, 1, 0);
            System.arraycopy(modelM, 0, tmpM, 0, 16);
            Matrix.scaleM(tmpM, 0, 2.2f, 1.8f, 4.8f);
            drawPbr(unitBox, tmpM, 0, 0, 0, 0.18f, 0.22f, 0.28f, 0.3f, 0.65f, 0, 0, 0, 0, false);
            System.arraycopy(modelM, 0, tmpM, 0, 16);
            Matrix.translateM(tmpM, 0, 0, 0.2f, -4.5f);
            Matrix.scaleM(tmpM, 0, 0.55f, 0.55f, 5.2f);
            drawPbr(unitBox, tmpM, 0, 0, 0, 0.22f, 0.26f, 0.32f, 0.35f, 0.6f, 0, 0, 0, 0, false);
            System.arraycopy(modelM, 0, tmpM, 0, 16);
            Matrix.translateM(tmpM, 0, 0, 1.35f, 0);
            Matrix.rotateM(tmpM, 0, world.time * 900f, 0, 1, 0);
            Matrix.scaleM(tmpM, 0, 9.5f, 0.12f, 0.45f);
            drawPbr(unitBox, tmpM, 0, 0, 0, 0.15f, 0.15f, 0.18f, 0.4f, 0.5f, 0, 0, 0, 0, false);
            if (blink) {
                System.arraycopy(modelM, 0, tmpM, 0, 16);
                Matrix.translateM(tmpM, 0, 0, -1.0f, 1.8f);
                Matrix.scaleM(tmpM, 0, 0.48f, 0.48f, 0.48f);
                drawPbr(unitSphere, tmpM, 0, 0, 0, 1, 0.96f, 0.85f, 0.1f, 0, 1, 0.95f, 0.8f, 3.0f, false);
            }
        }
    }

    private void renderCars(int lv) {
        float headGlow = lv == 0 ? 0.6f : (lv == 1 ? 1.8f : 3.2f);
        for (CityWorld.Car c : world.cars) {
            if (Math.abs(c.x - camX) > 190f || Math.abs(c.z - camZ) > 190f) continue;
            float ry = c.axisX ? (c.dir > 0 ? 90f : -90f) : (c.dir > 0 ? 0f : 180f);

            Matrix.setIdentityM(modelM, 0);
            Matrix.translateM(modelM, 0, c.x, 0.56f, c.z);
            Matrix.rotateM(modelM, 0, ry, 0, 1, 0);
            drawPbr(carBodyMesh, modelM, 0, 0, 0, c.r, c.g, c.b, 0.20f, 0.72f, 0, 0, 0, 0, true);

            System.arraycopy(modelM, 0, tmpM, 0, 16);
            Matrix.translateM(tmpM, 0, 0, 0.62f, -0.18f);
            drawPbr(carCabinMesh, tmpM, 0, 0, 0, 0.08f, 0.12f, 0.18f, 0.08f, 0.86f, 0, 0, 0, 0, false);

            if (c.isTaxi) {
                System.arraycopy(modelM, 0, tmpM, 0, 16);
                Matrix.translateM(tmpM, 0, 0, 1.02f, -0.10f);
                Matrix.scaleM(tmpM, 0, 0.65f, 0.22f, 0.30f);
                drawPbr(unitBox, tmpM, 0, 0, 0, 1f, 0.86f, 0.2f, 0.2f, 0, 1f, 0.82f, 0.15f, 1.8f, false);
            }

            for (float sx : new float[]{-0.68f, 0.68f}) {
                System.arraycopy(modelM, 0, tmpM, 0, 16);
                Matrix.translateM(tmpM, 0, sx, 0.02f, 2.24f);
                drawPbr(carLightMesh, tmpM, 0, 0, 0, 1f, 0.97f, 0.84f, 0.2f, 0, 1f, 0.95f, 0.78f, headGlow, false);

                System.arraycopy(modelM, 0, tmpM, 0, 16);
                Matrix.translateM(tmpM, 0, sx, 0.04f, -2.24f);
                drawPbr(carLightMesh, tmpM, 0, 0, 0, 1f, 0.12f, 0.10f, 0.2f, 0, 1f, 0.08f, 0.08f, headGlow * 0.9f, false);
            }
        }
    }

    private void renderPedestrians() {
        for (CityWorld.Pedestrian p : world.pedestrians) {
            if (Math.abs(p.x - camX) > 105f || Math.abs(p.z - camZ) > 105f) continue;
            float yawDeg = (float) Math.toDegrees(Math.atan2(p.dirX, p.dirZ));
            float sc = p.height / 1.72f;
            float swing = (float) Math.sin(p.walkPhase) * 28f;
            float bob = Math.abs((float) Math.cos(p.walkPhase)) * 0.04f;

            Matrix.setIdentityM(modelM, 0);
            Matrix.translateM(modelM, 0, p.x, bob, p.z);
            Matrix.rotateM(modelM, 0, yawDeg, 0, 1, 0);
            Matrix.scaleM(modelM, 0, sc, sc, sc);

            System.arraycopy(modelM, 0, tmpM, 0, 16);
            Matrix.translateM(tmpM, 0, 0, 1.06f, 0);
            drawPbr(pedTorsoMesh, tmpM, 0, 0, 0, p.coatR, p.coatG, p.coatB, 0.82f, 0.05f, 0, 0, 0, 0, true);

            System.arraycopy(modelM, 0, tmpM, 0, 16);
            Matrix.translateM(tmpM, 0, 0, 1.52f, 0);
            drawPbr(pedHeadMesh, tmpM, 0, 0, 0, p.skinR, p.skinG, p.skinB, 0.72f, 0.02f, 0, 0, 0, 0, true);

            for (int side : new int[]{-1, 1}) {
                System.arraycopy(modelM, 0, tmpM, 0, 16);
                Matrix.translateM(tmpM, 0, side * 0.25f, 1.28f, 0);
                Matrix.rotateM(tmpM, 0, -side * swing * 0.8f, 1, 0, 0);
                Matrix.translateM(tmpM, 0, 0, -0.26f, 0);
                drawPbr(pedLimbMesh, tmpM, 0, 0, 0, p.coatR * 0.92f, p.coatG * 0.92f, p.coatB * 0.92f, 0.82f, 0.04f, 0, 0, 0, 0, true);
            }

            for (int side : new int[]{-1, 1}) {
                System.arraycopy(modelM, 0, tmpM, 0, 16);
                Matrix.translateM(tmpM, 0, side * 0.11f, 0.76f, 0);
                Matrix.rotateM(tmpM, 0, side * swing, 1, 0, 0);
                Matrix.translateM(tmpM, 0, 0, -0.36f, 0);
                Matrix.scaleM(tmpM, 0, 1.1f, 1.28f, 1.1f);
                drawPbr(pedLimbMesh, tmpM, 0, 0, 0, p.pantsR, p.pantsG, p.pantsB, 0.85f, 0.04f, 0, 0, 0, 0, true);
            }
        }
    }

    private void renderWebLines() {
        if (world.swinging) {
            float[] h = world.webHand > 0 ? heroRig.handRWorld : heroRig.handLWorld;
            float t = world.webShootT;
            float ex = CityWorld.lerp(h[0], world.ancX, t);
            float ey = CityWorld.lerp(h[1], world.ancY, t);
            float ez = CityWorld.lerp(h[2], world.ancZ, t);
            drawWebSegment(h[0], h[1], h[2], ex, ey, ez);
            if (t >= 0.95f) {
                Matrix.setIdentityM(modelM, 0);
                Matrix.translateM(modelM, 0, world.ancX, world.ancY, world.ancZ);
                Matrix.scaleM(modelM, 0, 0.42f, 0.42f, 0.42f);
                drawPbr(unitSphere, modelM, 0, 0, 0, 1, 1, 1, 0.2f, 0, 0.92f, 0.97f, 1f, 1.8f, false);
            }
        } else if (world.zipping) {
            float t = world.webShootT;
            drawWebSegment(heroRig.handLWorld[0], heroRig.handLWorld[1], heroRig.handLWorld[2],
                CityWorld.lerp(heroRig.handLWorld[0], world.zipX, t),
                CityWorld.lerp(heroRig.handLWorld[1], world.zipY, t),
                CityWorld.lerp(heroRig.handLWorld[2], world.zipZ, t));
            drawWebSegment(heroRig.handRWorld[0], heroRig.handRWorld[1], heroRig.handRWorld[2],
                CityWorld.lerp(heroRig.handRWorld[0], world.zipX, t),
                CityWorld.lerp(heroRig.handRWorld[1], world.zipY, t),
                CityWorld.lerp(heroRig.handRWorld[2], world.zipZ, t));
        } else if (world.hasMissWeb) {
            drawWebSegment(heroRig.handRWorld[0], heroRig.handRWorld[1], heroRig.handRWorld[2],
                world.missX, world.missY, world.missZ);
        }
    }

    private void drawWebSegment(float ax, float ay, float az, float bx, float by, float bz) {
        float dx = bx - ax, dy = by - ay, dz = bz - az;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 0.05f) return;
        float mx = (ax + bx) * 0.5f, my = (ay + by) * 0.5f, mz = (az + bz) * 0.5f;
        float ux = dx / len, uy = dy / len, uz = dz / len;

        float rx, ry, rz;
        if (Math.abs(uy) < 0.99f) { rx = uz; ry = 0f; rz = -ux; }
        else { rx = 1f; ry = 0f; rz = 0f; }
        float rl = (float) Math.sqrt(rx * rx + ry * ry + rz * rz);
        rx /= rl; ry /= rl; rz /= rl;
        float fx = uy * rz - uz * ry;
        float fy = uz * rx - ux * rz;
        float fz = ux * ry - uy * rx;

        modelM[0] = rx;  modelM[1] = ry;  modelM[2] = rz;  modelM[3] = 0f;
        modelM[4] = ux * len; modelM[5] = uy * len; modelM[6] = uz * len; modelM[7] = 0f;
        modelM[8] = fx;  modelM[9] = fy;  modelM[10] = fz; modelM[11] = 0f;
        modelM[12] = mx; modelM[13] = my; modelM[14] = mz; modelM[15] = 1f;
        drawPbr(webCylMesh, modelM, 0, 0, 0, 1f, 1f, 1f, 0.2f, 0.1f, 0.90f, 0.96f, 1f, 1.45f, false);
    }

    private void renderSkyDome(int lv, float[] sd, float sLen) {
        GLES30.glDepthFunc(GLES30.GL_LEQUAL);
        GLES30.glCullFace(GLES30.GL_FRONT);
        skyProg.use();

        System.arraycopy(viewM, 0, tmpM, 0, 16);
        tmpM[12] = 0f; tmpM[13] = 0f; tmpM[14] = 0f;
        Matrix.multiplyMM(mvpM, 0, projM, 0, tmpM, 0);

        GLES30.glUniformMatrix4fv(uSkyVP, 1, false, mvpM, 0);
        GLES30.glUniform3fv(uSkyZen, 1, SKY_Z[lv], 0);
        GLES30.glUniform3fv(uSkyMid, 1, SKY_M[lv], 0);
        GLES30.glUniform3fv(uSkyHor, 1, SKY_H[lv], 0);
        GLES30.glUniform3f(uSkySunDir, sd[0] / sLen, sd[1] / sLen, sd[2] / sLen);
        GLES30.glUniform3fv(uSkySunCol, 1, SUN_C[lv], 0);
        GLES30.glUniform1f(uSkyStar, STARS[lv]);
        GLES30.glUniform1f(uSkyTime, world.time);
        GLES30.glUniform1f(uSkyExp, EXPOS[lv]);
        GLES30.glUniform1f(uSkyLinear, hdrReady ? 1f : 0f);
        skyMesh.draw();

        GLES30.glCullFace(GLES30.GL_BACK);
        GLES30.glDepthFunc(GLES30.GL_LESS);
    }

    private void drawBox(float x, float y, float z, float sx, float sy, float sz,
                         float r, float g, float b, float rough, float metal) {
        Matrix.setIdentityM(modelM, 0);
        Matrix.translateM(modelM, 0, x, y, z);
        Matrix.scaleM(modelM, 0, sx, sy, sz);
        drawPbr(unitBox, modelM, 0, 0, 0, r, g, b, rough, metal, 0, 0, 0, 0, true);
    }

    private void drawPbr(Mesh mesh, float[] mat, int albedoTex, int emiTex, int normTex,
                         float r, float g, float b, float rough, float metal,
                         float er, float eg, float eb, float emiInt, boolean recvShadow) {
        Matrix.multiplyMM(mvpM, 0, vpM, 0, mat, 0);
        GLES30.glUniformMatrix4fv(uMVP, 1, false, mvpM, 0);
        GLES30.glUniformMatrix4fv(uModel, 1, false, mat, 0);
        GLES30.glUniform4f(uBaseColor, r, g, b, 1f);
        GLES30.glUniform3f(uEmissiveColor, er, eg, eb);
        GLES30.glUniform1f(uRoughness, rough);
        GLES30.glUniform1f(uMetalness, metal);
        GLES30.glUniform1f(uEmissiveInt, emiInt);
        GLES30.glUniform1f(uReceiveShadow, recvShadow ? 1f : 0f);

        if (albedoTex != 0) {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, albedoTex);
            GLES30.glUniform1f(uUseTex, 1f);
        } else {
            GLES30.glUniform1f(uUseTex, 0f);
        }

        if (emiTex != 0 && emiInt > 0.01f) {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE1);
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, emiTex);
            GLES30.glUniform1f(uUseEmiMap, 1f);
        } else {
            GLES30.glUniform1f(uUseEmiMap, 0f);
        }

        if (normTex != 0) {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE3);
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, normTex);
            GLES30.glUniform1f(uUseNormMap, 1f);
        } else {
            GLES30.glUniform1f(uUseNormMap, 0f);
        }

        mesh.draw();
    }

    public float[] pickBuildingPoint(float nx, float ny) {
        float ndcX = nx * 2f - 1f;
        float ndcY = -(ny * 2f - 1f);
        float[] nearPt = new float[4], farPt = new float[4];
        synchronized (world) {
            Matrix.multiplyMV(nearPt, 0, invVpM, 0, new float[]{ndcX, ndcY, -1f, 1f}, 0);
            Matrix.multiplyMV(farPt, 0, invVpM, 0, new float[]{ndcX, ndcY, 1f, 1f}, 0);
            if (Math.abs(nearPt[3]) < 1e-5f || Math.abs(farPt[3]) < 1e-5f) return null;
            float ox = nearPt[0] / nearPt[3], oy = nearPt[1] / nearPt[3], oz = nearPt[2] / nearPt[3];
            float fx = farPt[0] / farPt[3], fy = farPt[1] / farPt[3], fz = farPt[2] / farPt[3];
            float dx = fx - ox, dy = fy - oy, dz = fz - oz;
            float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (len < 1e-5f) return null;
            return world.raycastBuilding(ox, oy, oz, dx / len, dy / len, dz / len);
        }
    }

    private float[] projectToScreen(float x, float y, float z) {
        float[] out = new float[4];
        Matrix.multiplyMV(out, 0, vpM, 0, new float[]{x, y, z, 1f}, 0);
        if (out[3] <= 0.1f) return null;
        float ndcX = out[0] / out[3], ndcY = out[1] / out[3], ndcZ = out[2] / out[3];
        if (ndcZ > 1f || Math.abs(ndcX) > 0.95f || Math.abs(ndcY) > 0.95f) return null;
        return new float[]{(ndcX * 0.5f + 0.5f) * viewW, (-ndcY * 0.5f + 0.5f) * viewH};
    }
}
