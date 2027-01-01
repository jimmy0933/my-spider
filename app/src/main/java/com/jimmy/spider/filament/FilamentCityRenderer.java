package com.jimmy.spider.filament;

import android.app.Activity;
import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.opengl.Matrix;
import android.view.Choreographer;
import android.view.Display;
import android.view.Surface;
import android.view.SurfaceView;

import com.google.android.filament.Camera;
import com.google.android.filament.ColorGrading;
import com.google.android.filament.Colors;
import com.google.android.filament.Engine;
import com.google.android.filament.EntityManager;
import com.google.android.filament.IndirectLight;
import com.google.android.filament.LightManager;
import com.google.android.filament.Material;
import com.google.android.filament.MaterialInstance;
import com.google.android.filament.RenderableManager;
import com.google.android.filament.Renderer;
import com.google.android.filament.Scene;
import com.google.android.filament.Skybox;
import com.google.android.filament.SwapChain;
import com.google.android.filament.Texture;
import com.google.android.filament.TextureSampler;
import com.google.android.filament.ToneMapper;
import com.google.android.filament.TransformManager;
import com.google.android.filament.View;
import com.google.android.filament.Viewport;
import com.google.android.filament.android.DisplayHelper;
import com.google.android.filament.android.TextureHelper;
import com.google.android.filament.android.UiHelper;
import com.google.android.filament.gltfio.Animator;
import com.google.android.filament.gltfio.AssetLoader;
import com.google.android.filament.gltfio.FilamentAsset;
import com.google.android.filament.gltfio.FilamentInstance;
import com.google.android.filament.gltfio.Gltfio;
import com.google.android.filament.gltfio.MaterialProvider;
import com.google.android.filament.gltfio.ResourceLoader;
import com.google.android.filament.gltfio.UbershaderProvider;
import com.google.android.filament.utils.KTX1Loader;
import com.google.android.filament.utils.Utils;
import com.jimmy.spider.filament.FilamentMeshBuilder.BuiltMesh;
import com.jimmy.spider.game.CityWorld;
import com.jimmy.spider.game.SoundEngine;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Random;

/**
 * Google Filament 1.70.0 AAA 原生 PBR 渲染器：
 * - 360° PolyHaven CC0 HDRI IBL + 天空盒 (.ktx)
 * - 3-Cascade 2048px 動態軟陰影 (CSM) + 螢幕空間接觸陰影 + SSAO + 4x MSAA + FXAA + HDR Bloom + ACES
 * - 自訂 .filamat 著色器：摩天樓 3D Ray-Box Interior Mapping 室內視差、微細節掃描柏油路面與濕地倒影、動態波光河面
 * - 內建真實 .glb 模型與動作捕捉骨骼：49k 三角面蜘蛛人（9 套動畫 + 手腕實體射絲）、4 種平民行人、
 *   6 種 Clearcoat 寫實車輛（含轉動車輪與 NYPD 警燈）、PolyHaven 攝影測量街燈/消防栓/垃圾桶/長椅/有機街樹。
 */
public final class FilamentCityRenderer implements CityViewport, Choreographer.FrameCallback {
    static {
        Gltfio.init();
        Utils.init();
    }

    private static final String[] ENV_PREFIX = {"day", "sunset", "night"};
    private static final float[] IBL_INTENSITY = {30000f, 24000f, 12500f};
    private static final float[] SUN_INTENSITY = {92000f, 76000f, 14000f};
    private static final float[][] SUN_COLOR = {
        {1.0f, 0.96f, 0.89f},
        {1.0f, 0.62f, 0.34f},
        {0.58f, 0.72f, 1.0f}
    };
    // Light direction vectors (pointing FROM light TOWARD scene)
    private static final float[][] SUN_DIR = {
        {-0.48f, -0.78f, -0.40f},
        {0.82f, -0.26f, 0.51f},
        {-0.48f, -0.74f, 0.46f}
    };
    private static final float[] EMI_STRENGTH = {0.35f, 2.25f, 4.80f};
    private static final float[] BLOOM_STRENGTH = {0.14f, 0.26f, 0.38f};
    private static final float[] FOG_DENSITY = {0.0014f, 0.0022f, 0.0024f};
    private static final float[] FOG_DIST = {95f, 75f, 65f};
    private static final float[] WATER_R = {0.04f, 0.09f, 0.02f};
    private static final float[] WATER_G = {0.12f, 0.11f, 0.04f};
    private static final float[] WATER_B = {0.20f, 0.16f, 0.10f};
    private static final float[] WETNESS = {0.22f, 0.45f, 0.72f};

    // Spider-Man animation indices matching build_spiderman.py
    private static final int ANIM_IDLE = 0;
    private static final int ANIM_WALK = 1;
    private static final int ANIM_RUN = 2;
    private static final int ANIM_CROUCH = 3;
    private static final int ANIM_SWING_R = 4;
    private static final int ANIM_SWING_L = 5;
    private static final int ANIM_ZIP = 6;
    private static final int ANIM_DIVE = 7;
    private static final int ANIM_FLIP = 8;

    private final Activity activity;
    private final Context appContext;
    private final AssetManager assets;
    private final SurfaceView surfaceView;
    private final CityWorld world;
    private final SoundEngine sound;
    public FrameCallback frameCallback;

    private final Engine engine;
    private final Renderer renderer;
    private final Scene scene;
    private final View view;
    private final Camera camera;
    private final UiHelper uiHelper;
    private final DisplayHelper displayHelper;
    private SwapChain swapChain;
    private ColorGrading colorGrading;

    private MaterialProvider materialProvider;
    private AssetLoader assetLoader;
    private ResourceLoader resourceLoader;

    // Environments (pre-baked 360 HDRI KTX)
    private IndirectLight curIbl;
    private Texture curIblTex;
    private Skybox curSkybox;
    private Texture curSkyTex;
    private int loadedEnvLevel = -1;

    // Lights
    private int sunEntity = 0;
    private int policeLightRed = 0;
    private int policeLightBlue = 0;
    private int heroFillLight = 0;

    // Custom .filamat materials
    private Material matSkyscraper, matGround, matPbr, matWater, matFx;
    private MaterialInstance miGround, miWater, miWeb, miAnchorGlow, miRing, miBeacon, miLampBulb;
    private MaterialInstance miRedLight, miGreenLight, miCrownCyan, miCrownAmber, miCrownPink;
    private MaterialInstance miConcrete, miDarkMetal, miSteel, miWood, miGrass, miGranite, miStorefront, miHelipad, miBridgeDeck, miBridgeGlow;
    private final MaterialInstance[] miBillboards = new MaterialInstance[4];
    private final MaterialInstance[] miHorizon = new MaterialInstance[6];

    // Uploaded textures
    private Texture texWhite, texFlatNrm;
    private final Texture[] texBldAlb = new Texture[6];
    private final Texture[] texBldNrm = new Texture[6];
    private final Texture[] texBldEmi = new Texture[6];
    private final Texture[] texBillboard = new Texture[4];
    private Texture texRoadAlb, texRoadNrm, texAsphAlb, texAsphNrm, texAsphRgh;
    private Texture texRoofAlb, texRoofNrm, texStoreAlb, texHelipad;
    private final ArrayList<Texture> allTextures = new ArrayList<>();
    private final ArrayList<MaterialInstance> allMatInst = new ArrayList<>();
    private final HashSet<Integer> meshEntities = new HashSet<>();

    // Shared procedural geometry
    private BuiltMesh meshBox, meshCyl, meshCone, meshRing, meshPlane, meshWaterPlane;
    private final ArrayList<BuiltMesh> cityMeshes = new ArrayList<>();
    private final ArrayList<Integer> cityEntities = new ArrayList<>();
    private final ArrayList<Integer> ringEntities = new ArrayList<>();
    private final ArrayList<Integer> particleEntities = new ArrayList<>();
    private final ArrayList<Integer> beaconEntities = new ArrayList<>();
    private final ArrayList<MaterialInstance> buildingMatInsts = new ArrayList<>();

    // Web & FX dynamic entities
    private int entWebMain, entWebLeft, entWebRight, entWebAnchor;
    private int entHeli0, entHeli0Rotor, entHeli1, entHeli1Rotor;
    private int entFountainJet;

    // Real GLB assets
    private FilamentAsset heroAsset;
    private Animator heroAnimator;
    private int heroRootEntity = 0;
    private final float[] heroRootRestM = new float[16];
    private int heroHandR = 0, heroHandL = 0;
    private int heroCurAnim = ANIM_CROUCH, heroPrevAnim = ANIM_CROUCH;
    private float heroAnimTime = 0f, heroPrevAnimTime = 0f, heroBlend = 1f;
    private final float[] handRWorld = new float[3];
    private final float[] handLWorld = new float[3];

    private static final class VehiclePool {
        FilamentAsset asset;
        FilamentInstance[] instances;
        float[] rootRestM = new float[16];
        int[][] wheelEntities; // [instIdx][0..3]
        float[][][] wheelRestM; // [instIdx][0..3][16]
        MaterialInstance[][] paintMis;
        int used = 0;
    }
    private final VehiclePool[] vehiclePools = new VehiclePool[6];

    private static final class PedPool {
        FilamentAsset asset;
        FilamentInstance[] instances;
        float[] rootRestM = new float[16];
        Animator[] animators;
        int used = 0;
    }
    private final PedPool[] pedPools = new PedPool[4];

    // Static instanced prop assets
    private FilamentAsset treeAsset, lampAsset, hydrantAsset, trashAsset, benchAsset;
    private final ArrayList<FilamentAsset> allAssets = new ArrayList<>();

    private static final class PedBinding {
        CityWorld.Pedestrian ped;
        int poolIdx;
        int instIdx;
    }
    private final ArrayList<PedBinding> pedBindings = new ArrayList<>();

    private static final class CarBinding {
        CityWorld.Car car;
        int poolIdx;
        int instIdx;
    }
    private final ArrayList<CarBinding> carBindings = new ArrayList<>();

    // Frame & camera state
    private volatile boolean needRebuildCity = true;
    private volatile boolean needResetCam = true;
    private boolean isRunning = false;
    private boolean destroyed = false;
    private long lastNs = 0L;
    private float accum = 0f;
    private int viewW = 1280, viewH = 720;
    private float camX, camY = 30f, camZ = 25f;
    private float lookX, lookY = 18f, lookZ;
    private float curFov = 54f;
    private boolean camInit = false;

    private final float[] projM = new float[16];
    private final float[] viewM = new float[16];
    private final float[] vpM = new float[16];
    private final float[] invVpM = new float[16];
    private final float[] tmpM = new float[16];
    private final float[] tmpM2 = new float[16];
    private final float[] tmpVec = new float[4];
    private final float[] tmpVec2 = new float[4];

    public FilamentCityRenderer(Activity activity, SurfaceView surfaceView, CityWorld world, SoundEngine sound) {
        this.activity = activity;
        this.appContext = activity.getApplicationContext();
        this.assets = appContext.getAssets();
        this.surfaceView = surfaceView;
        this.world = world;
        this.sound = sound;

        // 城市物件很多，預設的 handle 記憶體會用完而改走較慢的系統配置
        Engine.Config cfg = new Engine.Config();
        cfg.driverHandleArenaSizeMB = 16;
        this.engine = new Engine.Builder().config(cfg).build();
        this.renderer = engine.createRenderer();
        this.scene = engine.createScene();
        this.view = engine.createView();
        this.camera = engine.createCamera(EntityManager.get().create());
        this.view.setScene(scene);
        this.view.setCamera(camera);

        this.displayHelper = new DisplayHelper(appContext);
        this.uiHelper = new UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK);
        this.uiHelper.setRenderCallback(new UiHelper.RendererCallback() {
            @Override
            public void onNativeWindowChanged(Surface surface) {
                if (swapChain != null) engine.destroySwapChain(swapChain);
                swapChain = engine.createSwapChain(surface, uiHelper.getSwapChainFlags());
                Display display = surfaceView.getDisplay();
                if (display != null) displayHelper.attach(renderer, display);
            }

            @Override
            public void onDetachedFromSurface() {
                displayHelper.detach();
                if (swapChain != null) {
                    engine.destroySwapChain(swapChain);
                    engine.flushAndWait();
                    swapChain = null;
                }
            }

            @Override
            public void onResized(int width, int height) {
                if (width <= 0 || height <= 0) return;
                viewW = width;
                viewH = height;
                view.setViewport(new Viewport(0, 0, width, height));
                updateCameraProjection();
            }
        });
        this.uiHelper.attachTo(surfaceView);

        setupQualityAndPostProcessing();
        loadMaterialsAndTextures();
        initSharedGeometryAndDynamicEntities();
        setupLights();
        initGltfPipeline();
        loadHeroGlb();
        loadVehicleAndPedPools();
        loadStaticPropAssets();
        rebuildCityScene();
        applyEnvironmentForLevel(world.level);
    }

    private void setupQualityAndPostProcessing() {
        View.RenderQuality rq = new View.RenderQuality();
        rq.hdrColorBuffer = View.QualityLevel.HIGH;
        view.setRenderQuality(rq);

        // 4x MSAA + FXAA completely eliminates skyscraper window mullion shimmering!
        View.MultiSampleAntiAliasingOptions msaa = new View.MultiSampleAntiAliasingOptions();
        msaa.enabled = true;
        msaa.sampleCount = 4;
        view.setMultiSampleAntiAliasingOptions(msaa);
        view.setAntiAliasing(View.AntiAliasing.FXAA);
        view.setDithering(View.Dithering.TEMPORAL);

        // SSAO ambient occlusion for grounded street corners & building crevices
        View.AmbientOcclusionOptions ao = new View.AmbientOcclusionOptions();
        ao.enabled = true;
        ao.radius = 0.55f;
        ao.intensity = 1.15f;
        ao.quality = View.QualityLevel.MEDIUM;
        ao.upsampling = View.QualityLevel.HIGH;
        view.setAmbientOcclusionOptions(ao);

        // Soft PCF Shadows
        view.setShadowType(View.ShadowType.PCF);
        View.SoftShadowOptions soft = new View.SoftShadowOptions();
        soft.penumbraScale = 1.25f;
        soft.penumbraRatioScale = 1.1f;
        view.setSoftShadowOptions(soft);

        // Physical HDR Bloom
        View.BloomOptions bloom = new View.BloomOptions();
        bloom.enabled = true;
        bloom.levels = 6;
        bloom.resolution = 384;
        bloom.strength = BLOOM_STRENGTH[1];
        view.setBloomOptions(bloom);

        // Atmospheric Height Fog matched to HDRI IBL
        View.FogOptions fog = new View.FogOptions();
        fog.enabled = true;
        fog.fogColorFromIbl = true;
        fog.distance = FOG_DIST[1];
        fog.density = FOG_DENSITY[1];
        fog.height = 0f;
        fog.heightFalloff = 0.015f;
        fog.maximumOpacity = 0.88f;
        view.setFogOptions(fog);

        // Subtle cinematic vignette
        View.VignetteOptions vig = new View.VignetteOptions();
        vig.enabled = true;
        vig.midPoint = 0.58f;
        vig.feather = 0.55f;
        vig.color = new float[]{0f, 0f, 0f, 0.35f};
        view.setVignetteOptions(vig);

        // ACES Filmic Tone Mapping
        colorGrading = new ColorGrading.Builder()
            .toneMapper(new ToneMapper.ACES())
            .contrast(1.06f)
            .vibrance(1.08f)
            .saturation(1.04f)
            .build(engine);
        view.setColorGrading(colorGrading);

        // Exposure calibrated for Filament physical sun (92000 lux) + IBL (30000)
        camera.setExposure(16f, 1f / 125f, 100f);
    }

    private void loadMaterialsAndTextures() {
        matSkyscraper = loadMaterial("materials/skyscraper_interior.filamat");
        matGround = loadMaterial("materials/ground_pbr.filamat");
        matPbr = loadMaterial("materials/pbr_standard.filamat");
        matWater = loadMaterial("materials/water_pbr.filamat");
        matFx = loadMaterial("materials/emissive_fx.filamat");

        texWhite = createSolidTexture(255, 255, 255, Texture.InternalFormat.SRGB8_A8);
        texFlatNrm = createSolidTexture(128, 128, 255, Texture.InternalFormat.RGBA8);

        for (int i = 0; i < 6; i++) {
            texBldAlb[i] = loadTexture("textures/bld_" + i + ".jpg", true);
            texBldNrm[i] = loadTexture("textures/bld_" + i + "_nrm.jpg", false);
            texBldEmi[i] = loadTexture("textures/bld_" + i + "_emi.jpg", true);
        }
        for (int i = 0; i < 4; i++) {
            texBillboard[i] = loadTexture("textures/bb_" + i + ".jpg", true);
        }
        texRoadAlb = loadTexture("textures/road_alb.jpg", true);
        texRoadNrm = loadTexture("textures/road_nrm.jpg", false);
        texAsphAlb = loadTexture("textures/asphalt_detail_alb.jpg", true);
        texAsphNrm = loadTexture("textures/asphalt_detail_nrm.jpg", false);
        texAsphRgh = loadTexture("textures/asphalt_detail_rgh.jpg", false);
        texRoofAlb = loadTexture("textures/roof_alb.jpg", true);
        texRoofNrm = loadTexture("textures/roof_nrm.jpg", false);
        texStoreAlb = createStorefrontTexture();
        texHelipad = createHelipadTexture();

        TextureSampler repS = makeSampler(TextureSampler.WrapMode.REPEAT);
        TextureSampler clampS = makeSampler(TextureSampler.WrapMode.CLAMP_TO_EDGE);

        // Ground PBR material with PolyHaven photogrammetry asphalt detail
        miGround = track(matGround.createInstance());
        miGround.setParameter("macroAlbedo", texRoadAlb, repS);
        miGround.setParameter("macroNormal", texRoadNrm, repS);
        miGround.setParameter("detailAlbedo", texAsphAlb, repS);
        miGround.setParameter("detailNormal", texAsphNrm, repS);
        miGround.setParameter("detailRough", texAsphRgh, repS);
        miGround.setParameter("detailScale", 0.30f);
        miGround.setParameter("wetness", WETNESS[world.level]);

        // Animated Water PBR
        miWater = track(matWater.createInstance());
        miWater.setParameter("deepColor", WATER_R[world.level], WATER_G[world.level], WATER_B[world.level]);
        miWater.setParameter("time", 0f);
        miWater.setParameter("waveScale", 0.22f);

        // Emissive FX materials
        miWeb = makeFx(0.92f, 0.96f, 1.0f, 1.0f, 2.2f);
        miAnchorGlow = makeFx(0.88f, 0.96f, 1.0f, 1.0f, 4.5f);
        miRing = makeFx(0.14f, 0.78f, 1.0f, 1.0f, 5.2f);
        miBeacon = makeFx(1.0f, 0.12f, 0.12f, 1.0f, 9.5f);
        miLampBulb = makeFx(1.0f, 0.85f, 0.56f, 1.0f, 6.0f);
        miRedLight = makeFx(1.0f, 0.14f, 0.12f, 1.0f, 6.5f);
        miGreenLight = makeFx(0.12f, 1.0f, 0.44f, 1.0f, 6.5f);
        miCrownCyan = makeFx(0.18f, 0.78f, 1.0f, 1.0f, 4.0f);
        miCrownAmber = makeFx(1.0f, 0.72f, 0.26f, 1.0f, 4.0f);
        miCrownPink = makeFx(1.0f, 0.26f, 0.46f, 1.0f, 4.0f);
        miBridgeGlow = makeFx(1.0f, 0.84f, 0.48f, 1.0f, 3.6f);

        // Architectural PBR materials
        miConcrete = makePbr(0.46f, 0.48f, 0.52f, 0.84f, 0.04f, 0f, texRoofAlb, texRoofNrm, 1f, 1f, 0.2f, 0.2f);
        miDarkMetal = makePbr(0.18f, 0.20f, 0.24f, 0.36f, 0.82f, 0.2f, null, null, 0f, 0f, 1f, 1f);
        miSteel = makePbr(0.62f, 0.67f, 0.74f, 0.28f, 0.90f, 0.25f, null, null, 0f, 0f, 1f, 1f);
        miWood = makePbr(0.42f, 0.29f, 0.19f, 0.86f, 0.02f, 0f, null, null, 0f, 0f, 1f, 1f);
        miGrass = makePbr(0.16f, 0.34f, 0.14f, 0.92f, 0.0f, 0f, null, null, 0f, 0f, 1f, 1f);
        miGranite = makePbr(0.54f, 0.53f, 0.51f, 0.74f, 0.05f, 0f, null, null, 0f, 0f, 1f, 1f);
        miBridgeDeck = makePbr(0.26f, 0.28f, 0.32f, 0.62f, 0.55f, 0f, null, null, 0f, 0f, 1f, 1f);
        miStorefront = makePbr(0.88f, 0.90f, 0.94f, 0.22f, 0.38f, 0.65f, texStoreAlb, texFlatNrm, 1f, 0f, 1f, 1f);
        miStorefront.setParameter("emissiveColor", 0.32f, 0.25f, 0.15f);
        miHelipad = makePbr(1f, 1f, 1f, 0.82f, 0.05f, 0f, texHelipad, texFlatNrm, 1f, 0f, 1f, 1f);

        for (int i = 0; i < 4; i++) {
            MaterialInstance mi = track(matPbr.createInstance());
            mi.setParameter("albedoMap", texBillboard[i], clampS);
            mi.setParameter("normalMap", texFlatNrm, clampS);
            mi.setParameter("baseColor", 1f, 1f, 1f, 1f);
            mi.setParameter("useAlbedoMap", 1f);
            mi.setParameter("useNormalMap", 0f);
            mi.setParameter("roughness", 0.22f);
            mi.setParameter("metallic", 0.08f);
            mi.setParameter("clearCoat", 0.35f);
            mi.setParameter("emissiveColor", 0.9f, 0.9f, 0.95f);
            mi.setParameter("uvScale", 1f, 1f);
            miBillboards[i] = mi;
        }
        for (int i = 0; i < 6; i++) {
            MaterialInstance mi = track(matSkyscraper.createInstance());
            mi.setParameter("albedoMap", texBldAlb[i], repS);
            mi.setParameter("normalMap", texBldNrm[i], repS);
            mi.setParameter("emissiveMap", texBldEmi[i], repS);
            mi.setParameter("tintColor", 0.88f, 0.90f, 0.95f);
            mi.setParameter("baseRoughness", i <= 2 ? 0.28f : 0.72f);
            mi.setParameter("baseMetallic", i <= 2 ? 0.58f : 0.08f);
            mi.setParameter("emissiveStrength", EMI_STRENGTH[world.level] * 0.85f);
            mi.setParameter("interiorSeed", i * 3.1f + 0.5f);
            mi.setParameter("glassThreshold", i <= 2 ? 0.16f : 0.44f);
            mi.setParameter("roomFreq", 4f, 6f);
            miHorizon[i] = mi;
        }
    }

    private MaterialInstance makeFx(float r, float g, float b, float a, float intensity) {
        MaterialInstance mi = track(matFx.createInstance());
        mi.setParameter("color", r, g, b, a);
        mi.setParameter("intensity", intensity);
        return mi;
    }

    private MaterialInstance makePbr(float r, float g, float b, float rough, float metal, float coat,
                                     Texture alb, Texture nrm, float useAlb, float useNrm,
                                     float uvX, float uvY) {
        TextureSampler repS = makeSampler(TextureSampler.WrapMode.REPEAT);
        MaterialInstance mi = track(matPbr.createInstance());
        mi.setParameter("albedoMap", alb != null ? alb : texWhite, repS);
        mi.setParameter("normalMap", nrm != null ? nrm : texFlatNrm, repS);
        mi.setParameter("baseColor", r, g, b, 1f);
        mi.setParameter("useAlbedoMap", useAlb);
        mi.setParameter("useNormalMap", useNrm);
        mi.setParameter("roughness", rough);
        mi.setParameter("metallic", metal);
        mi.setParameter("clearCoat", coat);
        mi.setParameter("emissiveColor", 0f, 0f, 0f);
        mi.setParameter("uvScale", uvX, uvY);
        return mi;
    }

    private void initSharedGeometryAndDynamicEntities() {
        meshBox = FilamentMeshBuilder.createUnitBox(engine);
        meshCyl = FilamentMeshBuilder.createCylinder(engine, 12, 0.5f, 0.5f, 1.0f);
        meshCone = FilamentMeshBuilder.createCylinder(engine, 12, 0.02f, 0.5f, 1.0f);
        meshRing = FilamentMeshBuilder.createTorus(engine, 3.2f, 0.34f, 28, 12);
        float gSize = (CityWorld.GRID_HALF * 2 + 2) * CityWorld.BLOCK;
        meshPlane = FilamentMeshBuilder.createPlane(engine, gSize * 0.5f, CityWorld.GRID_HALF * 2 + 2);
        meshWaterPlane = FilamentMeshBuilder.createPlane(engine, 900f, 40f);

        // Permanent ground & river entities
        int gEnt = createMeshEntity(meshPlane, miGround, false, true);
        setTransformTRS(gEnt, 0f, 0f, 0f, 0f, 1f, 1f, 1f);
        scene.addEntity(gEnt);

        int slabEnt = createMeshEntity(meshBox, miGranite, false, true);
        setTransformTRS(slabEnt, 0f, -1.6f, 0f, 0f, gSize + 6f, 3.0f, gSize + 6f);
        scene.addEntity(slabEnt);

        int wEnt = createMeshEntity(meshWaterPlane, miWater, false, false);
        setTransformTRS(wEnt, 0f, -2.5f, 0f, 0f, 1f, 1f, 1f);
        scene.addEntity(wEnt);

        // Web line entities (hidden until swinging/zipping)
        entWebMain = createMeshEntity(meshCyl, miWeb, false, false);
        entWebLeft = createMeshEntity(meshCyl, miWeb, false, false);
        entWebRight = createMeshEntity(meshCyl, miWeb, false, false);
        entWebAnchor = createMeshEntity(meshCyl, miAnchorGlow, false, false);
        scene.addEntity(entWebMain);
        scene.addEntity(entWebLeft);
        scene.addEntity(entWebRight);
        scene.addEntity(entWebAnchor);
        hideEntity(entWebMain); hideEntity(entWebLeft); hideEntity(entWebRight); hideEntity(entWebAnchor);

        // Central plaza fountain animated water jet
        entFountainJet = createMeshEntity(meshCyl, miAnchorGlow, false, false);
        scene.addEntity(entFountainJet);

        // Patrol helicopters
        entHeli0 = createMeshEntity(meshBox, miDarkMetal, false, false);
        entHeli0Rotor = createMeshEntity(meshBox, miDarkMetal, false, false);
        entHeli1 = createMeshEntity(meshBox, miDarkMetal, false, false);
        entHeli1Rotor = createMeshEntity(meshBox, miDarkMetal, false, false);
        scene.addEntity(entHeli0); scene.addEntity(entHeli0Rotor);
        scene.addEntity(entHeli1); scene.addEntity(entHeli1Rotor);

        // Pre-allocate particle entities
        for (int i = 0; i < 48; i++) {
            int e = createMeshEntity(meshBox, miAnchorGlow, false, false);
            hideEntity(e);
            scene.addEntity(e);
            particleEntities.add(e);
        }
    }

    private void setupLights() {
        sunEntity = EntityManager.get().create();
        LightManager.ShadowOptions so = new LightManager.ShadowOptions();
        so.mapSize = 2048;
        so.shadowCascades = 3;
        LightManager.ShadowCascades.computePracticalSplits(so.cascadeSplitPositions, 3, 0.4f, 260f, 0.80f);
        so.shadowFar = 260f;
        so.stable = true;
        so.screenSpaceContactShadows = true;
        so.constantBias = 0.002f;
        so.normalBias = 1.2f;

        new LightManager.Builder(LightManager.Type.SUN)
            .color(SUN_COLOR[world.level][0], SUN_COLOR[world.level][1], SUN_COLOR[world.level][2])
            .intensity(SUN_INTENSITY[world.level])
            .direction(SUN_DIR[world.level][0], SUN_DIR[world.level][1], SUN_DIR[world.level][2])
            .sunAngularRadius(1.4f)
            .sunHaloSize(12.0f)
            .sunHaloFalloff(80.0f)
            .castShadows(true)
            .shadowOptions(so)
            .build(engine, sunEntity);
        scene.addEntity(sunEntity);

        // Dynamic NYPD flashing cruiser lights
        policeLightRed = EntityManager.get().create();
        new LightManager.Builder(LightManager.Type.POINT)
            .color(1.0f, 0.08f, 0.08f).intensity(120000f).falloff(28f).castShadows(false)
            .position(0, -100, 0).build(engine, policeLightRed);
        scene.addEntity(policeLightRed);

        policeLightBlue = EntityManager.get().create();
        new LightManager.Builder(LightManager.Type.POINT)
            .color(0.08f, 0.35f, 1.0f).intensity(120000f).falloff(28f).castShadows(false)
            .position(0, -100, 0).build(engine, policeLightBlue);
        scene.addEntity(policeLightBlue);

        // Subtle rim/fill bounce light following Spider-Man at night so suit web lines pop cinematically
        heroFillLight = EntityManager.get().create();
        new LightManager.Builder(LightManager.Type.POINT)
            .color(0.85f, 0.90f, 1.0f).intensity(18000f).falloff(16f).castShadows(false)
            .position(0, -100, 0).build(engine, heroFillLight);
        scene.addEntity(heroFillLight);
    }

    private void initGltfPipeline() {
        materialProvider = new UbershaderProvider(engine);
        assetLoader = new AssetLoader(engine, materialProvider, EntityManager.get());
        resourceLoader = new ResourceLoader(engine, true);
    }

    private void loadHeroGlb() {
        ByteBuffer buf = readAssetDirect("models/spiderman.glb");
        if (buf == null) return;
        heroAsset = assetLoader.createAsset(buf);
        if (heroAsset == null) return;
        resourceLoader.loadResources(heroAsset);
        heroAsset.releaseSourceData();
        allAssets.add(heroAsset);

        heroRootEntity = heroAsset.getRoot();
        Matrix.setIdentityM(heroRootRestM, 0);
        int hti = engine.getTransformManager().getInstance(heroRootEntity);
        if (hti != 0) engine.getTransformManager().getTransform(hti, heroRootRestM);
        heroHandR = heroAsset.getFirstEntityByName("mixamorig:RightHand");
        heroHandL = heroAsset.getFirstEntityByName("mixamorig:LeftHand");
        heroAnimator = heroAsset.getInstance().getAnimator();
        scene.addEntities(heroAsset.getEntities());
    }

    private void loadVehicleAndPedPools() {
        // Count max needed cars per type across CityWorld (72 cars total)
        String[] carFiles = {
            "models/car_sedan.glb", "models/car_taxi.glb", "models/car_suv.glb",
            "models/car_police.glb", "models/car_bus.glb", "models/car_truck.glb"
        };
        int[] carCaps = {24, 16, 20, 10, 10, 10};
        String[] wheelNames = {"Wheel_FL", "Wheel_FR", "Wheel_RL", "Wheel_RR"};

        for (int t = 0; t < 6; t++) {
            ByteBuffer buf = readAssetDirect(carFiles[t]);
            if (buf == null) continue;
            VehiclePool pool = new VehiclePool();
            pool.instances = new FilamentInstance[carCaps[t]];
            pool.asset = assetLoader.createInstancedAsset(buf, pool.instances);
            if (pool.asset == null) continue;
            resourceLoader.loadResources(pool.asset);
            pool.asset.releaseSourceData();
            allAssets.add(pool.asset);
            pool.wheelEntities = new int[carCaps[t]][4];
            pool.wheelRestM = new float[carCaps[t]][4][16];
            pool.paintMis = new MaterialInstance[carCaps[t]][];
            readLocalTransform(pool.asset.getRoot(), pool.rootRestM);

            for (int i = 0; i < carCaps[t]; i++) {
                FilamentInstance inst = pool.instances[i];
                scene.addEntities(inst.getEntities());
                // Hide unused pool cars underground initially
                setTransformTRS(inst.getRoot(), 0f, -200f, 0f, 0f, 0.01f, 0.01f, 0.01f);
                // Cache wheel entities for spinning
                for (int w = 0; w < 4; w++) {
                    for (int ent : inst.getEntities()) {
                        String nm = pool.asset.getName(ent);
                        if (wheelNames[w].equals(nm)) {
                            pool.wheelEntities[i][w] = ent;
                            readLocalTransform(ent, pool.wheelRestM[i][w]);
                            break;
                        }
                    }
                }
                pool.paintMis[i] = inst.getMaterialInstances();
            }
            vehiclePools[t] = pool;
        }

        // 4 civilian skinned Mocap pedestrian pools (112 peds total)
        String[] pedFiles = {"models/ped_0.glb", "models/ped_1.glb", "models/ped_2.glb", "models/ped_3.glb"};
        int pedCap = 36;
        for (int p = 0; p < 4; p++) {
            ByteBuffer buf = readAssetDirect(pedFiles[p]);
            if (buf == null) continue;
            PedPool pool = new PedPool();
            pool.instances = new FilamentInstance[pedCap];
            pool.asset = assetLoader.createInstancedAsset(buf, pool.instances);
            if (pool.asset == null) continue;
            resourceLoader.loadResources(pool.asset);
            pool.asset.releaseSourceData();
            allAssets.add(pool.asset);
            pool.animators = new Animator[pedCap];
            readLocalTransform(pool.asset.getRoot(), pool.rootRestM);
            for (int i = 0; i < pedCap; i++) {
                FilamentInstance inst = pool.instances[i];
                scene.addEntities(inst.getEntities());
                setTransformTRS(inst.getRoot(), 0f, -200f, 0f, 0f, 0.01f, 0.01f, 0.01f);
                pool.animators[i] = inst.getAnimator();
            }
            pedPools[p] = pool;
        }
    }

    private void loadStaticPropAssets() {
        treeAsset = loadInstancedProp("models/tree.glb", 44, (inst, i, rng) -> {
            if (i < world.trees.size()) {
                CityWorld.TreeProp tp = world.trees.get(i);
                setTransformTRS(inst.getRoot(), tp.x, 0f, tp.z, rng.nextFloat() * 360f, tp.scale, tp.scale, tp.scale);
            } else {
                setTransformTRS(inst.getRoot(), 0f, -200f, 0f, 0f, 0.01f, 0.01f, 0.01f);
            }
        });

        lampAsset = loadInstancedProp("models/street_lamp.glb", 49, (inst, i, rng) -> {
            int gx = (i / 7) - 3;
            int gz = (i % 7) - 3;
            float lx = gx * CityWorld.BLOCK + 21.5f;
            float lz = gz * CityWorld.BLOCK + 21.5f;
            setTransformTRS(inst.getRoot(), lx, 0f, lz, (gx + gz) * 90f, 1f, 1f, 1f);
        });

        hydrantAsset = loadInstancedProp("models/hydrant.glb", 20, (inst, i, rng) -> {
            int gx = (i % 5) - 2;
            int gz = (i / 5) - 2;
            setTransformTRS(inst.getRoot(), gx * CityWorld.BLOCK - 18.8f, 0f, gz * CityWorld.BLOCK + 18.8f,
                rng.nextFloat() * 360f, 1.15f, 1.15f, 1.15f);
        });

        trashAsset = loadInstancedProp("models/trash_can.glb", 20, (inst, i, rng) -> {
            int gx = (i % 5) - 2;
            int gz = (i / 5) - 2;
            setTransformTRS(inst.getRoot(), gx * CityWorld.BLOCK + 18.8f, 0f, gz * CityWorld.BLOCK - 18.8f,
                rng.nextFloat() * 360f, 1.0f, 1.0f, 1.0f);
        });

        benchAsset = loadInstancedProp("models/bench.glb", 8, (inst, i, rng) -> {
            float[][] pos = {
                {-10, 0, -9, 0}, {10, 0, -9, 0}, {-10, 0, 9, 180}, {10, 0, 9, 180},
                {-9, 0, -10, 90}, {-9, 0, 10, 90}, {9, 0, -10, -90}, {9, 0, 10, -90}
            };
            float[] p = pos[i % pos.length];
            setTransformTRS(inst.getRoot(), p[0], p[1], p[2], p[3], 1.15f, 1.15f, 1.15f);
        });
    }

    private interface PropPlacer {
        void place(FilamentInstance inst, int idx, Random rng);
    }

    private FilamentAsset loadInstancedProp(String path, int count, PropPlacer placer) {
        ByteBuffer buf = readAssetDirect(path);
        if (buf == null) return null;
        FilamentInstance[] insts = new FilamentInstance[count];
        FilamentAsset asset = assetLoader.createInstancedAsset(buf, insts);
        if (asset == null) return null;
        resourceLoader.loadResources(asset);
        asset.releaseSourceData();
        allAssets.add(asset);
        Random rng = new Random(path.hashCode());
        for (int i = 0; i < count; i++) {
            scene.addEntities(insts[i].getEntities());
            placer.place(insts[i], i, rng);
        }
        return asset;
    }

    private void clearCityScene() {
        for (int ent : cityEntities) {
            destroyEntity(ent);
            meshEntities.remove(ent);
        }
        cityEntities.clear();
        ringEntities.clear();
        beaconEntities.clear();
        for (BuiltMesh m : cityMeshes) m.destroy(engine);
        cityMeshes.clear();
        for (MaterialInstance mi : buildingMatInsts) engine.destroyMaterialInstance(mi);
        buildingMatInsts.clear();
    }

    private void destroyEntity(int ent) {
        scene.removeEntity(ent);
        engine.destroyEntity(ent);
        EntityManager.get().destroy(ent);
    }

    private void rebuildCityScene() {
        clearCityScene();
        Random r = new Random(90210);
        TextureSampler repS = makeSampler(TextureSampler.WrapMode.REPEAT);

        // 1. Central Plaza lawns & granite fountain basin
        for (float sx : new float[]{-12f, 12f}) {
            for (float sz : new float[]{-12f, 12f}) {
                int e = createMeshEntity(meshBox, miGrass, false, true);
                setTransformTRS(e, sx, 0.16f, sz, 0f, 11.5f, 0.32f, 11.5f);
                addCityEnt(e);
            }
        }
        int basin = createMeshEntity(meshCyl, miGranite, true, true);
        setTransformTRS(basin, 0f, 0.45f, 0f, 0f, 12.4f, 0.9f, 12.4f);
        addCityEnt(basin);
        int pool = createMeshEntity(meshCyl, miWater, false, false);
        setTransformTRS(pool, 0f, 0.80f, 0f, 0f, 10.6f, 0.14f, 10.6f);
        addCityEnt(pool);

        // 2. Manhattan Skyscrapers with 3D Interior Mapping Parallax + 3D architectural relief
        MaterialInstance[] crowns = {miCrownCyan, miCrownAmber, miCrownPink};
        float emiStr = EMI_STRENGTH[world.level];

        for (CityWorld.Building b : world.buildings) {
            MaterialInstance bMi = matSkyscraper.createInstance();
            bMi.setParameter("albedoMap", texBldAlb[b.style], repS);
            bMi.setParameter("normalMap", texBldNrm[b.style], repS);
            bMi.setParameter("emissiveMap", texBldEmi[b.style], repS);
            // Subtle architectural tint variation across blocks
            float shade = 0.90f + ((b.id * 37) % 19) * 0.01f;
            bMi.setParameter("tintColor", shade, shade * 0.99f, shade * 1.01f);
            bMi.setParameter("baseRoughness", b.style <= 2 ? 0.24f : 0.72f);
            bMi.setParameter("baseMetallic", b.style <= 2 ? 0.62f : 0.06f);
            bMi.setParameter("emissiveStrength", emiStr);
            bMi.setParameter("interiorSeed", b.id * 1.37f);
            bMi.setParameter("glassThreshold", b.style <= 2 ? 0.16f : 0.42f);
            bMi.setParameter("roomFreq", 4f, 6f);
            buildingMatInsts.add(bMi);

            FilamentMeshBuilder mbMain = new FilamentMeshBuilder();
            mbMain.addTiledBox(0f, b.h * 0.5f, 0f, b.w, b.h, b.d, 16f, 22f, false);
            BuiltMesh mainMesh = mbMain.build(engine);
            cityMeshes.add(mainMesh);
            int mainEnt = createMeshEntity(mainMesh, bMi, true, true);
            setTransformTRS(mainEnt, b.x, 0f, b.z, 0f, 1f, 1f, 1f);
            addCityEnt(mainEnt);

            float topY = b.h, topW = b.w, topD = b.d;
            if (b.hasSetback) {
                FilamentMeshBuilder mbSb = new FilamentMeshBuilder();
                mbSb.addTiledBox(0f, b.sbH * 0.5f, 0f, b.sbW, b.sbH, b.sbD, 16f, 22f, false);
                BuiltMesh sbMesh = mbSb.build(engine);
                cityMeshes.add(sbMesh);
                int sbEnt = createMeshEntity(sbMesh, bMi, true, true);
                setTransformTRS(sbEnt, b.x, b.h, b.z, 0f, 1f, 1f, 1f);
                addCityEnt(sbEnt);
                topY = b.topH; topW = b.sbW; topD = b.sbD;
            }

            // 3D Architectural Relief (Corner Pilasters, Belt Cornices, Ground Colonnade Podium)
            FilamentMeshBuilder mbDet = new FilamentMeshBuilder();
            float hw = b.w * 0.5f, hd = b.d * 0.5f;
            float pw = 0.72f;
            // 4 protruding vertical corner piers for genuine 3D facade depth & SSAO shadows
            mbDet.addTiledBox(-hw, b.h * 0.5f, -hd, pw, b.h, pw, 8f, 8f, false);
            mbDet.addTiledBox( hw, b.h * 0.5f, -hd, pw, b.h, pw, 8f, 8f, false);
            mbDet.addTiledBox(-hw, b.h * 0.5f,  hd, pw, b.h, pw, 8f, 8f, false);
            mbDet.addTiledBox( hw, b.h * 0.5f,  hd, pw, b.h, pw, 8f, 8f, false);
            // Mid-height & roof cornice ledges
            mbDet.addTiledBox(0f, b.h + 0.14f, 0f, b.w + 1.1f, 0.75f, b.d + 1.1f, 8f, 4f, true);
            if (b.h > 40f) {
                mbDet.addTiledBox(0f, 6.2f, 0f, b.w + 1.3f, 0.58f, b.d + 1.3f, 8f, 4f, true);
                mbDet.addTiledBox(0f, b.h * 0.52f, 0f, b.w + 0.65f, 0.50f, b.d + 0.65f, 8f, 4f, true);
            }
            // Roof parapet walls
            mbDet.addTiledBox(0f, b.h + 0.9f, hd - 0.35f, b.w + 0.4f, 1.3f, 0.7f, 6f, 4f, true);
            mbDet.addTiledBox(0f, b.h + 0.9f, -hd + 0.35f, b.w + 0.4f, 1.3f, 0.7f, 6f, 4f, true);
            mbDet.addTiledBox(hw - 0.35f, b.h + 0.9f, 0f, 0.7f, 1.3f, b.d + 0.4f, 6f, 4f, true);
            mbDet.addTiledBox(-hw + 0.35f, b.h + 0.9f, 0f, 0.7f, 1.3f, b.d + 0.4f, 6f, 4f, true);
            // HVAC & mechanical penthouse on non-helipad roofs
            if (!b.helipad) {
                mbDet.addTiledBox(topW * 0.16f, topY + 1.6f, -topD * 0.14f, topW * 0.30f, 3.2f, topD * 0.26f, 6f, 6f, true);
                mbDet.addTiledBox(-topW * 0.18f, topY + 0.95f, -topD * 0.22f, 2.8f, 1.9f, 2.2f, 6f, 6f, true);
            }
            BuiltMesh detMesh = mbDet.build(engine);
            cityMeshes.add(detMesh);
            int detEnt = createMeshEntity(detMesh, miConcrete, true, true);
            setTransformTRS(detEnt, b.x, 0f, b.z, 0f, 1f, 1f, 1f);
            addCityEnt(detEnt);

            // Ground-floor illuminated glass storefront podium
            FilamentMeshBuilder mbPod = new FilamentMeshBuilder();
            mbPod.addTiledBox(0f, 3.0f, 0f, b.w + 0.38f, 6.0f, b.d + 0.38f, 14f, 6f, false);
            BuiltMesh podMesh = mbPod.build(engine);
            cityMeshes.add(podMesh);
            int podEnt = createMeshEntity(podMesh, miStorefront, false, true);
            setTransformTRS(podEnt, b.x, 0f, b.z, 0f, 1f, 1f, 1f);
            addCityEnt(podEnt);

            // Crown LED trim on tall glass skyscrapers
            if (b.style <= 2 && topY > 64f) {
                int cEnt = createMeshEntity(meshBox, crowns[b.id % 3], false, false);
                setTransformTRS(cEnt, b.x, topY + 0.28f, b.z, 0f, topW + 0.5f, 0.52f, topD + 0.5f);
                addCityEnt(cEnt);
            }
            // Helipad decal
            if (b.helipad) {
                float ps = Math.min(topW, topD) * 0.62f;
                int hEnt = createMeshEntity(meshBox, miHelipad, false, true);
                setTransformTRS(hEnt, b.x, topY + 0.14f, b.z, 0f, ps, 0.18f, ps);
                addCityEnt(hEnt);
            }
            // Classic NYC rooftop wooden water tower
            if (b.waterTower) {
                float wx = b.x - topW * 0.22f, wz = b.z + topD * 0.20f;
                int tank = createMeshEntity(meshCyl, miWood, true, true);
                setTransformTRS(tank, wx, topY + 4.4f, wz, 0f, 4.2f, 4.0f, 4.2f);
                addCityEnt(tank);
                int roof = createMeshEntity(meshCone, miDarkMetal, true, true);
                setTransformTRS(roof, wx, topY + 7.2f, wz, 0f, 4.8f, 1.8f, 4.8f);
                addCityEnt(roof);
                int legs = createMeshEntity(meshBox, miDarkMetal, true, true);
                setTransformTRS(legs, wx, topY + 1.2f, wz, 0f, 2.8f, 2.4f, 0.35f);
                addCityEnt(legs);
            }
            // Illuminated rooftop billboard
            if (b.billboard) {
                float by = Math.min(b.h * 0.55f, 34f);
                float bw = b.w * 0.62f, bh = 6.2f;
                int frame = createMeshEntity(meshBox, miDarkMetal, false, true);
                setTransformTRS(frame, b.x, by, b.z + hd + 0.22f, 0f, bw + 0.8f, bh + 0.8f, 0.38f);
                addCityEnt(frame);
                int bb = createMeshEntity(meshBox, miBillboards[b.billboardColor % 4], false, false);
                setTransformTRS(bb, b.x, by, b.z + hd + 0.48f, 0f, bw, bh, 0.16f);
                addCityEnt(bb);
            }
            // Architectural spire + blinking aviation beacon
            if (b.spire > 0f) {
                int sp = createMeshEntity(meshCyl, miSteel, true, false);
                setTransformTRS(sp, b.x, topY + b.spire * 0.5f, b.z, 0f, 0.9f, b.spire, 0.9f);
                addCityEnt(sp);
                int bk = createMeshEntity(meshBox, miBeacon, false, false);
                setTransformTRS(bk, b.x, topY + b.spire + 0.4f, b.z, 0f, 0.85f, 0.85f, 0.85f);
                addCityEnt(bk);
                beaconEntities.add(bk);
            }
        }

        // 3. 360° Distant Skyline & Brooklyn Suspension Bridge
        for (int i = 0; i < 64; i++) {
            double ang = (i / 64.0) * Math.PI * 2.0 + (r.nextDouble() - 0.5) * 0.04;
            float dist = 500f + r.nextFloat() * 140f;
            float hw = 24f + r.nextFloat() * 26f;
            float hd = 24f + r.nextFloat() * 26f;
            float hh = 42f + r.nextFloat() * 105f;
            int e = createMeshEntity(meshBox, miHorizon[r.nextInt(6)], false, false);
            setTransformTRS(e, (float) Math.cos(ang) * dist, hh * 0.5f - 2.6f, (float) Math.sin(ang) * dist, 0f, hw, hh, hd);
            addCityEnt(e);
        }
        float bz = -435f, deckY = 26f;
        FilamentMeshBuilder mbBr = new FilamentMeshBuilder();
        mbBr.addTiledBox(0f, deckY, bz, 560f, 3.8f, 16f, 20f, 4f, true);
        for (float tx : new float[]{-125f, 125f}) {
            mbBr.addTiledBox(tx, 46f, bz - 6.5f, 10f, 96f, 6f, 8f, 16f, true);
            mbBr.addTiledBox(tx, 46f, bz + 6.5f, 10f, 96f, 6f, 8f, 16f, true);
            mbBr.addTiledBox(tx, 86f, bz, 11f, 9f, 19f, 8f, 8f, true);
            mbBr.addTiledBox(tx, 54f, bz, 10f, 6f, 18f, 8f, 8f, true);
            addCable(mbBr, tx, 90f, bz + 6.5f, tx * 2.15f, deckY + 2f, bz + 6.5f);
            addCable(mbBr, tx, 90f, bz - 6.5f, tx * 2.15f, deckY + 2f, bz - 6.5f);
        }
        addCable(mbBr, -125f, 90f, bz + 6.5f, 0f, deckY + 6f, bz + 6.5f);
        addCable(mbBr, 125f, 90f, bz + 6.5f, 0f, deckY + 6f, bz + 6.5f);
        BuiltMesh brMesh = mbBr.build(engine);
        cityMeshes.add(brMesh);
        addCityEnt(createMeshEntity(brMesh, miBridgeDeck, false, true));
        int deckGlow = createMeshEntity(meshBox, miBridgeGlow, false, false);
        setTransformTRS(deckGlow, 0f, deckY + 2.2f, bz + 7.6f, 0f, 540f, 0.7f, 0.55f);
        addCityEnt(deckGlow);

        // 4. Aerial HoloRing Checkpoints
        for (CityWorld.HoloRing hr : world.rings) {
            int re = createMeshEntity(meshRing, miRing, false, false);
            setTransformTRS(re, hr.x, hr.y, hr.z, (float) Math.toDegrees(hr.rotY), 1f, 1f, 1f);
            addCityEnt(re);
            ringEntities.add(re);
        }

        // 5. Bind cars & pedestrians to instanced GLB pools
        bindDynamicPools();
        needRebuildCity = false;
    }

    private void addCable(FilamentMeshBuilder mb, float ax, float ay, float az, float bx, float by, float bz) {
        float dx = bx - ax, dy = by - ay;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        float angZ = (float) Math.atan2(dy, dx);
        mb.addOrientedBox((ax + bx) * 0.5f, (ay + by) * 0.5f, (az + bz) * 0.5f, len, 1.15f, 1.15f, angZ);
    }

    private void bindDynamicPools() {
        carBindings.clear();
        for (VehiclePool vp : vehiclePools) {
            if (vp == null) continue;
            vp.used = 0;
            for (FilamentInstance inst : vp.instances) {
                setTransformTRS(inst.getRoot(), 0f, -200f, 0f, 0f, 0.01f, 0.01f, 0.01f);
            }
        }
        for (CityWorld.Car c : world.cars) {
            int t = Math.max(0, Math.min(5, c.type));
            VehiclePool vp = vehiclePools[t];
            if (vp == null || vp.used >= vp.instances.length) continue;
            int idx = vp.used++;
            CarBinding cb = new CarBinding();
            cb.car = c; cb.poolIdx = t; cb.instIdx = idx;
            carBindings.add(cb);
            // Apply varied metallic body color to sedans & SUVs
            if (t == CityWorld.VEH_SEDAN || t == CityWorld.VEH_SUV) {
                for (MaterialInstance mi : vp.paintMis[idx]) {
                    if ("Paint".equals(mi.getName())) {
                        mi.setParameter("baseColorFactor", Colors.RgbaType.SRGB, c.r, c.g, c.b, 1.0f);
                    }
                }
            }
        }

        pedBindings.clear();
        for (PedPool pp : pedPools) {
            if (pp == null) continue;
            pp.used = 0;
            for (FilamentInstance inst : pp.instances) {
                setTransformTRS(inst.getRoot(), 0f, -200f, 0f, 0f, 0.01f, 0.01f, 0.01f);
            }
        }
        for (int i = 0; i < world.pedestrians.size(); i++) {
            CityWorld.Pedestrian ped = world.pedestrians.get(i);
            int pIdx = i % 4;
            PedPool pp = pedPools[pIdx];
            if (pp == null || pp.used >= pp.instances.length) continue;
            PedBinding pb = new PedBinding();
            pb.ped = ped; pb.poolIdx = pIdx; pb.instIdx = pp.used++;
            pedBindings.add(pb);
        }
    }

    private void applyEnvironmentForLevel(int lv) {
        lv = Math.max(0, Math.min(2, lv));
        if (loadedEnvLevel == lv) return;
        loadedEnvLevel = lv;

        String pfx = ENV_PREFIX[lv];
        ByteBuffer iblBuf = readAssetDirect("envs/" + pfx + "_ibl.ktx");
        ByteBuffer skyBuf = readAssetDirect("envs/" + pfx + "_skybox.ktx");
        if (iblBuf != null && skyBuf != null) {
            if (curIbl != null) engine.destroyIndirectLight(curIbl);
            if (curIblTex != null) engine.destroyTexture(curIblTex);
            if (curSkybox != null) engine.destroySkybox(curSkybox);
            if (curSkyTex != null) engine.destroyTexture(curSkyTex);

            KTX1Loader.IndirectLightBundle iblB = KTX1Loader.INSTANCE.createIndirectLight(engine, iblBuf, new KTX1Loader.Options());
            curIbl = iblB.getIndirectLight();
            curIblTex = iblB.getCubemap();
            if (curIbl != null) {
                curIbl.setIntensity(IBL_INTENSITY[lv]);
                scene.setIndirectLight(curIbl);
            }
            KTX1Loader.SkyboxBundle skyB = KTX1Loader.INSTANCE.createSkybox(engine, skyBuf, new KTX1Loader.Options());
            curSkybox = skyB.getSkybox();
            curSkyTex = skyB.getCubemap();
            if (curSkybox != null) {
                scene.setSkybox(curSkybox);
            }
        }

        // Update physical Sun/Moon light
        int sunInst = engine.getLightManager().getInstance(sunEntity);
        engine.getLightManager().setColor(sunInst, SUN_COLOR[lv][0], SUN_COLOR[lv][1], SUN_COLOR[lv][2]);
        engine.getLightManager().setIntensity(sunInst, SUN_INTENSITY[lv]);
        engine.getLightManager().setDirection(sunInst, SUN_DIR[lv][0], SUN_DIR[lv][1], SUN_DIR[lv][2]);

        // Update atmospheric fog, bloom, water, wetness, and skyscraper room glow
        View.FogOptions fog = view.getFogOptions();
        fog.distance = FOG_DIST[lv];
        fog.density = FOG_DENSITY[lv];
        view.setFogOptions(fog);

        View.BloomOptions bloom = view.getBloomOptions();
        bloom.strength = BLOOM_STRENGTH[lv];
        view.setBloomOptions(bloom);

        miGround.setParameter("wetness", WETNESS[lv]);
        miWater.setParameter("deepColor", WATER_R[lv], WATER_G[lv], WATER_B[lv]);
        for (MaterialInstance bmi : buildingMatInsts) bmi.setParameter("emissiveStrength", EMI_STRENGTH[lv]);
        for (MaterialInstance hmi : miHorizon) hmi.setParameter("emissiveStrength", EMI_STRENGTH[lv] * 0.85f);

        float storeEmi = lv == 0 ? 0.14f : (lv == 1 ? 0.95f : 1.9f);
        miStorefront.setParameter("emissiveColor", storeEmi, storeEmi * 0.78f, storeEmi * 0.48f);
        miLampBulb.setParameter("intensity", lv == 0 ? 0.8f : (lv == 1 ? 4.5f : 8.5f));
        miBridgeGlow.setParameter("intensity", lv == 0 ? 0.6f : (lv == 1 ? 3.2f : 5.5f));
    }

    public void onResume() {
        if (!isRunning && !destroyed) {
            isRunning = true;
            lastNs = System.nanoTime();
            Choreographer.getInstance().postFrameCallback(this);
        }
    }

    public void onPause() {
        isRunning = false;
        Choreographer.getInstance().removeFrameCallback(this);
    }

    public void destroy() {
        destroyed = true;
        onPause();
        uiHelper.detach();
        clearCityScene();
        // 材質還被物件使用時就銷毀會中止 App，所以先移除地面、蛛絲、直升機等常駐物件
        for (int ent : meshEntities) destroyEntity(ent);
        meshEntities.clear();
        for (int ent : new int[]{sunEntity, policeLightRed, policeLightBlue, heroFillLight}) destroyEntity(ent);
        if (swapChain != null) { engine.destroySwapChain(swapChain); swapChain = null; }
        for (FilamentAsset a : allAssets) assetLoader.destroyAsset(a);
        allAssets.clear();
        resourceLoader.destroy();
        assetLoader.destroy();
        materialProvider.destroyMaterials();
        materialProvider.destroy();
        if (curIbl != null) engine.destroyIndirectLight(curIbl);
        if (curIblTex != null) engine.destroyTexture(curIblTex);
        if (curSkybox != null) engine.destroySkybox(curSkybox);
        if (curSkyTex != null) engine.destroyTexture(curSkyTex);
        for (MaterialInstance mi : allMatInst) engine.destroyMaterialInstance(mi);
        allMatInst.clear();
        for (Texture t : allTextures) engine.destroyTexture(t);
        allTextures.clear();
        if (meshBox != null) meshBox.destroy(engine);
        if (meshCyl != null) meshCyl.destroy(engine);
        if (meshCone != null) meshCone.destroy(engine);
        if (meshRing != null) meshRing.destroy(engine);
        if (meshPlane != null) meshPlane.destroy(engine);
        if (meshWaterPlane != null) meshWaterPlane.destroy(engine);
        if (matSkyscraper != null) engine.destroyMaterial(matSkyscraper);
        if (matGround != null) engine.destroyMaterial(matGround);
        if (matPbr != null) engine.destroyMaterial(matPbr);
        if (matWater != null) engine.destroyMaterial(matWater);
        if (matFx != null) engine.destroyMaterial(matFx);
        if (colorGrading != null) engine.destroyColorGrading(colorGrading);
        engine.destroyRenderer(renderer);
        engine.destroyView(view);
        engine.destroyScene(scene);
        engine.destroyCameraComponent(camera.getEntity());
        EntityManager.get().destroy(camera.getEntity());
        engine.destroy();
    }

    @Override
    public void requestRebuildCity() {
        needRebuildCity = true;
        needResetCam = true;
    }

    @Override
    public void doFrame(long frameTimeNanos) {
        if (!isRunning || destroyed) return;
        Choreographer.getInstance().postFrameCallback(this);

        float dt = Math.min(0.05f, (frameTimeNanos - lastNs) * 1e-9f);
        if (dt < 0f) dt = 0.016f;
        lastNs = frameTimeNanos;

        if (!uiHelper.isReadyToRender() || swapChain == null) return;

        synchronized (world) {
            if (needRebuildCity) {
                rebuildCityScene();
                applyEnvironmentForLevel(world.level);
            }
            if (needResetCam) {
                camInit = false;
                needResetCam = false;
            }
            if (world.mode == CityWorld.MODE_TITLE) {
                accum = Math.min(accum + dt, 0.08f);
                while (accum >= CityWorld.DT) {
                    world.time += CityWorld.DT;
                    world.stepAmbient();
                    accum -= CityWorld.DT;
                }
            } else if (world.mode == CityWorld.MODE_PLAY) {
                accum = Math.min(accum + dt, 0.08f);
                while (accum >= CityWorld.DT) {
                    world.stepPhysics();
                    accum -= CityWorld.DT;
                }
            }

            float spd = (float) Math.sqrt(world.vx * world.vx + world.vy * world.vy + world.vz * world.vz);
            sound.setWindSpeed(spd, world.mode == CityWorld.MODE_PLAY);

            boolean isTitle = (world.mode == CityWorld.MODE_TITLE);
            updateCamera(isTitle, spd);
            updateSceneDynamic(dt, isTitle, spd);

            if (renderer.beginFrame(swapChain, frameTimeNanos)) {
                renderer.render(view);
                renderer.endFrame();
            }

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
            ly = world.py + 0.92f;
            lz = world.pz;
            desFov = 46f;
        } else {
            float dist = 7.4f + CityWorld.clamp(spd * 0.12f, 0f, 4.6f);
            desFov = 54f + CityWorld.clamp((spd - 14f) * 0.50f, 0f, 15f);
            float cp = (float) Math.cos(world.camPitch), sp = (float) Math.sin(world.camPitch);
            desX = world.px + (float) Math.sin(world.camYaw) * cp * dist;
            desY = Math.max(1.3f, world.py + Math.max(1.2f, sp * dist + 2.1f));
            desZ = world.pz + (float) Math.cos(world.camYaw) * cp * dist;
            lx = world.px - (float) Math.sin(world.camYaw) * 4.5f;
            ly = world.py + 1.55f;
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
            camX += ((float) Math.random() - 0.5f) * world.shake * 0.32f;
            camY += ((float) Math.random() - 0.5f) * world.shake * 0.32f;
        }
        camera.lookAt(camX, camY, camZ, lookX, lookY, lookZ, 0.0, 1.0, 0.0);
        updateCameraProjection();
        Matrix.setLookAtM(viewM, 0, camX, camY, camZ, lookX, lookY, lookZ, 0f, 1f, 0f);
        Matrix.multiplyMM(vpM, 0, projM, 0, viewM, 0);
        Matrix.invertM(invVpM, 0, vpM, 0);
    }

    private void updateCameraProjection() {
        double aspect = Math.max(0.5, (double) viewW / Math.max(1, viewH));
        camera.setProjection(curFov, aspect, 0.3, 1200.0, Camera.Fov.VERTICAL);
        Matrix.perspectiveM(projM, 0, curFov, (float) aspect, 0.3f, 1200f);
    }

    private void updateSceneDynamic(float dt, boolean isTitle, float spd) {
        TransformManager tm = engine.getTransformManager();
        miWater.setParameter("time", world.time);

        boolean blink = Math.sin(world.time * 4.5f) > 0.0;
        for (int bk : beaconEntities) {
            setEntityScaleOnly(bk, blink ? 0.9f : 0.01f);
        }

        // Open batch transform transaction for fast zero-stall mobile frame updates
        tm.openLocalTransformTransaction();

        // 1. Spider-Man root transform + smooth skeletal animation cross-fade
        if (heroAsset != null && heroAnimator != null && heroRootEntity != 0) {
            float yawDeg = (float) Math.toDegrees(world.yaw) + 180f;
            float pitchDeg = 0f, rollDeg = 0f;
            float hSpd = (float) Math.hypot(world.vx, world.vz);
            int targetAnim;
            if (isTitle) {
                targetAnim = ANIM_CROUCH;
                yawDeg = 180f;
            } else if (world.swinging) {
                targetAnim = world.webHand > 0 ? ANIM_SWING_R : ANIM_SWING_L;
                pitchDeg = CityWorld.clamp(-world.vy * 1.15f, -22f, 24f);
                rollDeg = CityWorld.clamp(-world.turnRate * 8.0f, -22f, 22f);
            } else if (world.zipping) {
                targetAnim = ANIM_ZIP;
            } else if (world.flipT > 0.02f) {
                targetAnim = ANIM_FLIP;
            } else if (world.wallRunning) {
                targetAnim = ANIM_RUN;
                pitchDeg = -16f;
            } else if (!world.grounded && world.vy < -10f) {
                targetAnim = ANIM_DIVE;
            } else if (hSpd > 2.2f) {
                targetAnim = hSpd > 7.5f ? ANIM_RUN : ANIM_WALK;
            } else {
                targetAnim = ANIM_CROUCH;
            }

            if (targetAnim != heroCurAnim) {
                heroPrevAnim = heroCurAnim;
                heroPrevAnimTime = heroAnimTime;
                heroCurAnim = targetAnim;
                heroAnimTime = 0f;
                heroBlend = 0f;
            }
            float animSpeed = targetAnim == ANIM_RUN ? 1.25f : (targetAnim == ANIM_FLIP ? 1.4f : 1.0f);
            float dur = Math.max(0.05f, heroAnimator.getAnimationDuration(heroCurAnim));
            heroAnimTime = (heroAnimTime + dt * animSpeed) % dur;
            heroBlend = Math.min(1f, heroBlend + dt * 6.5f);

            heroAnimator.applyAnimation(heroCurAnim, heroAnimTime);
            if (heroBlend < 0.99f) {
                float pDur = Math.max(0.05f, heroAnimator.getAnimationDuration(heroPrevAnim));
                heroAnimator.applyCrossFade(heroPrevAnim, heroPrevAnimTime % pDur, heroBlend);
            }
            heroAnimator.updateBoneMatrices();

            Matrix.setIdentityM(tmpM, 0);
            Matrix.translateM(tmpM, 0, world.px, world.py, world.pz);
            Matrix.rotateM(tmpM, 0, yawDeg, 0f, 1f, 0f);
            if (pitchDeg != 0f) Matrix.rotateM(tmpM, 0, pitchDeg, 1f, 0f, 0f);
            if (rollDeg != 0f) Matrix.rotateM(tmpM, 0, rollDeg, 0f, 0f, 1f);
            Matrix.multiplyMM(tmpM2, 0, tmpM, 0, heroRootRestM, 0);
            int hInst = tm.getInstance(heroRootEntity);
            if (hInst != 0) tm.setTransform(hInst, tmpM2);
        }
        tm.commitLocalTransformTransaction();

        // Read live zero-lag world wrist positions for accurate web-strand attachment!
        readJointWorld(heroHandR, handRWorld, 0.45f, 1.3f, 0.25f);
        readJointWorld(heroHandL, handLWorld, -0.45f, 1.3f, 0.25f);

        tm.openLocalTransformTransaction();

        // Hero rim fill light at dusk/night
        int hf = engine.getLightManager().getInstance(heroFillLight);
        engine.getLightManager().setPosition(hf, world.px + 1.5f, world.py + 2.8f, world.pz + 2.5f);
        engine.getLightManager().setIntensity(hf, world.level == 2 ? 26000f : (world.level == 1 ? 12000f : 0f));

        // 2. Web strands
        hideEntity(entWebMain); hideEntity(entWebLeft); hideEntity(entWebRight); hideEntity(entWebAnchor);
        if (world.swinging) {
            float[] h = world.webHand > 0 ? handRWorld : handLWorld;
            float t = world.webShootT;
            float ex = CityWorld.lerp(h[0], world.ancX, t);
            float ey = CityWorld.lerp(h[1], world.ancY, t);
            float ez = CityWorld.lerp(h[2], world.ancZ, t);
            placeWebSegment(entWebMain, h[0], h[1], h[2], ex, ey, ez);
            if (t >= 0.94f) {
                setTransformTRS(entWebAnchor, world.ancX, world.ancY, world.ancZ, 0f, 0.55f, 0.55f, 0.55f);
            }
        } else if (world.zipping) {
            float t = world.webShootT;
            placeWebSegment(entWebLeft, handLWorld[0], handLWorld[1], handLWorld[2],
                CityWorld.lerp(handLWorld[0], world.zipX, t),
                CityWorld.lerp(handLWorld[1], world.zipY, t),
                CityWorld.lerp(handLWorld[2], world.zipZ, t));
            placeWebSegment(entWebRight, handRWorld[0], handRWorld[1], handRWorld[2],
                CityWorld.lerp(handRWorld[0], world.zipX, t),
                CityWorld.lerp(handRWorld[1], world.zipY, t),
                CityWorld.lerp(handRWorld[2], world.zipZ, t));
        } else if (world.hasMissWeb) {
            placeWebSegment(entWebMain, handRWorld[0], handRWorld[1], handRWorld[2],
                world.missX, world.missY, world.missZ);
        }

        // 3. Vehicles (with real spinning wheel nodes + closest NYPD flashing siren light!)
        float bestCopDist = 140f * 140f;
        float copX = 0f, copZ = -1000f, copPhase = 0f;
        for (CarBinding cb : carBindings) {
            CityWorld.Car c = cb.car;
            VehiclePool vp = vehiclePools[cb.poolIdx];
            FilamentInstance inst = vp.instances[cb.instIdx];
            float dx = c.x - camX, dz = c.z - camZ;
            if (dx * dx + dz * dz > 230f * 230f) {
                setTransformTRS(inst.getRoot(), 0f, -200f, 0f, 0f, 0.01f, 0.01f, 0.01f);
                continue;
            }
            float ry = c.axisX ? (c.dir > 0 ? 90f : -90f) : (c.dir > 0 ? 0f : 180f);
            setTransformWithRest(inst.getRoot(), vp.rootRestM, c.x, 0f, c.z, ry, 1f, 1f, 1f);

            // Spin all 4 real 3D wheel meshes
            float spinDeg = (float) Math.toDegrees(c.wheelSpin);
            for (int w = 0; w < 4; w++) {
                int we = vp.wheelEntities[cb.instIdx][w];
                if (we == 0) continue;
                int wti = tm.getInstance(we);
                if (wti == 0) continue;
                System.arraycopy(vp.wheelRestM[cb.instIdx][w], 0, tmpM, 0, 16);
                Matrix.rotateM(tmpM, 0, spinDeg, 1f, 0f, 0f);
                tm.setTransform(wti, tmpM);
            }

            // Track closest police cruiser for dynamic red/blue point lights
            if (c.type == CityWorld.VEH_POLICE) {
                float d2 = dx * dx + dz * dz;
                if (d2 < bestCopDist) {
                    bestCopDist = d2; copX = c.x; copZ = c.z; copPhase = c.sirenPhase + world.time * 11f;
                }
            }
        }
        int pr = engine.getLightManager().getInstance(policeLightRed);
        int pb = engine.getLightManager().getInstance(policeLightBlue);
        if (copZ > -900f) {
            boolean redOn = Math.sin(copPhase) > 0.0;
            engine.getLightManager().setPosition(pr, copX, 2.3f, copZ);
            engine.getLightManager().setPosition(pb, copX, 2.3f, copZ);
            engine.getLightManager().setIntensity(pr, redOn ? 180000f : 0f);
            engine.getLightManager().setIntensity(pb, redOn ? 0f : 180000f);
        } else {
            engine.getLightManager().setIntensity(pr, 0f);
            engine.getLightManager().setIntensity(pb, 0f);
        }

        // 4. Skinned Mocap Pedestrians
        for (PedBinding pedBind : pedBindings) {
            CityWorld.Pedestrian ped = pedBind.ped;
            PedPool pp = pedPools[pedBind.poolIdx];
            FilamentInstance inst = pp.instances[pedBind.instIdx];
            float dx = ped.x - camX, dz = ped.z - camZ;
            if (dx * dx + dz * dz > 145f * 145f) {
                setTransformTRS(inst.getRoot(), 0f, -200f, 0f, 0f, 0.01f, 0.01f, 0.01f);
                continue;
            }
            float ry = (float) Math.toDegrees(Math.atan2(ped.dirX, ped.dirZ));
            float sc = ped.height / 1.76f;
            setTransformWithRest(inst.getRoot(), pp.rootRestM, ped.x, 0f, ped.z, ry, sc, sc, sc);
            Animator anim = pp.animators[pedBind.instIdx];
            if (anim != null && anim.getAnimationCount() > 0) {
                float dur = Math.max(0.1f, anim.getAnimationDuration(0));
                float t = ped.pauseTimer > 0f ? 0f : ((ped.walkPhase / CityWorld.T2) * dur * 1.4f) % dur;
                anim.applyAnimation(0, t);
                anim.updateBoneMatrices();
            }
        }

        // 5. HoloRings
        for (int i = 0; i < world.rings.size() && i < ringEntities.size(); i++) {
            CityWorld.HoloRing hr = world.rings.get(i);
            int re = ringEntities.get(i);
            if (hr.collected) {
                hideEntity(re);
            } else {
                Matrix.setIdentityM(tmpM, 0);
                Matrix.translateM(tmpM, 0, hr.x, hr.y + (float) Math.sin(world.time * 2.4f + hr.pulse) * 0.65f, hr.z);
                Matrix.rotateM(tmpM, 0, (float) Math.toDegrees(hr.rotY), 0f, 1f, 0f);
                Matrix.rotateM(tmpM, 0, world.time * 48f, 0f, 0f, 1f);
                int ti = tm.getInstance(re);
                if (ti != 0) tm.setTransform(ti, tmpM);
            }
        }

        // 6. Central Plaza Fountain Jet
        float jetH = 2.8f + (float) Math.sin(world.time * 5.2f) * 0.45f;
        setTransformTRS(entFountainJet, 0f, 0.9f + jetH * 0.5f, 0f, 0f, 0.44f, jetH, 0.44f);

        // 7. Helicopters
        updateHeli(entHeli0, entHeli0Rotor, world.time * 0.11f, 155f, 118f, 0f);
        updateHeli(entHeli1, entHeli1Rotor, -world.time * 0.09f + 3.14f, 230f, 142f, 180f);

        // 8. Web-impact particles
        int pCount = Math.min(world.particles.size(), particleEntities.size());
        for (int i = 0; i < particleEntities.size(); i++) {
            int pe = particleEntities.get(i);
            if (i < pCount) {
                CityWorld.Particle pt = world.particles.get(i);
                float k = CityWorld.clamp(pt.life / pt.maxLife, 0f, 1f) * pt.size;
                setTransformTRS(pe, pt.x, pt.y, pt.z, 0f, k, k, k);
            } else {
                hideEntity(pe);
            }
        }

        tm.commitLocalTransformTransaction();
    }

    private void updateHeli(int body, int rotor, float ang, float rad, float y, float yawOff) {
        float hx = (float) Math.cos(ang) * rad;
        float hz = (float) Math.sin(ang) * rad;
        float yaw = (float) Math.toDegrees(-ang) + yawOff;
        setTransformTRS(body, hx, y, hz, yaw, 2.2f, 1.8f, 5.2f);
        setTransformTRS(rotor, hx, y + 1.35f, hz, world.time * 900f, 9.6f, 0.12f, 0.45f);
    }

    private void readJointWorld(int ent, float[] out, float fx, float fy, float fz) {
        if (ent != 0) {
            TransformManager tm = engine.getTransformManager();
            int ti = tm.getInstance(ent);
            if (ti != 0) {
                tm.getWorldTransform(ti, tmpM2);
                out[0] = tmpM2[12]; out[1] = tmpM2[13]; out[2] = tmpM2[14];
                return;
            }
        }
        out[0] = world.px + fx; out[1] = world.py + fy; out[2] = world.pz + fz;
    }

    private void placeWebSegment(int ent, float ax, float ay, float az, float bx, float by, float bz) {
        float dx = bx - ax, dy = by - ay, dz = bz - az;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 0.05f) { hideEntity(ent); return; }
        float ux = dx / len, uy = dy / len, uz = dz / len;
        float rx, ry, rz;
        if (Math.abs(uy) < 0.99f) { rx = uz; ry = 0f; rz = -ux; }
        else { rx = 1f; ry = 0f; rz = 0f; }
        float rl = (float) Math.sqrt(rx * rx + ry * ry + rz * rz);
        rx /= rl; ry /= rl; rz /= rl;
        float fx = uy * rz - uz * ry, fy = uz * rx - ux * rz, fz = ux * ry - uy * rx;
        float thick = 0.09f;
        tmpM[0] = rx * thick; tmpM[1] = ry * thick; tmpM[2] = rz * thick; tmpM[3] = 0f;
        tmpM[4] = ux * len;   tmpM[5] = uy * len;   tmpM[6] = uz * len;   tmpM[7] = 0f;
        tmpM[8] = fx * thick; tmpM[9] = fy * thick; tmpM[10] = fz * thick; tmpM[11] = 0f;
        tmpM[12] = (ax + bx) * 0.5f; tmpM[13] = (ay + by) * 0.5f; tmpM[14] = (az + bz) * 0.5f; tmpM[15] = 1f;
        int ti = engine.getTransformManager().getInstance(ent);
        if (ti != 0) engine.getTransformManager().setTransform(ti, tmpM);
    }

    private int createMeshEntity(BuiltMesh mesh, MaterialInstance mi, boolean castShadow, boolean recvShadow) {
        int ent = EntityManager.get().create();
        new RenderableManager.Builder(1)
            .boundingBox(mesh.boundingBox)
            .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, mesh.vb, mesh.ib, 0, mesh.indexCount)
            .material(0, mi)
            .castShadows(castShadow)
            .receiveShadows(recvShadow)
            .culling(true)
            .build(engine, ent);
        engine.getTransformManager().create(ent);
        meshEntities.add(ent);
        return ent;
    }

    private void addCityEnt(int ent) {
        scene.addEntity(ent);
        cityEntities.add(ent);
    }

    private void setTransformTRS(int ent, float x, float y, float z, float yawDeg, float sx, float sy, float sz) {
        if (ent == 0) return;
        TransformManager tm = engine.getTransformManager();
        int ti = tm.getInstance(ent);
        if (ti == 0) ti = tm.create(ent);
        Matrix.setIdentityM(tmpM, 0);
        Matrix.translateM(tmpM, 0, x, y, z);
        if (yawDeg != 0f) Matrix.rotateM(tmpM, 0, yawDeg, 0f, 1f, 0f);
        Matrix.scaleM(tmpM, 0, sx, sy, sz);
        tm.setTransform(ti, tmpM);
    }

    private void setTransformWithRest(int ent, float[] restM, float x, float y, float z, float yawDeg,
                                      float sx, float sy, float sz) {
        if (ent == 0) return;
        TransformManager tm = engine.getTransformManager();
        int ti = tm.getInstance(ent);
        if (ti == 0) ti = tm.create(ent);
        Matrix.setIdentityM(tmpM, 0);
        Matrix.translateM(tmpM, 0, x, y, z);
        if (yawDeg != 0f) Matrix.rotateM(tmpM, 0, yawDeg, 0f, 1f, 0f);
        Matrix.scaleM(tmpM, 0, sx, sy, sz);
        Matrix.multiplyMM(tmpM2, 0, tmpM, 0, restM, 0);
        tm.setTransform(ti, tmpM2);
    }

    private void setEntityScaleOnly(int ent, float s) {
        TransformManager tm = engine.getTransformManager();
        int ti = tm.getInstance(ent);
        if (ti == 0) return;
        tm.getTransform(ti, tmpM);
        float px = tmpM[12], py = tmpM[13], pz = tmpM[14];
        Matrix.setIdentityM(tmpM, 0);
        Matrix.translateM(tmpM, 0, px, py, pz);
        Matrix.scaleM(tmpM, 0, s, s, s);
        tm.setTransform(ti, tmpM);
    }

    /** 讀取節點的原始區域矩陣；讀不到就用單位矩陣。 */
    private void readLocalTransform(int ent, float[] out) {
        Matrix.setIdentityM(out, 0);
        TransformManager tm = engine.getTransformManager();
        int ti = tm.getInstance(ent);
        if (ti != 0) tm.getTransform(ti, out);
    }

    private void hideEntity(int ent) {
        setTransformTRS(ent, 0f, -500f, 0f, 0f, 0.001f, 0.001f, 0.001f);
    }

    private MaterialInstance track(MaterialInstance mi) {
        allMatInst.add(mi);
        return mi;
    }

    private Material loadMaterial(String path) {
        ByteBuffer buf = readAssetDirect(path);
        if (buf == null) throw new RuntimeException("Missing Filament material: " + path);
        return new Material.Builder().payload(buf, buf.remaining()).build(engine);
    }

    private Texture loadTexture(String path, boolean srgb) {
        try (InputStream is = assets.open(path)) {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inScaled = false;
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap bmp = BitmapFactory.decodeStream(is, null, opts);
            if (bmp == null) return texWhite;
            return uploadBitmap(bmp, srgb);
        } catch (IOException e) {
            return texWhite;
        }
    }

    private Texture createSolidTexture(int r, int g, int b, Texture.InternalFormat fmt) {
        Bitmap bmp = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888);
        bmp.eraseColor(Color.argb(255, r, g, b));
        Texture t = new Texture.Builder().width(2).height(2).levels(1)
            .sampler(Texture.Sampler.SAMPLER_2D).format(fmt).build(engine);
        TextureHelper.setBitmap(engine, t, 0, bmp);
        allTextures.add(t);
        return t;
    }

    /** 上傳由引擎的執行緒非同步完成，所以呼叫端不可以 recycle()，交給 GC 回收。 */
    private Texture uploadBitmap(Bitmap bmp, boolean srgb) {
        int levels = 1 + (int) (Math.log(Math.max(bmp.getWidth(), bmp.getHeight())) / Math.log(2.0));
        Texture t = new Texture.Builder()
            .width(bmp.getWidth()).height(bmp.getHeight())
            .levels(levels)
            .sampler(Texture.Sampler.SAMPLER_2D)
            .format(srgb ? Texture.InternalFormat.SRGB8_A8 : Texture.InternalFormat.RGBA8)
            // generateMipmaps() 沒有 GEN_MIPMAPPABLE 會直接中止整個 App
            .usage(Texture.Usage.DEFAULT | Texture.Usage.GEN_MIPMAPPABLE)
            .build(engine);
        TextureHelper.setBitmap(engine, t, 0, bmp);
        t.generateMipmaps(engine);
        allTextures.add(t);
        return t;
    }

    private TextureSampler makeSampler(TextureSampler.WrapMode wrap) {
        TextureSampler s = new TextureSampler(TextureSampler.MinFilter.LINEAR_MIPMAP_LINEAR, TextureSampler.MagFilter.LINEAR, wrap);
        s.setAnisotropy(8.0f);
        return s;
    }

    private Texture createStorefrontTexture() {
        int w = 512, h = 256;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        c.drawColor(0xFF282E38);
        p.setColor(0xFF3E4552);
        c.drawRect(0, 0, w, 48, p);
        p.setColor(0xFF181C24);
        c.drawRect(0, 46, w, 58, p);
        for (int i = 0; i < 4; i++) {
            float x = i * 128f + 10f;
            p.setShader(new LinearGradient(x, 66, x, h - 8, 0xFFFFDFAA, 0xFF7D5D38, Shader.TileMode.CLAMP));
            c.drawRect(x, 66, x + 108f, h - 8, p);
            p.setShader(null);
            p.setColor(0xFF1B1F27);
            c.drawRect(x + 52f, 66, x + 56f, h - 8, p);
        }
        return uploadBitmap(bmp, true);
    }

    private Texture createHelipadTexture() {
        int s = 256;
        Bitmap bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        c.drawColor(0xFF2E343D);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(14f);
        p.setColor(0xFFF6C83A);
        c.drawCircle(s * 0.5f, s * 0.5f, 92f, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFF2F4F8);
        c.drawRect(82f, 62f, 106f, 194f, p);
        c.drawRect(150f, 62f, 174f, 194f, p);
        c.drawRect(98f, 118f, 158f, 140f, p);
        return uploadBitmap(bmp, true);
    }

    private ByteBuffer readAssetDirect(String path) {
        try (InputStream is = assets.open(path); ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            byte[] tmp = new byte[16384];
            int n;
            while ((n = is.read(tmp)) != -1) baos.write(tmp, 0, n);
            byte[] raw = baos.toByteArray();
            ByteBuffer bb = ByteBuffer.allocateDirect(raw.length).order(ByteOrder.nativeOrder());
            bb.put(raw);
            bb.flip();
            return bb;
        } catch (IOException e) {
            return null;
        }
    }

    @Override
    public float[] pickBuildingPoint(float nx, float ny) {
        float ndcX = nx * 2f - 1f;
        float ndcY = -(ny * 2f - 1f);
        synchronized (world) {
            tmpVec[0] = ndcX; tmpVec[1] = ndcY; tmpVec[2] = -1f; tmpVec[3] = 1f;
            Matrix.multiplyMV(tmpVec2, 0, invVpM, 0, tmpVec, 0);
            float w0 = tmpVec2[3];
            if (Math.abs(w0) < 1e-5f) return null;
            float ox = tmpVec2[0] / w0, oy = tmpVec2[1] / w0, oz = tmpVec2[2] / w0;

            tmpVec[0] = ndcX; tmpVec[1] = ndcY; tmpVec[2] = 1f; tmpVec[3] = 1f;
            Matrix.multiplyMV(tmpVec2, 0, invVpM, 0, tmpVec, 0);
            float w1 = tmpVec2[3];
            if (Math.abs(w1) < 1e-5f) return null;
            float dx = tmpVec2[0] / w1 - ox, dy = tmpVec2[1] / w1 - oy, dz = tmpVec2[2] / w1 - oz;
            float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (len < 1e-5f) return null;
            return world.raycastBuilding(ox, oy, oz, dx / len, dy / len, dz / len);
        }
    }

    private float[] projectToScreen(float x, float y, float z) {
        tmpVec[0] = x; tmpVec[1] = y; tmpVec[2] = z; tmpVec[3] = 1f;
        Matrix.multiplyMV(tmpVec2, 0, vpM, 0, tmpVec, 0);
        if (tmpVec2[3] <= 0.1f) return null;
        float ndcX = tmpVec2[0] / tmpVec2[3], ndcY = tmpVec2[1] / tmpVec2[3], ndcZ = tmpVec2[2] / tmpVec2[3];
        if (ndcZ > 1f || Math.abs(ndcX) > 0.95f || Math.abs(ndcY) > 0.95f) return null;
        return new float[]{(ndcX * 0.5f + 0.5f) * viewW, (-ndcY * 0.5f + 0.5f) * viewH};
    }
}
