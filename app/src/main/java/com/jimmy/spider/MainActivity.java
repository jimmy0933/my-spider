package com.jimmy.spider;

import android.app.Activity;
import android.content.SharedPreferences;
import android.opengl.GLSurfaceView;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.jimmy.spider.game.CityWorld;
import com.jimmy.spider.game.SoundEngine;
import com.jimmy.spider.gl.CityRenderer;
import com.jimmy.spider.ui.HudOverlayView;

import javax.microedition.khronos.egl.EGL10;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.egl.EGLDisplay;

/**
 * 原生 Android Activity：全螢幕 OpenGL ES 3.0（4x MSAA 抗鋸齒）+ 原生 HUD + AudioTrack 音效引擎。
 */
public class MainActivity extends Activity {
    private static final String PREFS = "spider3d_prefs";

    private GLSurfaceView glView;
    private CityWorld world;
    private CityRenderer renderer;
    private HudOverlayView hud;
    private SoundEngine sound;
    private SharedPreferences prefs;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);

        sound = new SoundEngine();
        sound.setMuted(prefs.getBoolean("mute", false));

        world = new CityWorld();
        for (int i = 0; i < 3; i++) {
            world.bestScore[i] = prefs.getInt("best_" + i, 0);
        }
        world.loadLevel(1); // 標題背景預設展示電影感夕陽摩天樓群
        world.mode = CityWorld.MODE_TITLE;

        renderer = new CityRenderer(this, world, sound);

        glView = new GLSurfaceView(this);
        glView.setEGLContextClientVersion(3);
        glView.setEGLConfigChooser(new MsaaConfigChooser());
        glView.setRenderer(renderer);
        glView.setRenderMode(GLSurfaceView.RENDERMODE_CONTINUOUSLY);

        hud = new HudOverlayView(this, world, renderer, new HudOverlayView.Actions() {
            @Override public void onStartLevel(int lv) {
                synchronized (world) {
                    world.loadLevel(lv);
                    world.mode = CityWorld.MODE_PLAY;
                }
                renderer.requestRebuildCity();
                hud.showToast(CityWorld.LV_NAME[lv] + " — 按住大樓或「擺盪」鍵射絲！", 3200);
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
        root.addView(glView, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(hud, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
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
        glView.onResume();
        sound.start();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (world != null && world.mode == CityWorld.MODE_PLAY) {
            synchronized (world) {
                world.releaseSwing(-1, false);
                world.mode = CityWorld.MODE_PAUSE;
            }
        }
        sound.stop();
        glView.onPause();
    }

    /** 優先啟用 4x MSAA 硬體抗鋸齒與 24-bit 深度緩衝，不支援時自動降級至標準 8888+24bit */
    private static final class MsaaConfigChooser implements GLSurfaceView.EGLConfigChooser {
        @Override
        public EGLConfig chooseConfig(EGL10 egl, EGLDisplay display) {
            int[][] specs = {
                {
                    EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8, EGL10.EGL_BLUE_SIZE, 8,
                    EGL10.EGL_DEPTH_SIZE, 24, EGL10.EGL_RENDERABLE_TYPE, 4,
                    EGL10.EGL_SAMPLE_BUFFERS, 1, EGL10.EGL_SAMPLES, 4, EGL10.EGL_NONE
                },
                {
                    EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8, EGL10.EGL_BLUE_SIZE, 8,
                    EGL10.EGL_DEPTH_SIZE, 24, EGL10.EGL_RENDERABLE_TYPE, 4, EGL10.EGL_NONE
                },
                {
                    EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8, EGL10.EGL_BLUE_SIZE, 8,
                    EGL10.EGL_DEPTH_SIZE, 16, EGL10.EGL_NONE
                }
            };
            int[] num = new int[1];
            EGLConfig[] configs = new EGLConfig[1];
            for (int[] spec : specs) {
                if (egl.eglChooseConfig(display, spec, configs, 1, num) && num[0] > 0 && configs[0] != null) {
                    return configs[0];
                }
            }
            throw new IllegalStateException("No compatible EGLConfig found");
        }
    }
}
