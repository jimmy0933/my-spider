package com.jimmy.spider.filament;

import android.app.Activity;
import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.opengl.Matrix;
import android.util.Log;
import android.view.Choreographer;
import android.view.Display;
import android.view.Surface;
import android.view.SurfaceView;

import com.google.android.filament.Box;
import com.google.android.filament.Camera;
import com.google.android.filament.ColorGrading;
import com.google.android.filament.Colors;
import com.google.android.filament.Engine;
import com.google.android.filament.EntityManager;
import com.google.android.filament.IndexBuffer;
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
import com.google.android.filament.VertexBuffer;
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

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Random;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Google Filament 1.70.0 PBR 渲染器（台北市中山區）：
 * - 360° HDRI IBL + 天空盒、動態陰影、SSAO、Bloom、ACES
 * - 城市網格由 tools/city 依 OpenStreetMap 預先產生，依區塊剔除；招牌、機車、路燈等細節只在靠近時顯示
 * - 分段載入（不卡住載入畫面）與自動降畫質（跑不順時逐級關閉效果）
 */
public final class FilamentCityRenderer implements CityViewport, Choreographer.FrameCallback {
    static {
        Gltfio.init();
        Utils.init();
    }

    private static final String[] ENV_PREFIX = {"day", "sunset", "night"};
    private static final float[] IBL_INTENSITY = {56000f, 50000f, 23000f};
    private static final float[] SUN_INTENSITY = {104000f, 102000f, 16000f};
    private static final float[] SHUTTER = {140f, 150f, 165f};
    private static final float[][] SUN_COLOR = {
        {1.0f, 0.95f, 0.86f},
        {1.0f, 0.62f, 0.34f},
        {0.58f, 0.72f, 1.0f}
    };
    // Light direction vectors (pointing FROM light TOWARD scene)
    private static final float[][] SUN_DIR = {
        {-0.48f, -0.78f, -0.40f},
        {0.82f, -0.26f, 0.51f},
        {-0.48f, -0.74f, 0.46f}
    };
    private static final float[] WINDOW_GLOW = {0.0f, 0.75f, 1.7f};
    private static final float[] WINDOW_LIT = {0.0f, 0.34f, 0.48f};
    private static final float[] SHOP_GLOW = {0.10f, 0.75f, 1.35f};
    private static final float[] SIGN_GLOW = {0.02f, 0.55f, 1.15f};
    private static final float[] LAMP_GLOW = {0.0f, 3.0f, 5.0f};
    private static final float[] BLOOM_STRENGTH = {0.10f, 0.18f, 0.26f};
    private static final float[] FOG_DENSITY = {0.00042f, 0.00060f, 0.00050f};
    private static final float[] FOG_DIST = {140f, 110f, 120f};
    private static final float[] WETNESS = {0.15f, 0.45f, 0.95f};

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
    private Material matFacade, matSolid, matGround, matSign, matLeaf, matPbr, matFx;
    private MaterialInstance miSolid, miGround, miSign, miLeaf, miWeb, miAnchorGlow, miRing, miDarkMetal;
    /** 順序與 tools/city/build_city.py 的材質代號對應：6、7 是店面與素牆，11 起是實拍外牆 */
    private static final String[] FACADES = {"shop", "blank",
        "p_mustard", "p_grey", "p_teal", "p_stone", "p_pink", "p_conc", "p_glass5", "p_cream", "p_hotel", "p_strip", "p_brick", "p_side"};   // p_ 開頭是台北街景實拍
    /** 每張外牆貼圖裡有幾格窗 x 幾層樓（夜間亮燈以此為單位），第三個數字 1 = 實拍 */
    private static final float[][] CELLS = {{4, 7, 1}, {5, 5, 1}, {8, 3, 1}, {10, 6, 1}, {4, 4, 1}, {4, 4, 1},
        {12, 4, 1}, {3, 4, 1}, {4, 5, 1}, {4, 12, 1}, {4, 4, 1}, {4, 4, 1}};
    /** 每張外牆貼圖涵蓋的寬、高與窗戶凹進去的深度（公尺） */
    private static final float[][] RELIEF = {{24f, 24.5f, 0.15f}, {22f, 17f, 0.3f}, {16.4f, 11.1f, 0.25f}, {36f, 21f, 0.3f}, {12.8f, 13.4f, 0.12f}, {12.8f, 13.4f, 0.12f},
        {16.2f, 14.8f, 0f}, {9.9f, 14f, 0.28f}, {14.4f, 17.5f, 0.5f}, {9.2f, 42f, 0.3f}, {12.8f, 13.4f, 0.16f}, {12.8f, 13.4f, 0.14f}};
    /** 近看的磚縫：0 沒有、1 丁掛、2 馬賽克、3 石材板（順序同 FACADES） */
    private static final float[] TILE = {3, 1, 1, 1, 3, 3, 2, 0, 0, 1, 1, 3, 0, 2};
    private static final int PHOTO0 = 2, MAT_LEAF = 23;
    private static final int MAT_SHOP = 0, MAT_SOLID = 8, MAT_GROUND = 9, MAT_SIGN = 10;
    private final MaterialInstance[] miFacade = new MaterialInstance[FACADES.length];

    private Texture texWhite, texFlatNrm;
    private final ArrayList<Texture> allTextures = new ArrayList<>();
    private final ArrayList<MaterialInstance> allMatInst = new ArrayList<>();
    private final HashSet<Integer> meshEntities = new HashSet<>();

    // Shared procedural geometry
    private BuiltMesh meshBox, meshCyl, meshCone, meshRing, meshScooter;
    private final ArrayList<BuiltMesh> cityMeshes = new ArrayList<>();
    private final ArrayList<Integer> cityEntities = new ArrayList<>();
    private final ArrayList<Integer> ringEntities = new ArrayList<>();
    private final ArrayList<Integer> particleEntities = new ArrayList<>();

    /** 只在靠近時顯示的細節區塊 */
    private static final class NearChunk { int ent; float x, z; boolean shown; }

    /** 480 公尺見方的城市區塊：靠近時載入精細版，平常只顯示遠景版 */
    private static final class Tile {
        int i, j;
        final ArrayList<Integer> lodEnts = new ArrayList<>(), ents = new ArrayList<>();
        final ArrayList<BuiltMesh> meshes = new ArrayList<>();
        final ArrayList<NearChunk> near = new ArrayList<>();
        ArrayList<CityTiles.Mesh> pending;      // 已讀好、等著分批上傳
        boolean requested, ready;
        long retryAt;
        float dist(float x, float z) {
            float dx = Math.max(0f, Math.max(i * CityTiles.SIZE - x, x - (i + 1) * CityTiles.SIZE));
            float dz = Math.max(0f, Math.max(j * CityTiles.SIZE - z, z - (j + 1) * CityTiles.SIZE));
            return (float) Math.hypot(dx, dz);
        }
    }
    private static final float TILE_LOAD = 300f, TILE_DROP = 480f;
    private final HashMap<String, Tile> tiles = new HashMap<>();
    private final ConcurrentLinkedQueue<Object[]> arrived = new ConcurrentLinkedQueue<>();
    private CityTiles tileSource;
    private int entHills, entTower;
    private final ArrayList<Integer> scooterEntities = new ArrayList<>();
    private FilamentInstance[] treeInsts;
    private float propX = 1e9f, propZ = 1e9f;

    // Web & FX dynamic entities
    private int entWebMain, entWebLeft, entWebRight, entWebAnchor;
    private int entHeli0, entHeli0Rotor, entHeli1, entHeli1Rotor;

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
    private final PedPool[] pedPools = new PedPool[10];

    // Static instanced prop assets
    private final ArrayList<FilamentAsset> allAssets = new ArrayList<>();

    private int pedStart = 0;
    private static final class PedBinding {
        int wait;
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

    /** 在背景執行緒先讀好的檔案與解碼好的圖片 */
    public static final class Preload {
        final HashMap<String, ByteBuffer> files = new HashMap<>();
        final HashMap<String, Bitmap> bitmaps = new HashMap<>();
        ArrayList<CityTiles.Mesh> lod;                // 全區簡化版
    }

    public static Preload preload(AssetManager am) throws IOException {
        Preload p = new Preload();
        for (String dir : new String[]{"models", "materials"}) {
            for (String f : am.list(dir)) p.files.put(dir + "/" + f, readDirect(am, dir + "/" + f));
        }
        p.lod = CityTiles.read(am, "lod");
        p.files.put("city/glyphs.bin", readDirect(am, "city/glyphs.bin"));
        for (String f : am.list("textures")) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inScaled = false;
            o.inPremultiplied = false;              // alpha 是玻璃遮罩，不是透明度
            try (InputStream is = am.open("textures/" + f)) { p.bitmaps.put("textures/" + f, BitmapFactory.decodeStream(is, null, o)); }
        }
        return p;
    }

    private Preload pre;
    private int quality;
    private int slowFrames, frameCount;
    private float frameSum;
    public interface QualityListener { void onQuality(int level); }
    public QualityListener qualityListener;
    public static final int STEPS = 8;

    /** 分段載入，讓載入畫面能持續更新 */
    public void loadStep(int i) {
        switch (i) {
            case 0: loadMaterialsAndTextures(); break;
            case 1: initSharedGeometryAndDynamicEntities(); setupLights(); break;
            case 2: initGltfPipeline(); loadHeroGlb(); break;
            case 3: loadVehicles(); break;
            case 4: loadPedestrians(); break;
            case 5: loadTrees(); break;
            case 6: loadCity(); break;
            default:
                rebuildCityScene();
                applyEnvironmentForLevel(world.level);
                applyQuality(quality);
                pre = null;
                loaded = true;
        }
    }

    private AerialMap aerial;             // 真實空拍影像（連線時才有）
    private boolean loaded = false;
    public boolean isLoaded() { return loaded; }

    public FilamentCityRenderer(Activity activity, SurfaceView surfaceView, CityWorld world, SoundEngine sound, Preload pre, int quality) {
        this.activity = activity;
        this.appContext = activity.getApplicationContext();
        this.assets = appContext.getAssets();
        this.surfaceView = surfaceView;
        this.world = world;
        this.sound = sound;
        this.pre = pre;
        this.quality = quality;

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
    }

    /** 0 = 全開；數字越大效果越少 */
    private void applyQuality(int q) {
        quality = q;
        View.MultiSampleAntiAliasingOptions msaa = view.getMultiSampleAntiAliasingOptions();
        msaa.enabled = q == 0;
        view.setMultiSampleAntiAliasingOptions(msaa);
        View.AmbientOcclusionOptions ao = view.getAmbientOcclusionOptions();
        ao.enabled = q <= 1;
        view.setAmbientOcclusionOptions(ao);
        View.BloomOptions bloom = view.getBloomOptions();
        bloom.enabled = q <= 2;
        view.setBloomOptions(bloom);
        View.DynamicResolutionOptions dr = view.getDynamicResolutionOptions();
        float scale = q <= 1 ? 1f : q == 2 ? 0.75f : 0.6f;
        dr.enabled = q >= 2;
        dr.homogeneousScaling = true;
        dr.minScale = scale;
        dr.maxScale = scale;
        dr.quality = View.QualityLevel.MEDIUM;
        view.setDynamicResolutionOptions(dr);
        view.setShadowingEnabled(q <= 2);
        propX = 1e9f;
    }

    private boolean autoQuality = true;
    /** 設定畫面：mode = -1 自動（太慢會自己降），0~3 固定 */
    public void setQuality(int mode, int level) {
        autoQuality = mode < 0;
        slowFrames = 0; frameSum = 0f; frameCount = 0;
        int q = mode < 0 ? level : mode;
        if (q != quality) applyQuality(q);
    }
    public void setAerial(boolean on) { aerialOn = on; if (aerial != null) aerial.setEnabled(on); }
    private boolean aerialOn = true;

    private float nearRange() { return quality == 0 ? 330f : quality == 1 ? 270f : quality == 2 ? 200f : 150f; }

    /** 連續一段時間低於約 40 fps 就降一級 */
    private void watchFrameRate(float rawDt) {
        if (!autoQuality || quality >= 3 || rawDt > 0.5f) return;
        frameSum += rawDt;
        if (++frameCount < 90) return;
        float avg = frameSum / frameCount;
        frameSum = 0f; frameCount = 0;
        slowFrames = avg > 0.0255f ? slowFrames + 1 : 0;
        if (slowFrames >= 2) {
            slowFrames = 0;
            applyQuality(quality + 1);
            if (qualityListener != null) qualityListener.onQuality(quality);
        }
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
        ao.quality = View.QualityLevel.LOW;
        ao.upsampling = View.QualityLevel.LOW;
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

        // ACES Filmic Tone Mapping
        colorGrading = new ColorGrading.Builder()
            .toneMapper(new ToneMapper.ACES())
            .whiteBalance(0.06f, 0.0f)
            .contrast(1.10f)
            .vibrance(1.02f)
            .saturation(1.0f)
            .build(engine);
        view.setColorGrading(colorGrading);

    }

    private void loadMaterialsAndTextures() {
        matFacade = loadMaterial("materials/tw_facade.filamat");
        matSolid = loadMaterial("materials/tw_solid.filamat");
        matGround = loadMaterial("materials/tw_ground.filamat");
        matSign = loadMaterial("materials/tw_sign.filamat");
        matLeaf = loadMaterial("materials/tw_leaf.filamat");
        matPbr = loadMaterial("materials/pbr_standard.filamat");
        matFx = loadMaterial("materials/emissive_fx.filamat");

        texWhite = createSolidTexture(255, 255, 255, Texture.InternalFormat.SRGB8_A8);
        texFlatNrm = createSolidTexture(128, 128, 255, Texture.InternalFormat.RGBA8);
        TextureSampler repS = makeSampler(TextureSampler.WrapMode.REPEAT);

        Texture front = loadTexture("textures/tw_front.webp", true);
        Texture grain = loadTexture("textures/ground.webp", false);
        for (int i = 0; i < FACADES.length; i++) {
            MaterialInstance mi = track(matFacade.createInstance());
            mi.setParameter("albedoMap", loadTexture("textures/tw_" + FACADES[i] + (i >= PHOTO0 ? ".webp" : ".png"), true), repS);
            float[] cl = i >= PHOTO0 ? CELLS[i - PHOTO0] : new float[]{4, 4, 0};
            mi.setParameter("cells", cl[0], cl[1], cl[2]);
            float[] rl = i >= PHOTO0 ? RELIEF[i - PHOTO0] : new float[]{1, 1, 0};
            mi.setParameter("relief", rl[0], rl[1], rl[2]);
            mi.setParameter("normalMap", loadTexture("textures/tw_" + FACADES[i] + "_nrm.jpg", false), repS);
            mi.setParameter("tile", TILE[i]);
            mi.setParameter("grain", grain, repS);
            mi.setParameter("frontMap", front, makeSampler(TextureSampler.WrapMode.CLAMP_TO_EDGE));
            miFacade[i] = mi;
        }
        miSolid = track(matSolid.createInstance());
        miSign = track(matSign.createInstance());
        miSign.setParameter("glyphMap", loadGlyphs(), makeSampler(TextureSampler.WrapMode.CLAMP_TO_EDGE));
        miGround = track(matGround.createInstance());
        miGround.setParameter("detail", grain, repS);
        miLeaf = track(matLeaf.createInstance());
        miLeaf.setParameter("albedoMap", loadTexture("textures/leaf.webp", true), makeSampler(TextureSampler.WrapMode.CLAMP_TO_EDGE));
        aerial = new AerialMap(appContext, assets, engine, miGround);
        aerial.setEnabled(aerialOn);

        miWeb = makeFx(0.92f, 0.96f, 1.0f, 1.0f, 2.2f);
        miAnchorGlow = makeFx(0.88f, 0.96f, 1.0f, 1.0f, 4.5f);
        miRing = makeFx(0.14f, 0.78f, 1.0f, 1.0f, 5.2f);
        miDarkMetal = makePbr(0.18f, 0.20f, 0.24f, 0.36f, 0.82f, 0.2f, null, null, 0f, 0f, 1f, 1f);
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

        // Patrol helicopters
        entHeli0 = createMeshEntity(meshBox, miDarkMetal, false, false);
        entHeli0Rotor = createMeshEntity(meshBox, miDarkMetal, false, false);
        entHeli1 = createMeshEntity(meshBox, miDarkMetal, false, false);
        entHeli1Rotor = createMeshEntity(meshBox, miDarkMetal, false, false);
        scene.addEntity(entHeli0); scene.addEntity(entHeli0Rotor);
        scene.addEntity(entHeli1); scene.addEntity(entHeli1Rotor);

        // Pre-allocate particle entities
        for (int i = 0; i < 72; i++) {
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
        so.constantBias = 0.01f;
        so.normalBias = 1.7f;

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

    private void loadVehicles() {
        String[] carFiles = {
            "models/car_sedan.glb", "models/car_taxi.glb", "models/car_suv.glb",
            "models/car_police.glb", "models/car_bus.glb", "models/car_truck.glb"
        };
        int[] carCaps = {12, 16, 12, 5, 5, 5};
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

    }

    private void loadPedestrians() {
        int pedCap = 6;
        for (int p = 0; p < pedPools.length; p++) {
            ByteBuffer buf = readAssetDirect("models/ped_" + p + ".glb");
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

    /** 路樹只放在玩家附近，走遠了就把樹移到前面去 */
    private void loadTrees() {
        ArrayList<FilamentInstance> list = new ArrayList<>();
        loadInstancedProp("models/tree.glb", 130, (inst, i, rng) -> {
            setTransformTRS(inst.getRoot(), 0f, -200f, 0f, 0f, 0.01f, 0.01f, 0.01f);
            list.add(inst);
        });
        treeInsts = list.toArray(new FilamentInstance[0]);
        buildFarTrees();
    }

    private final ArrayList<float[]> nearTrees = new ArrayList<>();

    /** 立體樹數量有限，更遠的行道樹改用兩片交叉的樹形貼圖，整條路才不會只有眼前有樹 */
    private static final int FAR_TREES = 1400;
    private static final float FAR_TREE_RANGE = 460f;
    private VertexBuffer farTreeVb;
    private int farTreeEnt;
    private final ByteBuffer[] farTreeBuf = new ByteBuffer[3];
    private int farTreeTurn;

    private void buildFarTrees() {
        farTreeVb = new VertexBuffer.Builder().vertexCount(FAR_TREES * 8).bufferCount(1)
            .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, 32)
            .attribute(VertexBuffer.VertexAttribute.TANGENTS, 0, VertexBuffer.AttributeType.SHORT4, 12, 32).normalized(VertexBuffer.VertexAttribute.TANGENTS)
            .attribute(VertexBuffer.VertexAttribute.UV0, 0, VertexBuffer.AttributeType.FLOAT2, 20, 32)
            .attribute(VertexBuffer.VertexAttribute.COLOR, 0, VertexBuffer.AttributeType.UBYTE4, 28, 32).normalized(VertexBuffer.VertexAttribute.COLOR)
            .build(engine);
        ShortBuffer idx = ByteBuffer.allocateDirect(FAR_TREES * 24).order(ByteOrder.nativeOrder()).asShortBuffer();
        for (int q = 0; q < FAR_TREES * 2; q++) for (int k : new int[]{0, 1, 2, 0, 2, 3}) idx.put((short) (q * 4 + k));
        idx.flip();
        IndexBuffer ib = new IndexBuffer.Builder().indexCount(FAR_TREES * 12).bufferType(IndexBuffer.Builder.IndexType.USHORT).build(engine);
        ib.setBuffer(engine, idx);
        for (int i = 0; i < farTreeBuf.length; i++) farTreeBuf[i] = ByteBuffer.allocateDirect(FAR_TREES * 256).order(ByteOrder.nativeOrder());
        farTreeVb.setBufferAt(engine, 0, farTreeBuf[0]);
        BuiltMesh m = new BuiltMesh(farTreeVb, ib, FAR_TREES * 12, new Box(0f, 0f, 0f, 9000f, 300f, 9000f));
        cityMeshes.add(m);
        farTreeEnt = createMeshEntity(m, miLeaf, false, false);
        scene.addEntity(farTreeEnt);
    }

    private void updateFarTrees(int from) {
        if (farTreeVb == null) return;
        ByteBuffer b = farTreeBuf[farTreeTurn++ % farTreeBuf.length];
        b.clear();
        for (int k = 0; k < FAR_TREES; k++) {
            float[] t = from + k < nearTrees.size() ? nearTrees.get(from + k) : null;
            float y = t == null ? 0f : world.map.ground(t[1], t[2]), a = t == null ? 0f : t[1] * 0.37f + t[2] * 0.13f;
            int shade = 200 + (t == null ? 0 : (int) (Math.abs(t[1] * 7f + t[2] * 3f) % 55f));
            for (int q = 0; q < 2; q++) for (int c = 0; c < 4; c++) {
                boolean right = c == 1 || c == 2, top = c > 1;
                float s = t == null ? 0f : t[3], w = (right ? 3.37f : -3.37f) * s, an = a + q * 1.5708f;
                b.putFloat(t == null ? 0f : t[1] + (float) Math.cos(an) * w).putFloat(t == null ? -300f : y + (top ? 8.41f * s : 0f)).putFloat(t == null ? 0f : t[2] + (float) Math.sin(an) * w);
                b.putShort((short) -23170).putShort((short) 0).putShort((short) 0).putShort((short) 23170);      // 法線朝上
                b.putFloat(right ? 0.497f : 0.003f).putFloat(top ? 0.003f : 0.997f);
                b.put((byte) shade).put((byte) shade).put((byte) shade).put((byte) 255);
            }
        }
        b.flip();
        farTreeVb.setBufferAt(engine, 0, b);
    }

    private void updateNearby() {
        streamTiles();
        // 遠山跟著鏡頭走（視為無限遠）；台北 101 方向正確、距離壓近，才不會被霧吃掉
        setTransformTRS(entHills, camX, 0f, camZ, 0f, 1f, 1f, 1f);
        float tx = CityWorld.T101_X - camX, tz = CityWorld.T101_Z - camZ, td = (float) Math.hypot(tx, tz), k = Math.min(1f, 1900f / td);
        setTransformTRS(entTower, camX + tx * k, 0f, camZ + tz * k, 0f, k * 1.25f, k * 1.25f, k * 1.25f);
        float dx = camX - propX, dz = camZ - propZ;
        if (dx * dx + dz * dz < 20f * 20f) return;
        propX = camX; propZ = camZ;
        float range = nearRange();
        for (Tile t : tiles.values()) if (t.ready) for (NearChunk c : t.near) {
            float cx = Math.max(0f, Math.abs(c.x - camX) - 120f), cz = Math.max(0f, Math.abs(c.z - camZ) - 120f);
            boolean show = cx * cx + cz * cz < range * range * 0.3f;
            if (show != c.shown) {
                c.shown = show;
                if (show) scene.addEntity(c.ent); else scene.removeEntity(c.ent);
            }
        }
        int n = 0;
        nearTrees.clear();
        for (float[] t : world.map.trees) {
            float ex = t[0] - camX, ez = t[1] - camZ, d = ex * ex + ez * ez;
            if (d < FAR_TREE_RANGE * FAR_TREE_RANGE) nearTrees.add(new float[]{d, t[0], t[1], t[2]});
        }
        Collections.sort(nearTrees, (a, b) -> Float.compare(a[0], b[0]));
        updateFarTrees(treeInsts.length);
        for (; n < treeInsts.length && n < nearTrees.size(); n++) {
            float[] t = nearTrees.get(n);
            setTransformTRS(treeInsts[n].getRoot(), t[1], world.map.ground(t[1], t[2]), t[2], (Math.abs(t[1] * 37f + t[2] * 13f)) % 360f, t[3], t[3], t[3]);
        }
        for (; n < treeInsts.length; n++) setTransformTRS(treeInsts[n].getRoot(), 0f, -200f, 0f, 0f, 0.01f, 0.01f, 0.01f);
    }

    /** 全區簡化版與遠景，再同步載入出發點附近的精細區塊 */
    private void loadCity() {
        for (CityTiles.Mesh m : pre.lod) {
            BuiltMesh b = upload(m);
            cityMeshes.add(b);
            if (m.kind == 4) { meshScooter = b; continue; }
            int ent = createMeshEntity(b, material(m.mat), false, false);
            scene.addEntity(ent);
            if (m.kind == 3) entHills = ent;
            else if (m.kind == 5) entTower = ent;
            else if (m.kind == 6) tile(m.ti, m.tj).lodEnts.add(ent);
        }
        for (int i = 0; i < 40; i++) {
            int e = createMeshEntity(meshScooter, miSolid, true, true);
            hideEntity(e);
            scene.addEntity(e);
            scooterEntities.add(e);
        }
        try {
            tileSource = new CityTiles(assets);
            for (Tile t : tiles.values()) {
                String name = CityTiles.name(t.i, t.j);
                if (t.dist(world.px, world.pz) > 60f || !tileSource.available.contains(name)) continue;
                t.requested = true;
                t.pending = CityTiles.read(assets, name);
                uploadTile(t, Integer.MAX_VALUE);
            }
        } catch (IOException e) { Log.e("City", "tiles", e); }
    }

    private Tile tile(int i, int j) {
        Tile t = tiles.get(CityTiles.name(i, j));
        if (t == null) { t = new Tile(); t.i = i; t.j = j; tiles.put(CityTiles.name(i, j), t); }
        return t;
    }

    private MaterialInstance material(int mat) {
        return mat == MAT_SOLID ? miSolid : mat == MAT_GROUND ? miGround : mat == MAT_SIGN ? miSign : mat == MAT_LEAF ? miLeaf : miFacade[mat < MAT_SOLID ? mat - 6 : mat - 9];
    }

    private BuiltMesh upload(CityTiles.Mesh m) {
        VertexBuffer vb = new VertexBuffer.Builder().vertexCount(m.vertexCount).bufferCount(1)
            .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, 32)
            .attribute(VertexBuffer.VertexAttribute.TANGENTS, 0, VertexBuffer.AttributeType.SHORT4, 12, 32).normalized(VertexBuffer.VertexAttribute.TANGENTS)
            .attribute(VertexBuffer.VertexAttribute.UV0, 0, VertexBuffer.AttributeType.FLOAT2, 20, 32)
            .attribute(VertexBuffer.VertexAttribute.COLOR, 0, VertexBuffer.AttributeType.UBYTE4, 28, 32).normalized(VertexBuffer.VertexAttribute.COLOR)
            .build(engine);
        vb.setBufferAt(engine, 0, m.vertices);
        IndexBuffer ib = new IndexBuffer.Builder().indexCount(m.indexCount).bufferType(IndexBuffer.Builder.IndexType.UINT).build(engine);
        ib.setBuffer(engine, m.indices);
        float[] b = m.box;
        return new BuiltMesh(vb, ib, m.indexCount, new Box((b[0] + b[3]) * 0.5f, (b[1] + b[4]) * 0.5f, (b[2] + b[5]) * 0.5f,
            Math.max(0.05f, (b[3] - b[0]) * 0.5f), Math.max(0.05f, (b[4] - b[1]) * 0.5f), Math.max(0.05f, (b[5] - b[2]) * 0.5f)));
    }

    /** 每一格最多上傳 budget 個網格，避免卡頓；全部好了才換掉遠景版 */
    private void uploadTile(Tile t, int budget) {
        while (budget-- > 0 && !t.pending.isEmpty()) {
            CityTiles.Mesh m = t.pending.remove(t.pending.size() - 1);
            BuiltMesh b = upload(m);
            t.meshes.add(b);
            int ent = createMeshEntity(b, material(m.mat), m.mat != MAT_GROUND && m.mat != MAT_SIGN, true);
            t.ents.add(ent);
            if (m.kind == 1) {
                NearChunk c = new NearChunk();
                c.ent = ent;
                c.x = (float) Math.floor((m.box[0] + m.box[3]) * 0.5f / 240f) * 240f + 120f;
                c.z = (float) Math.floor((m.box[2] + m.box[5]) * 0.5f / 240f) * 240f + 120f;
                t.near.add(c);
            }
        }
        if (!t.pending.isEmpty()) return;
        t.pending = null;
        t.ready = true;
        HashSet<Integer> near = new HashSet<>();
        for (NearChunk c : t.near) near.add(c.ent);
        for (int e : t.ents) if (!near.contains(e)) scene.addEntity(e);
        for (int e : t.lodEnts) scene.removeEntity(e);
        propX = 1e9f;                               // 重新判斷附近的招牌與機車
    }

    private void dropTile(Tile t) {
        for (int e : t.lodEnts) scene.addEntity(e);
        for (int e : t.ents) { destroyEntity(e); meshEntities.remove(e); }
        for (BuiltMesh m : t.meshes) m.destroy(engine);
        t.ents.clear(); t.meshes.clear(); t.near.clear();
        t.pending = null;
        t.requested = t.ready = false;
    }

    private void streamTiles() {
        if (tileSource == null) return;
        for (Object[] a; (a = arrived.poll()) != null; ) {
            Tile t = tiles.get((String) a[0]);
            @SuppressWarnings("unchecked") ArrayList<CityTiles.Mesh> m = (ArrayList<CityTiles.Mesh>) a[1];
            if (t == null || !t.requested || t.ready || t.pending != null) continue;
            if (m.isEmpty()) { t.requested = false; t.retryAt = System.nanoTime() + 3_000_000_000L; }      // 讀取失敗，稍後重試，不要擋住其他區塊
            else t.pending = m;
        }
        Tile want = null, up = null;
        float bw = TILE_LOAD, bu = 1e9f;
        boolean busy = false;
        for (Tile t : tiles.values()) {
            float d = t.dist(camX, camZ);
            if (t.requested && d > TILE_DROP && (t.ready || t.pending != null)) { dropTile(t); continue; }
            if (t.requested && !t.ready && t.pending == null) busy = true;
            if (t.pending != null && d < bu) { bu = d; up = t; }
            if (!t.requested && d < bw && System.nanoTime() > t.retryAt && tileSource.available.contains(CityTiles.name(t.i, t.j))) { bw = d; want = t; }
        }
        if (up != null) uploadTile(up, bu < 1f ? 12 : 2);      // 人就在這一塊裡面時優先補齊
        if (want != null && !busy) {
            want.requested = true;
            tileSource.request(CityTiles.name(want.i, want.j), (name, m) -> arrived.add(new Object[]{name, m}));
        }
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
    }

    private void destroyEntity(int ent) {
        scene.removeEntity(ent);
        engine.destroyEntity(ent);
        EntityManager.get().destroy(ent);
    }

    private void rebuildCityScene() {
        clearCityScene();
        heliX = world.px; heliZ = world.pz;
        // 高空光環
        for (int i = 0; i < 72; i++) {
            int re = createMeshEntity(meshRing, miRing, false, false);
            hideEntity(re);
            addCityEnt(re);
            ringEntities.add(re);
        }

        // 5. Bind cars & pedestrians to instanced GLB pools
        bindDynamicPools();
        needRebuildCity = false;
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
            if (c.type == CityWorld.VEH_SCOOTER) continue;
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
                    if ("Paint".equals(mi.getName()) || "Body".equals(mi.getName())) {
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
            int pIdx = i % pedPools.length;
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

        camera.setExposure(16f, 1f / SHUTTER[lv], 100f);      // 白天曝光多一點，像手機拍的街景
        // Update physical Sun/Moon light
        int sunInst = engine.getLightManager().getInstance(sunEntity);
        engine.getLightManager().setColor(sunInst, SUN_COLOR[lv][0], SUN_COLOR[lv][1], SUN_COLOR[lv][2]);
        engine.getLightManager().setIntensity(sunInst, SUN_INTENSITY[lv]);
        engine.getLightManager().setDirection(sunInst, SUN_DIR[lv][0], SUN_DIR[lv][1], SUN_DIR[lv][2]);

        // 霧、光暈、路面濕度與夜間燈光
        View.FogOptions fog = view.getFogOptions();
        fog.distance = FOG_DIST[lv];
        fog.density = FOG_DENSITY[lv];
        view.setFogOptions(fog);

        View.BloomOptions bloom = view.getBloomOptions();
        bloom.strength = BLOOM_STRENGTH[lv];
        view.setBloomOptions(bloom);

        miGround.setParameter("wet", WETNESS[lv]);
        miSolid.setParameter("glow", LAMP_GLOW[lv]);
        miSign.setParameter("glow", SIGN_GLOW[lv]);
        for (int i = 0; i < miFacade.length; i++) {
            miFacade[i].setParameter("glow", i == MAT_SHOP ? SHOP_GLOW[lv] : WINDOW_GLOW[lv]);
            miFacade[i].setParameter("litRatio", i == MAT_SHOP ? 2f : WINDOW_LIT[lv]);
        }
    }

    public void onResume() {
        if (!isRunning && !destroyed) {
            isRunning = true;
            if (aerial != null) aerial.setPaused(false);
            frameSum = 0f; frameCount = 0;
            lastNs = System.nanoTime();
            Choreographer.getInstance().postFrameCallback(this);
        }
    }

    public void onPause() {
        isRunning = false;
        if (aerial != null) aerial.setPaused(true);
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
        for (int ent : new int[]{sunEntity, policeLightRed, policeLightBlue, heroFillLight}) if (ent != 0) destroyEntity(ent);
        if (swapChain != null) { engine.destroySwapChain(swapChain); swapChain = null; }
        if (tileSource != null) tileSource.shutdown();
        for (Tile t : tiles.values()) for (BuiltMesh m : t.meshes) m.destroy(engine);
        tiles.clear();
        for (BuiltMesh m : cityMeshes) m.destroy(engine);
        cityMeshes.clear();
        if (assetLoader != null) {
            for (FilamentAsset a : allAssets) assetLoader.destroyAsset(a);
            allAssets.clear();
            resourceLoader.destroy();
            assetLoader.destroy();
            materialProvider.destroyMaterials();
            materialProvider.destroy();
        }
        if (curIbl != null) engine.destroyIndirectLight(curIbl);
        if (curIblTex != null) engine.destroyTexture(curIblTex);
        if (curSkybox != null) engine.destroySkybox(curSkybox);
        if (curSkyTex != null) engine.destroyTexture(curSkyTex);
        for (MaterialInstance mi : allMatInst) engine.destroyMaterialInstance(mi);
        allMatInst.clear();
        if (aerial != null) { aerial.stop(); aerial.destroyTextures(); }
        for (Texture t : allTextures) engine.destroyTexture(t);
        allTextures.clear();
        if (meshBox != null) meshBox.destroy(engine);
        if (meshCyl != null) meshCyl.destroy(engine);
        if (meshCone != null) meshCone.destroy(engine);
        if (meshRing != null) meshRing.destroy(engine);
        if (matFacade != null) engine.destroyMaterial(matFacade);
        if (matSolid != null) engine.destroyMaterial(matSolid);
        if (matSign != null) engine.destroyMaterial(matSign);
        if (matGround != null) engine.destroyMaterial(matGround);
        if (matPbr != null) engine.destroyMaterial(matPbr);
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

        float rawDt = (frameTimeNanos - lastNs) * 1e-9f;
        float dt = Math.min(0.05f, rawDt);
        if (dt < 0f) dt = 0.016f;
        lastNs = frameTimeNanos;

        if (!loaded || !uiHelper.isReadyToRender() || swapChain == null) return;
        watchFrameRate(rawDt);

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
            aerial.update(camX, camZ, rawDt);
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
            float a = world.titleYaw + (float) Math.sin(world.time * 0.25f) * 0.10f;
            float fx = (float) -Math.sin(a), fz = (float) -Math.cos(a);
            desX = world.px - fx * 3.7f; desY = world.py + 1.35f; desZ = world.pz - fz * 3.7f;
            lx = world.px + fx * 4f + fz * 1.75f * 2.08f;         // 主角放在畫面右側
            ly = world.py + 0.62f;
            lz = world.pz + fz * 4f - fx * 1.75f * 2.08f;
            desFov = 46f;
        } else {
            float dist = 7.4f + CityWorld.clamp(spd * 0.12f, 0f, 4.6f);
            desFov = 54f + CityWorld.clamp((spd - 14f) * 0.50f, 0f, 15f);
            float cp = (float) Math.cos(world.camPitch), sp = (float) Math.sin(world.camPitch);
            desX = world.px + (float) Math.sin(world.camYaw) * cp * dist;
            desY = Math.max(world.map.ground(world.px + (float) Math.sin(world.camYaw) * cp * dist, world.pz + (float) Math.cos(world.camYaw) * cp * dist) + 1.3f, world.py + Math.max(1.2f, sp * dist + 2.1f));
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
        // 鏡頭不要鑽進大樓裡
        float hy = world.py + 1.5f;
        float clip = world.cameraClip(world.px, hy, world.pz, camX, camY, camZ);
        if (clip < 1f) {
            camX = CityWorld.lerp(world.px, camX, clip);
            camY = CityWorld.lerp(hy, camY, clip);
            camZ = CityWorld.lerp(world.pz, camZ, clip);
        }
        camY = Math.max(camY, world.map.ground(camX, camZ) + 0.8f);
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
        camera.setProjection(curFov, aspect, 0.3, 9000.0, Camera.Fov.VERTICAL);
        Matrix.perspectiveM(projM, 0, curFov, (float) aspect, 0.3f, 9000f);
    }

    private void updateSceneDynamic(float dt, boolean isTitle, float spd) {
        TransformManager tm = engine.getTransformManager();
        updateNearby();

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
                yawDeg = (float) Math.toDegrees(world.titleYaw) + 35f;   // 側身面向鏡頭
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
        int si = 0;
        for (CityWorld.Car c : world.cars) {
            if (c.type != CityWorld.VEH_SCOOTER || si >= scooterEntities.size()) continue;
            setTransformTRS(scooterEntities.get(si++), c.x, c.y, c.z, (float) Math.toDegrees(c.heading), 1f, 1f, 1f);
        }
        for (; si < scooterEntities.size(); si++) hideEntity(scooterEntities.get(si));
        for (CarBinding cb : carBindings) {
            CityWorld.Car c = cb.car;
            VehiclePool vp = vehiclePools[cb.poolIdx];
            FilamentInstance inst = vp.instances[cb.instIdx];
            float dx = c.x - camX, dz = c.z - camZ;
            if (dx * dx + dz * dz > 230f * 230f) {
                setTransformTRS(inst.getRoot(), 0f, -200f, 0f, 0f, 0.01f, 0.01f, 0.01f);
                continue;
            }
            float ry = (float) Math.toDegrees(c.heading);
            setTransformWithRest(inst.getRoot(), vp.rootRestM, c.x, c.y, c.z, ry, 1f, 1f, 1f);

            // Spin all 4 real 3D wheel meshes
            float spinDeg = (float) Math.toDegrees(c.wheelSpin);
            for (int w = 0; w < 4 && dx * dx + dz * dz < 70f * 70f; w++) {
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
        int animBudget = quality <= 1 ? 4 : 2;
        pedStart = pedBindings.isEmpty() ? 0 : (pedStart + 5) % pedBindings.size();
        for (int pi = 0; pi < pedBindings.size(); pi++) {
            PedBinding pedBind = pedBindings.get((pi + pedStart) % pedBindings.size());
            CityWorld.Pedestrian ped = pedBind.ped;
            PedPool pp = pedPools[pedBind.poolIdx];
            FilamentInstance inst = pp.instances[pedBind.instIdx];
            float dx = ped.x - camX, dz = ped.z - camZ;
            if (dx * dx + dz * dz > 145f * 145f) {
                setTransformTRS(inst.getRoot(), 0f, -200f, 0f, 0f, 0.01f, 0.01f, 0.01f);
                continue;
            }
            float ry = (float) Math.toDegrees(Math.atan2(ped.dirX, ped.dirZ));
            float sc = ped.height / 1.66f;
            setTransformWithRest(inst.getRoot(), pp.rootRestM, ped.x, world.map.ground(ped.x, ped.z), ped.z, ry, sc, sc, sc);
            // applyAnimation() 每呼叫一次就會重算整個場景的座標，所以只讓附近的行人輪流更新
            Animator anim = pp.animators[pedBind.instIdx];
            boolean near = dx * dx + dz * dz < 45f * 45f;
            pedBind.wait++;
            if (near && animBudget > 0 && pedBind.wait >= 2 && anim != null && anim.getAnimationCount() > 0) {
                animBudget--;
                pedBind.wait = 0;
                float dur = Math.max(0.1f, anim.getAnimationDuration(0));
                float t = ped.pauseTimer > 0f ? 0f : ((ped.walkPhase / CityWorld.T2) * dur) % dur;
                anim.applyAnimation(0, t);
                anim.updateBoneMatrices();
            }
        }

        // 5. HoloRings
        int ringN = 0;                                  // 只顯示附近的光環
        for (CityWorld.HoloRing hr : world.rings) {
            if (ringN >= ringEntities.size()) break;
            if (hr.collected || Math.abs(hr.x - world.px) > 500f || Math.abs(hr.z - world.pz) > 500f) continue;
            Matrix.setIdentityM(tmpM, 0);
            Matrix.translateM(tmpM, 0, hr.x, hr.y + (float) Math.sin(world.time * 2.4f + hr.pulse) * 0.65f, hr.z);
            Matrix.rotateM(tmpM, 0, (float) Math.toDegrees(hr.rotY), 0f, 1f, 0f);
            Matrix.rotateM(tmpM, 0, world.time * 48f, 0f, 0f, 1f);
            int ti = tm.getInstance(ringEntities.get(ringN++));
            if (ti != 0) tm.setTransform(ti, tmpM);
        }
        for (int i = ringN; i < ringEntities.size(); i++) hideEntity(ringEntities.get(i));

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

    private float heliX, heliZ;

    private void updateHeli(int body, int rotor, float ang, float rad, float y, float yawOff) {
        float hx = heliX + (float) Math.cos(ang) * rad;
        float hz = heliZ + (float) Math.sin(ang) * rad;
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

    /** 招牌字型圖集：單色，寬高寫在檔頭 */
    private Texture loadGlyphs() {
        ByteBuffer b = pre.files.get("city/glyphs.bin");
        b.order(ByteOrder.BIG_ENDIAN);
        int w = b.getInt(0), h = b.getInt(4);
        b.position(8);
        Texture t = new Texture.Builder().width(w).height(h).levels(8).sampler(Texture.Sampler.SAMPLER_2D).format(Texture.InternalFormat.R8)
            .usage(Texture.Usage.DEFAULT | Texture.Usage.GEN_MIPMAPPABLE).build(engine);
        t.setImage(engine, 0, new Texture.PixelBufferDescriptor(b.slice().order(ByteOrder.nativeOrder()), Texture.Format.R, Texture.Type.UBYTE));
        t.generateMipmaps(engine);
        allTextures.add(t);
        return t;
    }

    private Texture loadTexture(String path, boolean srgb) {
        Bitmap bmp = pre.bitmaps.get(path);
        return bmp == null ? texWhite : uploadBitmap(bmp, srgb);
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

    private ByteBuffer readAssetDirect(String path) {
        ByteBuffer b = pre != null ? pre.files.get(path) : null;
        if (b != null) return b;
        try { return readDirect(assets, path); } catch (IOException e) { return null; }
    }

    private static ByteBuffer readDirect(AssetManager am, String path) throws IOException {
        try (InputStream is = am.open(path)) {
            ByteBuffer bb = ByteBuffer.allocateDirect(is.available()).order(ByteOrder.nativeOrder());
            byte[] tmp = new byte[65536];
            int n;
            while ((n = is.read(tmp)) != -1) bb.put(tmp, 0, n);
            bb.flip();
            return bb;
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
