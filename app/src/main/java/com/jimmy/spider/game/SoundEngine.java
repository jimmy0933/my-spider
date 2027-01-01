package com.jimmy.spider.game;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;

import java.util.Random;

/**
 * 原生 Android AudioTrack 低延遲程式化音效引擎：
 * 動態高空風聲、射絲 THWIP、屋頂飛躍、放開彈射、落地衝擊與光環和弦。
 */
public final class SoundEngine {
    private static final int SAMPLE_RATE = 22050;
    private volatile boolean running = false;
    private volatile boolean muted = false;
    private volatile float targetWind = 0f;
    private Thread audioThread;

    // 簡易多音軌瞬態音效佇列
    private static final int MAX_VOICES = 8;
    private final Voice[] voices = new Voice[MAX_VOICES];
    private final Object lock = new Object();

    private static final class Voice {
        boolean active;
        boolean noise;
        float freqStart, freqEnd;
        float dur, elapsed;
        float vol;
        float phase;
    }

    public SoundEngine() {
        for (int i = 0; i < MAX_VOICES; i++) voices[i] = new Voice();
    }

    public void setMuted(boolean m) { this.muted = m; }
    public boolean isMuted() { return muted; }

    public void setWindSpeed(float speedMps, boolean active) {
        if (!active || muted) { targetWind = 0f; return; }
        float k = Math.max(0f, Math.min(1f, (speedMps - 8f) / 36f));
        targetWind = k * k * 0.22f;
    }

    public void playThwip() {
        addVoice(true, 2600, 700, 0.11f, 0.34f);
        addVoice(false, 1100, 320, 0.08f, 0.16f);
    }

    public void playZip() {
        addVoice(true, 3200, 1100, 0.14f, 0.34f);
        addVoice(false, 680, 1480, 0.13f, 0.16f);
    }

    public void playRelease() {
        addVoice(true, 900, 240, 0.20f, 0.22f);
        addVoice(false, 260, 460, 0.11f, 0.10f);
    }

    public void playJump() {
        addVoice(false, 190, 460, 0.12f, 0.15f);
        addVoice(true, 1100, 420, 0.08f, 0.12f);
    }

    public void playLand(float impact) {
        float v = Math.max(0.25f, Math.min(1.0f, impact));
        addVoice(false, 115, 42, 0.12f, 0.26f * v);
        addVoice(true, 450, 110, 0.09f, 0.20f * v);
    }

    public void playRing(int combo) {
        float base = (float) (523.0 * Math.pow(1.06, Math.min(combo, 12)));
        addVoice(false, base, base * 1.25f, 0.14f, 0.18f);
        addVoice(false, base * 1.5f, base * 2.0f, 0.18f, 0.14f);
    }

    public void playComplete() {
        addVoice(false, 523, 528, 0.28f, 0.16f);
        addVoice(false, 659, 665, 0.32f, 0.16f);
        addVoice(false, 784, 792, 0.36f, 0.16f);
        addVoice(false, 1046, 1055, 0.42f, 0.18f);
    }

    private void addVoice(boolean noise, float f0, float f1, float dur, float vol) {
        if (muted) return;
        synchronized (lock) {
            for (Voice v : voices) {
                if (!v.active) {
                    v.active = true;
                    v.noise = noise;
                    v.freqStart = f0;
                    v.freqEnd = f1;
                    v.dur = dur;
                    v.elapsed = 0f;
                    v.vol = vol;
                    v.phase = 0f;
                    return;
                }
            }
        }
    }

    public void start() {
        if (running) return;
        running = true;
        audioThread = new Thread(() -> {
            int minBuf = AudioTrack.getMinBufferSize(
                SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
            int bufSamples = Math.max(512, minBuf / 2);
            AudioTrack track = null;
            try {
                track = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build())
                    .setAudioFormat(new AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build())
                    .setBufferSizeInBytes(bufSamples * 2)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build();
                track.play();

                short[] pcm = new short[512];
                Random rng = new Random();
                float windLp = 0f, windCur = 0f;
                float dt = 1f / SAMPLE_RATE;

                while (running) {
                    for (int i = 0; i < pcm.length; i++) {
                        float sample = 0f;
                        // 連續高速風切聲
                        windCur += (targetWind - windCur) * 0.002f;
                        if (windCur > 0.0005f) {
                            float n = rng.nextFloat() * 2f - 1f;
                            windLp += (n - windLp) * (0.04f + windCur * 0.6f);
                            sample += windLp * windCur;
                        }
                        if (!muted) {
                            synchronized (lock) {
                                for (Voice v : voices) {
                                    if (!v.active) continue;
                                    float t = v.elapsed / v.dur;
                                    if (t >= 1f) { v.active = false; continue; }
                                    float env = (1f - t) * (1f - t);
                                    if (v.noise) {
                                        float n = rng.nextFloat() * 2f - 1f;
                                        sample += n * env * v.vol;
                                    } else {
                                        float f = v.freqStart + (v.freqEnd - v.freqStart) * t;
                                        v.phase += (float) (Math.PI * 2.0 * f * dt);
                                        sample += (float) Math.sin(v.phase) * env * v.vol;
                                    }
                                    v.elapsed += dt;
                                }
                            }
                        }
                        sample = Math.max(-0.95f, Math.min(0.95f, sample));
                        pcm[i] = (short) (sample * 32767f);
                    }
                    track.write(pcm, 0, pcm.length);
                }
            } catch (Throwable ignored) {
            } finally {
                if (track != null) {
                    try { track.stop(); track.release(); } catch (Throwable ignored) {}
                }
            }
        }, "SpiderAudio");
        audioThread.start();
    }

    public void stop() {
        running = false;
        if (audioThread != null) {
            try { audioThread.join(250); } catch (InterruptedException ignored) {}
            audioThread = null;
        }
    }
}
