package com.junkbuildd.harmonik;

import android.content.SharedPreferences;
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
            handler.post(() -> scene.setSongs(Songs.load(HarmonikWallpaper.this), song));
        }

        @Override
        public void onSharedPreferenceChanged(SharedPreferences sp, String key) {
            applyPrefs(sp);
        }

        @Override
        public void onDestroy() {
            super.onDestroy();
            MainActivity.prefs(HarmonikWallpaper.this).unregisterOnSharedPreferenceChangeListener(this);
            handler.removeCallbacksAndMessages(null);
            thread.quitSafely();
        }

        @Override
        public void onVisibilityChanged(boolean v) {
            visible = v;
            handler.removeCallbacks(tick);
            if (v) { last = SystemClock.uptimeMillis(); handler.post(tick); }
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
