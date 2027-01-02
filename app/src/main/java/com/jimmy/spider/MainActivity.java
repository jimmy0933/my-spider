package com.jimmy.spider;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.jimmy.spider.filament.FilamentCityRenderer;
import com.jimmy.spider.game.CityMap;
import com.jimmy.spider.game.CityWorld;
import com.jimmy.spider.game.SoundEngine;
import com.jimmy.spider.ui.HudOverlayView;
import com.jimmy.spider.ui.LoadingView;

import java.io.BufferedInputStream;
import java.io.DataInputStream;

/**
 * 原生 Android Activity：全螢幕 Google Filament 1.70.0 PBR 引擎（SurfaceView + 360° HDRI IBL + Real GLB）
 * + 原生 Canvas HUD + AudioTrack 音效引擎。
 */
public class MainActivity extends Activity {
    private static final String PREFS = "spider3d_prefs";

    private SurfaceView surfaceView;
    private CityWorld world;
    private FilamentCityRenderer renderer;
    private HudOverlayView hud;
    private SoundEngine sound;
    private SharedPreferences prefs;
    private LoadingView loading;
    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean resumed = false, destroyed = false;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);

        sound = new SoundEngine();
        sound.setMuted(prefs.getBoolean("mute", false));

        loading = new LoadingView(this);
        setContentView(loading);

        // 讀檔與解碼放在背景，載入畫面才不會卡住
        new Thread(() -> {
            try (DataInputStream in = new DataInputStream(new BufferedInputStream(getAssets().open("city/world.bin"), 1 << 16))) {
                CityMap map = CityMap.read(in);
                main.post(() -> loading.setProgress(0.2f));
                FilamentCityRenderer.Preload pre = FilamentCityRenderer.preload(getAssets());
                main.post(() -> { if (!destroyed) startEngine(map, pre); });
            } catch (Exception e) {
                Log.e("MainActivity", "load failed", e);
                main.post(() -> loading.setError());
            }
        }, "loader").start();
    }

    private void startEngine(CityMap map, FilamentCityRenderer.Preload pre) {
        world = new CityWorld(map);
        readSettings(map);
        for (int i = 0; i < 3; i++) {
            world.bestScore[i] = prefs.getInt("best_" + i, 0);
        }
        world.loadLevel(1); // 標題背景：夕陽下的中山區
        world.mode = CityWorld.MODE_TITLE;

        surfaceView = new SurfaceView(this);
        renderer = new FilamentCityRenderer(this, surfaceView, world, sound, pre, Math.max(0, qualityMode < 0 ? prefs.getInt("quality", 0) : qualityMode));
        renderer.setQuality(qualityMode, prefs.getInt("quality", 0));
        renderer.setAerial(prefs.getBoolean("aerial", true));
        renderer.qualityListener = q -> prefs.edit().putInt("quality", q).apply();
        loadStep(0);
    }

    private void loadStep(int i) {
        if (destroyed) return;
        if (i == FilamentCityRenderer.STEPS) { showGame(); return; }
        renderer.loadStep(i);
        loading.setProgress(0.4f + 0.6f * (i + 1) / FilamentCityRenderer.STEPS);
        main.postDelayed(() -> loadStep(i + 1), 20);
    }

    private void showGame() {
        hud = new HudOverlayView(this, world, renderer, new HudOverlayView.Actions() {
            @Override public void onStartLevel(int lv) {
                synchronized (world) {
                    startLevel(lv);
                    world.mode = CityWorld.MODE_PLAY;
                }
                renderer.requestRebuildCity();
                save();
                hud.showToast(CityWorld.LV_NAME[lv] + "：按住「擺盪」鍵射絲，跟著箭頭找光環！", 3200);
            }
            @Override public void onGoHome() {
                save();
                synchronized (world) {
                    world.loadLevel(1);
                    world.mode = CityWorld.MODE_TITLE;
                }
                renderer.requestRebuildCity();
            }
            @Override public void onToggleMute() {
                boolean m = !sound.isMuted();
                sound.setMuted(m);
                prefs.edit().putBoolean("mute", m).apply();
            }
            @Override public void onPauseGame() {
                synchronized (world) {
                    world.releaseSwing(-1, false);
                    world.mode = CityWorld.MODE_PAUSE;
                }
                save();
            }
            @Override public void onResumeGame() {
                synchronized (world) {
                    world.mode = CityWorld.MODE_PLAY;
                }
            }
            @Override public boolean isMuted() { return sound.isMuted(); }
            @Override public String continueLabel() { return saveLabel; }
            @Override public void onContinue() {
                boolean ok;
                synchronized (world) {
                    ok = world.restore(prefs.getString("save", ""));
                    if (!ok) startLevel(world.level);
                    world.mode = CityWorld.MODE_PLAY;
                }
                renderer.requestRebuildCity();
                hud.showToast(ok ? "歡迎回來！從上次的地方繼續" : "上次的進度讀不到，重新出發！", 2600);
            }
            @Override public String[][] settings() {
                return new String[][]{
                    {"起始位置", startText()},
                    {"畫面品質", QUALITY[qualityMode + 1]},
                    {"聲音", sound.isMuted() ? "關" : "開"},
                    {"空拍地面", prefs.getBoolean("aerial", true) ? "開（要連網路）" : "關"}};
            }
            @Override public void changeSetting(int row, int dir) {
                if (row == 0) {
                    int i = starts.indexOf(prefs.getString("start", ""));
                    prefs.edit().putString("start", starts.get((Math.max(0, i) + dir + starts.size()) % starts.size())).apply();
                } else if (row == 1) {
                    qualityMode = (qualityMode + 1 + dir + QUALITY.length) % QUALITY.length - 1;
                    prefs.edit().putInt("qualityMode", qualityMode).putInt("quality", 0).apply();    // 改回自動時重新從最高開始
                    renderer.setQuality(qualityMode, 0);
                } else if (row == 2) onToggleMute();
                else {
                    boolean on = !prefs.getBoolean("aerial", true);
                    prefs.edit().putBoolean("aerial", on).apply();
                    renderer.setAerial(on);
                }
            }
            @Override public void onSetStartHere() {
                String s;
                synchronized (world) { s = world.px + "," + world.py + "," + world.pz + "," + world.camYaw + "," + world.placeName.replace(',', ' '); }
                if (!starts.contains(CUSTOM)) starts.add(1, CUSTOM);
                prefs.edit().putString("startHere", s).putString("start", CUSTOM).apply();
                hud.showToast("已經把這裡設成出發地點", 2200);
            }
            @Override public void onClearSave() {
                prefs.edit().remove("save").remove("best_0").remove("best_1").remove("best_2").apply();
                for (int i = 0; i < 3; i++) world.bestScore[i] = 0;
                saveLabel = null;
            }
        });

        world.listener = new CityWorld.Listener() {
            @Override public void onToast(String msg, int ms) { hud.showToast(msg, ms); }
            @Override public void onMissionComplete() {
                prefs.edit().putInt("best_" + world.level, world.bestScore[world.level]).apply();
                world.mode = CityWorld.MODE_END;
                hud.postInvalidate();
            }
            @Override public void onSfxThwip() { sound.playThwip(); }
            @Override public void onSfxZip() { sound.playZip(); }
            @Override public void onSfxRelease() { sound.playRelease(); }
            @Override public void onSfxJump() { sound.playJump(); }
            @Override public void onSfxLand(float impact) { sound.playLand(impact); }
            @Override public void onSfxRing(int combo) { sound.playRing(combo); }
            @Override public void onSfxComplete() { sound.playComplete(); }
        };

        renderer.frameCallback = (spd, alt, rings, goal, score, combo, hasZip, zx, zy) ->
            hud.updateTelemetry(spd, alt, rings, goal, score, combo, hasZip, zx, zy);

        FrameLayout root = new FrameLayout(this);
        root.addView(surfaceView, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(hud, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
        loading = null;
        if (resumed) renderer.onResume();
        main.postDelayed(autoSave, 10000);
    }

    // ---- 設定與存檔（都放在 SharedPreferences，關掉 App 也不會不見）----
    private static final String CUSTOM = "*here";       // 「把這裡設成起點」存的自訂位置
    private static final String[] QUALITY = {"自動", "最高", "高", "中", "省電"};
    private static final String[] LANDMARKS = {"奇異鳥美語松江校", "台北老爺大酒店", "台北晶華酒店", "圓山大飯店", "行天宮", "美麗華百樂園", "台北大倉久和大飯店",
        "臺北市立美術館", "台北萬豪酒店", "臺北轉運站", "微風廣場", "兄弟飯店", "長春市場", "中山區行政中心"};
    private final java.util.ArrayList<String> starts = new java.util.ArrayList<>();
    private int qualityMode = -1;                        // -1 自動
    private String saveLabel;                            // null = 沒有存檔
    private final Runnable autoSave = new Runnable() {
        @Override public void run() {
            if (destroyed) return;
            if (resumed && world.mode == CityWorld.MODE_PLAY) save();
            main.postDelayed(this, 10000);
        }
    };

    private void readSettings(CityMap map) {
        qualityMode = Math.max(-1, Math.min(3, prefs.getInt("qualityMode", -1)));
        starts.add("");
        if (prefs.contains("startHere")) starts.add(CUSTOM);
        for (String n : LANDMARKS) if (map.find(n) != null) starts.add(n);
        if (!starts.contains(prefs.getString("start", ""))) prefs.edit().remove("start").apply();
        saveLabel = label(prefs.getString("save", null));
    }

    private String startText() {
        String s = prefs.getString("start", "");
        if (s.isEmpty()) return "時春詠園（預設）";
        if (!s.equals(CUSTOM)) return s;
        String[] q = prefs.getString("startHere", "").split(",", -1);
        return "我的地點" + (q.length > 4 && !q[4].isEmpty() ? "（" + q[4] + "）" : "");
    }

    private void startLevel(int lv) {
        String s = prefs.getString("start", "");
        world.loadLevel(lv, s.isEmpty() || s.equals(CUSTOM) ? null : s);
        if (!s.equals(CUSTOM)) return;
        try {
            String[] q = prefs.getString("startHere", "").split(",", -1);
            world.placeAt(Float.parseFloat(q[0]), Float.parseFloat(q[1]), Float.parseFloat(q[2]), Float.parseFloat(q[3]), 0.16f);
        } catch (RuntimeException ignored) { }          // 讀不到就留在預設地點
    }

    private void save() {
        if (world == null || world.mode == CityWorld.MODE_TITLE) return;
        String s;
        synchronized (world) { s = world.save(); }
        prefs.edit().putString("save", s).apply();
        saveLabel = label(s);
    }

    private static String label(String s) {
        if (s == null) return null;
        try {
            String[] q = s.split(",", -1);
            return CityWorld.LV_NAME[Integer.parseInt(q[0])] + (q[10].isEmpty() ? "" : "・" + q[10]) + "・光環 " + q[7];
        } catch (RuntimeException e) { return null; }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        if (renderer != null && renderer.isLoaded()) renderer.onResume();
        sound.start();
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumed = false;
        if (world != null && world.mode == CityWorld.MODE_PLAY) {
            synchronized (world) {
                world.releaseSwing(-1, false);
                world.mode = CityWorld.MODE_PAUSE;
            }
        }
        save();
        sound.stop();
        if (renderer != null) renderer.onPause();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        destroyed = true;
        if (renderer != null) {
            renderer.destroy();
            renderer = null;
        }
    }
}
