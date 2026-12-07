package com.junkbuildd.harmonik;

import android.Manifest;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.audiofx.Visualizer;
import android.graphics.Canvas;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.service.wallpaper.WallpaperService;
import android.view.SurfaceHolder;

/** Hareketli duvar kağıdı servisi: sahneyi ayrı bir iş parçacığında ~30 kare/sn çizer, görünmezken durur. */
public class HarmonikWallpaper extends WallpaperService {

    @Override
    public Engine onCreateEngine() {
        return new HarmonikEngine();
    }

    private class HarmonikEngine extends Engine implements SharedPreferences.OnSharedPreferenceChangeListener {
        private final Scene scene = new Scene();
        private HandlerThread thread;
        private Handler handler;
        private boolean visible = false;
        private long last = 0;
        private int fps = 30;
        private boolean wantAudio = false;
        private Visualizer viz;
        private String lastSong = null;
        private final Runnable tick = this::frame;

        @Override
        public void onCreate(SurfaceHolder holder) {
            super.onCreate(holder);
            thread = new HandlerThread("harmonik-render");
            thread.start();
            handler = new Handler(thread.getLooper());
            SharedPreferences sp = MainActivity.prefs(HarmonikWallpaper.this);
            sp.registerOnSharedPreferenceChangeListener(this);
            applyPrefs(sp);
            setOffsetNotificationsEnabled(true);
        }

        private void applyPrefs(SharedPreferences sp) {
            fps = sp.getBoolean(MainActivity.KEY_SMOOTH, true) ? 60 : 30;
            final String song = sp.getString(MainActivity.KEY_SONG, "all");
            wantAudio = MainActivity.SRC_PHONE.equals(sp.getString(MainActivity.KEY_SOURCE, MainActivity.SRC_PHONE)) && hasMic();
            final boolean audio = wantAudio;
            final Scene.Settings cfg = MainActivity.readSettings(sp);
            final boolean newSong = !song.equals(lastSong);
            lastSong = song;
            // ayar değişince parça baştan başlamasın; yalnızca parça seçimi değişince yeniden yükle
            handler.post(() -> { scene.setSettings(cfg); if (newSong) scene.setSongs(Songs.load(HarmonikWallpaper.this), song); scene.setAudioMode(audio); });
            if (visible) { if (wantAudio) startViz(); else stopViz(); }
        }

        private boolean hasMic() {
            return checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
        }

        /** Telefonun ses çıkışını (tüm uygulamalar) dinler; yalnızca görüntü için, hiçbir yere kaydedilmez. */
        private void startViz() {
            if (viz != null) return;
            try {
                final Visualizer v = new Visualizer(0);
                int[] range = Visualizer.getCaptureSizeRange();
                v.setCaptureSize(Math.min(1024, range[1]));
                final int n = v.getCaptureSize();
                final float rate = v.getSamplingRate() / 1000f;   // mHz → Hz
                final int kb = Scene.bandCount();
                final int[] lo = new int[kb], hi = new int[kb];
                for (int k = 0; k < kb; k++) {
                    lo[k] = Math.max(1, (int) Math.floor(Scene.bandEdge(k) * n / rate));
                    hi[k] = Math.max(lo[k] + 1, Math.min(n / 2, (int) Math.ceil(Scene.bandEdge(k + 1) * n / rate)));
                }
                v.setDataCaptureListener(new Visualizer.OnDataCaptureListener() {
                    @Override public void onWaveFormDataCapture(Visualizer vis, byte[] w, int sr) { }
                    @Override public void onFftDataCapture(Visualizer vis, byte[] fft, int sr) {
                        float[] e = new float[kb];
                        for (int k = 0; k < kb; k++) {
                            float sum = 0; int c = 0;
                            for (int b = lo[k]; b < hi[k] && 2 * b + 1 < fft.length; b++) {
                                float re = fft[2 * b], im = fft[2 * b + 1];
                                sum += (float) Math.sqrt(re * re + im * im); c++;
                            }
                            e[k] = c > 0 ? sum / c : 0;
                        }
                        scene.onAudio(e);
                    }
                }, Visualizer.getMaxCaptureRate(), false, true);
                v.setEnabled(true);
                viz = v;
            } catch (Throwable t) {
                viz = null;   // cihaz izin vermezse sessizce klasik parçalara dön
                handler.post(() -> scene.setAudioMode(false));
            }
        }

        private void stopViz() {
            if (viz == null) return;
            try { viz.setEnabled(false); viz.release(); } catch (Throwable ignored) { }
            viz = null;
        }

        @Override
        public void onSharedPreferenceChanged(SharedPreferences sp, String key) {
            applyPrefs(sp);
        }

        @Override
        public void onDestroy() {
            super.onDestroy();
            MainActivity.prefs(HarmonikWallpaper.this).unregisterOnSharedPreferenceChangeListener(this);
            stopViz();
            handler.removeCallbacksAndMessages(null);
            thread.quitSafely();
        }

        @Override
        public void onVisibilityChanged(boolean v) {
            visible = v;
            handler.removeCallbacks(tick);
            if (v) {
                if (wantAudio && hasMic()) startViz();
                last = SystemClock.uptimeMillis(); handler.post(tick);
            } else stopViz();   // görünmezken dinleme de durur
        }

        @Override
        public void onSurfaceChanged(SurfaceHolder holder, int format, int width, int height) {
            super.onSurfaceChanged(holder, format, width, height);
            handler.post(() -> scene.setSize(width, height));
            if (visible) { handler.removeCallbacks(tick); handler.post(tick); }
        }

        @Override
        public void onSurfaceDestroyed(SurfaceHolder holder) {
            super.onSurfaceDestroyed(holder);
            visible = false;
            handler.removeCallbacks(tick);
        }

        @Override
        public void onOffsetsChanged(float xOffset, float yOffset, float xStep, float yStep, int xPixels, int yPixels) {
            handler.post(() -> scene.setOffset(xOffset));
        }

        private void frame() {
            if (!visible) return;
            long now = SystemClock.uptimeMillis();
            float dt = Math.min(0.05f, (now - last) / 1000f);
            last = now;
            scene.update(dt);
            SurfaceHolder holder = getSurfaceHolder();
            Canvas c = null;
            try {
                c = Build.VERSION.SDK_INT >= 28 ? holder.getSurface().lockHardwareCanvas() : holder.lockCanvas();
                if (c != null) scene.draw(c);
            } catch (Exception ignored) {
                // yüzey o anda hazır değilse bu kareyi atla
            } finally {
                if (c != null) {
                    try {
                        if (Build.VERSION.SDK_INT >= 28) holder.getSurface().unlockCanvasAndPost(c);
                        else holder.unlockCanvasAndPost(c);
                    } catch (Exception ignored) { }
                }
            }
            long spent = SystemClock.uptimeMillis() - now;
            handler.postDelayed(tick, Math.max(1, 1000 / fps - spent));
        }
    }
}
