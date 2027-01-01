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
        for (int i = 0; i < 3; i++) {
            world.bestScore[i] = prefs.getInt("best_" + i, 0);
        }
        world.loadLevel(1); // 標題背景：夕陽下的中山區
        world.mode = CityWorld.MODE_TITLE;

        surfaceView = new SurfaceView(this);
        renderer = new FilamentCityRenderer(this, surfaceView, world, sound, pre, prefs.getInt("quality", 0));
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
                    world.loadLevel(lv);
                    world.mode = CityWorld.MODE_PLAY;
                }
                renderer.requestRebuildCity();
                hud.showToast(CityWorld.LV_NAME[lv] + "：按住「擺盪」鍵射絲，跟著箭頭找光環！", 3200);
            }
            @Override public void onGoHome() {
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
            }
            @Override public void onResumeGame() {
                synchronized (world) {
                    world.mode = CityWorld.MODE_PLAY;
                }
            }
            @Override public boolean isMuted() { return sound.isMuted(); }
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
