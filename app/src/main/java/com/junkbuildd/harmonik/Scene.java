package com.junkbuildd.harmonik;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Shader;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Harmonik sahnesi: altın açı spiraline dizili toplar, notalara göre zıplar.
 * Duran toplar tam siyah (AMOLED pikselleri kapalı); yalnızca zıplayanlar ve ışıklarının
 * aydınlattığı komşuları görünür. 3D sahne elle perspektif izdüşümüyle Canvas'a çizilir.
 */
public final class Scene {

    // --- toplar
    private static final int N = 300;
    private static final float R = 1f, H = 0.95f;
    private final float[] bx = new float[N], bz = new float[N], ang = new float[N];
    private final float[] y = new float[N], amt = new float[N], hue = new float[N], br = new float[N];
    private final float[] lr = new float[N], lg = new float[N], lb = new float[N];
    private final float rad = 0.78f * R / (float) Math.sqrt(N);

    // --- parça ve zamanlama
    private List<Songs.Song> songs = new ArrayList<>();
    private String songPref = "all";
    private int songIdx = 0, pos = 0;
    private float songT = -0.5f, gapLeft = 0f;
    private final Map<Integer, int[]> bandOf = new HashMap<>();
    private final Map<Integer, Integer> hitCount = new HashMap<>();

    // --- etkiler
    private static final class Arc { int[] balls; float t0, rd, amp, hue, br; boolean landed; }
    private static final class Glow { float x, z, t = -99, s, hue; }
    private static final class Ripple { float x, z, t = -99, s, hue, dur, maxR, sat; }
    private final ArrayList<Arc> arcs = new ArrayList<>();
    private final Glow[] glows = new Glow[96];
    private final Ripple[] ripples = new Ripple[48];
    private int gNext = 0, rNext = 0;
    private static final int TN = 900;
    private final float[] tx = new float[TN], ty = new float[TN], tz = new float[TN], tBorn = new float[TN];
    private final int[] tCol = new int[TN];
    private int tNext = 0;

    private float clk = 0f, spin = 0f;

    // --- ayarlar (uygulamadaki Ayarlar bölümünden)
    public static final class Settings {
        public String color = "note";     // note | ring | gold
        public boolean trail = true, ripple = true, refl = true;
        public float sens = 1.35f;        // müzik hassasiyeti: düşük 1.6, orta 1.35, yüksek 1.15
        public float bright = 1f;         // parlaklık çarpanı
        public float spinSpeed = 0.25f;   // diskin dönüş hızı
        public float pos = 0.56f;         // diskin ekrandaki dikey yeri
        public long latencyMs = 90;       // ses gecikmesi: hoparlör 90, kablolu kulaklık 40, Bluetooth 260
    }
    private Settings cfg = new Settings();
    private final float[] ringHue = new float[N];
    public void setSettings(Settings s) { cfg = s; }

    private float pickHue(float musical, int ball) {
        if ("ring".equals(cfg.color)) return ringHue[ball];
        if ("gold".equals(cfg.color)) return 0.11f;
        return musical;
    }

    // --- telefonda çalan müziğe tepki (Visualizer FFT): frekans bantları → halkalar
    private boolean audioMode = false;
    private static final int K = 20;
    private final int[][] audioBand = new int[K][];
    private final float[] bandHue = new float[K], bandAvg = new float[K], bandLast = new float[K];
    private final int[] bandCount = new int[K];
    // spektrum: her halkanın yüksekliği kendi frekans bandının o anki gücünü izler (müzik değişince desen değişir)
    private final int[] ballBand = new int[N];
    private final float[] specT = new float[K], specS = new float[K], peak = new float[K];
    private float gPeak = 1e-3f, flash = 0f;
    // spektrum akışı: merkez = şimdi, dışa doğru = geçmiş; açı = frekans (aynalı)
    private static final int HIST = 48;
    private final float[][] hist = new float[HIST][K];
    private int histHead = 0;
    private final float[] ballR = new float[N];
    private float audioLevel = 0f;

    // --- kamera
    private int W = 1080, Ht = 2400;
    private float xOffset = 0.5f;
    private float cx, cy, focal;
    private final float[] cR = new float[3], cU = new float[3], cF = new float[3], cP = new float[3];

    // --- çizim araçları
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint add = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private Integer[] order = new Integer[N];
    private final float[] sx = new float[N], sy = new float[N], sz = new float[N];

    public Scene() {
        for (int i = 0; i < N; i++) {
            double a = i * 2.399963229728653;
            float u = (float) Math.sqrt((i + 0.5) / N), r = R * u;
            bx[i] = (float) Math.cos(a) * r;
            bz[i] = (float) Math.sin(a) * r;
            ang[i] = (float) ((a % (Math.PI * 2)) / (Math.PI * 2));
            hue[i] = (0.95f - 0.47f * u + 1f) % 1f;
            ringHue[i] = hue[i];
            ballR[i] = u;
            br[i] = 1f;
            order[i] = i;
        }
        for (int i = 0; i < glows.length; i++) glows[i] = new Glow();
        for (int i = 0; i < ripples.length; i++) ripples[i] = new Ripple();
        Arrays.fill(tBorn, -99f);
        // ses bantları: kalın sesler dış halkalarda, ince sesler merkezde
        for (int k = 0; k < K; k++) {
            int i0 = (int) ((float) (K - 1 - k) / K * N), i1 = (int) ((float) (K - k) / K * N);
            List<Integer> L = new ArrayList<>();
            for (int i = i0; i < i1; i++) L.add(i);
            L.sort((a, b) -> Float.compare(ang[a], ang[b]));
            audioBand[k] = new int[L.size()];
            for (int q = 0; q < L.size(); q++) { audioBand[k][q] = L.get(q); ballBand[L.get(q)] = k; }
            double f = bandCenter(k);
            int midi = (int) Math.round(69 + 12 * Math.log(f / 440.0) / Math.log(2));
            bandHue[k] = noteHue(midi);
            bandLast[k] = -9f;
        }
        add.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.ADD));
        line.setStyle(Paint.Style.STROKE);
        line.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.ADD));
    }

    public void setSongs(List<Songs.Song> list, String pref) {
        songs = list;
        songPref = pref == null ? "all" : pref;
        songIdx = 0;
        if (!"all".equals(songPref)) {
            for (int i = 0; i < songs.size(); i++) if (songs.get(i).id.equals(songPref)) songIdx = i;
        }
        startSong();
    }

    public void setSize(int w, int h) { W = w; Ht = h; }

    public void setAudioMode(boolean on) {
        if (audioMode == on) return;
        audioMode = on;
        arcs.clear();
        Arrays.fill(bandAvg, 0f);
        if (!on) startSong();
    }

    /**
     * FFT kutularını K banda böler: her bandın en az bir kendine ait kutusu olur
     * (bas tarafında bantlar aynı kutuyu paylaşıp aynı hareketi yapmasın), üstü logaritmik.
     */
    public static void bandBins(int n, float rate, int[] lo, int[] hi, float[] center) {
        int maxBin = Math.max(K + 1, Math.min(n / 2 - 1, Math.round(9000f * n / rate)));
        int prev = 1;
        for (int k = 0; k < K; k++) {
            int end = (int) Math.round(Math.pow(maxBin, (double) (k + 1) / K));
            end = Math.max(prev + 1, Math.min(end, maxBin - (K - 1 - k)));
            lo[k] = prev; hi[k] = end;
            center[k] = (float) (((prev + end - 1) * 0.5 + 0.5) * rate / n);
            prev = end;
        }
    }

    public void setBandFreqs(float[] center) {
        for (int k = 0; k < K; k++) {
            int midi = (int) Math.round(69 + 12 * Math.log(Math.max(30f, center[k]) / 440.0) / Math.log(2));
            bandHue[k] = noteHue(midi);
        }
    }

    /** Bant sınırları: 55 Hz – 7 kHz arası logaritmik. */
    public static double bandEdge(int k) { return 55.0 * Math.pow(7000.0 / 55.0, (double) k / K); }
    private static double bandCenter(int k) { return Math.sqrt(bandEdge(k) * bandEdge(k + 1)); }
    public static int bandCount() { return K; }

    // --- ritim çözümlemesi: ani artışlar (spektral akı) uyarlanır eşikle yakalanır
    private final float[] prevE = new float[K], fMean = new float[K], fVar = new float[K];
    private float bassMean = 0f, bassVar = 0.01f, hiMean = 0f, hiVar = 0.01f, lastBeat = -9f, lastHi = -9f;
    private int beatCount = 0;
    private final java.util.ArrayDeque<float[]> q = new java.util.ArrayDeque<>();
    private final java.util.ArrayDeque<Long> qt = new java.util.ArrayDeque<>();

    /** Visualizer iş parçacığından gelir: her bandın o anki enerjisi. */
    public void onAudio(float[] energies) {
        synchronized (q) {
            q.add(energies);
            qt.add(android.os.SystemClock.uptimeMillis());
            while (q.size() > 40) { q.poll(); qt.poll(); }
        }
    }

    /** Visualizer sesi hoparlörden önce yakalar: kareleri ayardaki gecikme kadar bekletip işle. */
    private void processAudio() {
        long now = android.os.SystemClock.uptimeMillis();
        while (true) {
            float[] e;
            synchronized (q) {
                Long t0 = qt.peek();
                if (t0 == null || now - t0 < cfg.latencyMs) return;
                qt.poll();
                e = q.poll();
            }
            analyze(e);
        }
    }

    private void analyze(float[] e) {
        float total = 0;
        for (float v : e) total += v;
        audioLevel = audioLevel * 0.92f + total / K * 0.08f;
        if (total < 1e-4f) { Arrays.fill(prevE, 0f); Arrays.fill(specT, 0f); return; }   // sessizlik: toplar karanlıkta dinlenir
        // otomatik kazanç: her bant kendi son tepesine ve genel tepeye göre ölçeklenir (sessiz şarkılar da oynar)
        float mx = 0;
        for (float v : e) mx = Math.max(mx, v);
        gPeak = Math.max(gPeak * 0.996f, mx);
        // Winamp gibi desibel ölçeği: bantlar birbirine göre gerçek güçlerini korur
        for (int k = 0; k < K; k++) {
            float db = 20f * (float) Math.log10(Math.max(1e-4f, e[k] / gPeak));
            specT[k] = Math.max(0f, Math.min(1f, (db + 30f) / 30f));
        }
        histHead = (histHead + 1) % HIST;
        System.arraycopy(specT, 0, hist[histHead], 0, K);
        float thr = cfg.sens * 1.3f;
        float[] z = new float[K];
        float bass = 0, high = 0;
        for (int k = 0; k < K; k++) {
            float flux = Math.max(0f, e[k] - prevE[k]);
            prevE[k] = e[k];
            float m = fMean[k], sd = (float) Math.sqrt(fVar[k]) + 1e-3f;
            z[k] = (flux - m) / sd;
            fMean[k] = m * 0.95f + flux * 0.05f;
            fVar[k] = fVar[k] * 0.95f + (flux - m) * (flux - m) * 0.05f;
            if (k < 5) bass += flux;
            if (k >= 13) high += flux;
        }
        // vuruş (davul, bas): dış halkadan eşit aralıklı toplar birlikte kalkar + merkezden nabız
        float zb = (bass - bassMean) / ((float) Math.sqrt(bassVar) + 1e-3f);
        bassMean = bassMean * 0.95f + bass * 0.05f;
        bassVar = bassVar * 0.95f + (bass - bassMean) * (bass - bassMean) * 0.05f;
        if (zb > thr && clk - lastBeat > 0.22f) { fireBeat(Math.min(1f, 0.35f + (zb - thr) / (thr * 2f))); lastBeat = clk; }
        // ince vuruş (zil, trampet): merkezde küçük sıçrayışlar
        float zh = (high - hiMean) / ((float) Math.sqrt(hiVar) + 1e-3f);
        hiMean = hiMean * 0.95f + high * 0.05f;
        hiVar = hiVar * 0.95f + (high - hiMean) * (high - hiMean) * 0.05f;
        if (zh > thr + 0.3f && clk - lastHi > 0.16f) { fireHigh(Math.min(1f, 0.3f + (zh - thr) / (thr * 2f))); lastHi = clk; }
    }

    private void fireBeat(float s) {
        // dış üç bandın topları: açıya göre sırala, 6 tanesini eşit aralıkla seç, her vuruşta biraz döndür
        int total = audioBand[0].length + audioBand[1].length + audioBand[2].length;
        int[] all = new int[total];
        int p = 0;
        for (int k = 0; k < 3; k++) for (int b : audioBand[k]) all[p++] = b;
        Integer[] boxed = new Integer[total];
        for (int i = 0; i < total; i++) boxed[i] = all[i];
        Arrays.sort(boxed, (a, b) -> Float.compare(ang[a], ang[b]));
        int cnt = 4 + Math.round(4 * s);
        float off = (beatCount++ * 0.618034f) % 1f;
        Arc a = new Arc();
        a.balls = new int[cnt];
        for (int i = 0; i < cnt; i++) a.balls[i] = boxed[(int) (((off + (float) i / cnt) % 1f) * total) % total];
        a.rd = 0.42f + 0.25f * s;
        a.amp = 0.3f + 0.45f * s;
        a.t0 = clk;
        a.hue = pickHue(bandHue[1] + (beatCount % 4) * 0.08f, a.balls[0]);
        a.br = 0.6f + 0.6f * s;
        arcs.add(a);
        if (cfg.ripple) spawnRipple(0, 0, a.hue, 0.45f * s, 0.8f, 1.25f, 0.6f);
        flash = Math.max(flash, 0.35f + 0.5f * s);   // vuruşta bütün disk bir an aydınlanır
        while (arcs.size() > 160) arcs.remove(0);
    }

    private void fireHigh(float s) {
        for (int n = 0; n < 2; n++) fireBand(K - 1 - n * 2 - (beatCount % 2), s * 0.8f);
    }

    private void fireBand(int k, float strength) {
        int[] L = audioBand[k];
        if (L.length == 0) return;
        Arc a = new Arc();
        a.balls = new int[]{L[bandCount[k]++ % L.length]};   // bandın halkasında sırayla bir top
        a.rd = 0.4f + 0.5f * strength;
        a.amp = (0.22f + 0.45f * strength) * 0.9f;
        a.t0 = clk;
        a.hue = pickHue(bandHue[k], a.balls[0]);
        a.br = 0.5f + 0.65f * strength;
        arcs.add(a);
        while (arcs.size() > 160) arcs.remove(0);
    }

    public void setOffset(float x) { xOffset = x; }

    // ---------------------------------------------------------------- zamanlama
    private Songs.Song cur() { return songs.isEmpty() ? null : songs.get(songIdx % songs.size()); }

    private void startSong() {
        pos = 0; songT = -0.6f; gapLeft = 0f;
        arcs.clear(); hitCount.clear();
        assignBands();
    }

    /** Parçanın farklı notalarını halkalara dağıt: kalın notalar kenarda, tizler merkezde. */
    private void assignBands() {
        bandOf.clear();
        Songs.Song s = cur();
        if (s == null) return;
        java.util.TreeSet<Integer> set = new java.util.TreeSet<>(java.util.Collections.reverseOrder());
        for (Songs.Event e : s.events) for (int m : e.midi) set.add(m);
        Integer[] ps = set.toArray(new Integer[0]);
        int K = ps.length;
        List<List<Integer>> lists = new ArrayList<>();
        for (int k = 0; k < K; k++) lists.add(new ArrayList<>());
        for (int i = 0; i < N; i++) lists.get(Math.min(K - 1, (int) ((float) i / N * K))).add(i);
        for (int k = 0; k < K; k++) {
            List<Integer> L = lists.get(k);
            L.sort((a, b) -> Float.compare(ang[a], ang[b]));
            int[] arr = new int[L.size()];
            for (int q = 0; q < arr.length; q++) arr[q] = L.get(q);
            bandOf.put(ps[k], arr);
        }
    }

    private static float noteHue(int m) {
        int pc = ((m % 12) + 12) % 12;
        return ((pc * 7) % 12) / 12f;   // beşliler çemberi: akorlar uyumlu renk grupları olur
    }

    private void playEvent(Songs.Event e, boolean last) {
        if (pos == 0 && cfg.ripple) spawnRipple(0, 0, 0.58f, 0.9f, 2.6f, 1.35f, 0.35f);   // açılış dalgası
        for (int k = 0; k < e.midi.length; k++) {
            int m = e.midi[k];
            int[] L = bandOf.get(m);
            if (L == null || L.length == 0) continue;
            int c = hitCount.containsKey(m) ? hitCount.get(m) : 0;
            hitCount.put(m, c + 1);
            Arc a = new Arc();
            a.balls = last ? L : new int[]{L[c % L.length]};   // nota başına 1 top; halkada sırayla döner
            float dur = e.dur[k], v = e.vel[k];
            a.rd = last ? 2.8f : Math.min(2.2f, Math.max(0.38f, 0.32f + dur * 0.55f));
            a.amp = (last ? 0.75f : 0.22f + v * 0.45f) * (0.75f + 0.45f * Math.min(1f, dur / 1.4f));
            a.t0 = clk;
            a.hue = pickHue(noteHue(m), a.balls[0]);
            a.br = 0.5f + 0.65f * v;
            arcs.add(a);
        }
        while (arcs.size() > 160) arcs.remove(0);
    }

    // ---------------------------------------------------------------- etkiler
    private void spawnGlow(float x, float z, float hue, float s) {
        Glow g = glows[gNext]; gNext = (gNext + 1) % glows.length;
        g.x = x; g.z = z; g.t = clk; g.s = s; g.hue = hue;
    }

    private void spawnRipple(float x, float z, float hue, float s, float dur, float maxR, float sat) {
        Ripple r = ripples[rNext]; rNext = (rNext + 1) % ripples.length;
        r.x = x; r.z = z; r.t = clk; r.hue = hue; r.s = s; r.dur = dur; r.maxR = maxR; r.sat = sat;
    }

    // ---------------------------------------------------------------- güncelleme
    public void update(float dt) {
        clk += dt;
        spin += dt * cfg.spinSpeed;
        Songs.Song s = audioMode ? null : cur();
        if (audioMode) processAudio();
        if (s != null && s.events.length > 0) {
            if (pos >= s.events.length) {
                gapLeft -= dt;
                if (gapLeft <= 0) {
                    if ("all".equals(songPref)) songIdx = (songIdx + 1) % songs.size();
                    startSong();
                }
            } else {
                songT += dt;
                while (pos < s.events.length && s.events[pos].t <= songT) {
                    playEvent(s.events[pos], pos == s.events.length - 1);
                    pos++;
                    if (pos >= s.events.length) gapLeft = 4f;
                }
            }
        }

        Arrays.fill(y, 0f);
        for (int i = arcs.size() - 1; i >= 0; i--) {
            Arc a = arcs.get(i);
            float x = clk - a.t0;
            if (x >= a.rd) {
                if (!a.landed) {
                    a.landed = true;
                    for (int b : a.balls) {
                        float sg = Math.min(1f, a.amp * H / 0.6f);
                        spawnGlow(bx[b], bz[b], a.hue, sg * Math.min(1.2f, a.br));
                        if (cfg.ripple) spawnRipple(bx[b], bz[b], a.hue, 0.55f * sg * a.br, 1.1f, 0.32f + 0.3f * sg, 0.9f);
                    }
                }
                if (x > a.rd + 0.3f) arcs.remove(i);
                continue;
            }
            float h = H * a.amp * (float) Math.sin(Math.PI * x / a.rd);
            for (int b : a.balls) {
                if (h >= y[b]) { y[b] = h; hue[b] = a.hue; br[b] = a.br; }
            }
        }

        // spektrum yüksekliği: hızlı yükselir, yavaş iner; halka boyunca hafif dönen dalga
        float[] arcY = null;
        if (audioMode) {
            arcY = y.clone();
            for (int k = 0; k < K; k++) {
                float tg = specT[k], up = tg > specS[k] ? 22f : 4.5f;
                specS[k] += (tg - specS[k]) * Math.min(1f, dt * up);
            }
            flash *= (float) Math.exp(-dt * 6);
            for (int i = 0; i < N; i++) {
                // açı → frekans (iki yarı aynalı: bas üstte ve altta buluşur), yarıçap → zaman (dışa doğru geçmiş)
                float a = ang[i], f = (a < 0.5f ? a * 2f : (1f - a) * 2f) * (K - 1);
                int k0 = (int) f, k1 = Math.min(K - 1, k0 + 1);
                float fk = f - k0;
                float age = ballR[i] * (HIST - 2);   // ~2,4 sn geçmiş
                int r0 = (int) age;
                float fr = age - r0;
                float lvl;
                if (r0 == 0) {
                    float live = specS[k0] * (1 - fk) + specS[k1] * fk;
                    float[] h1 = hist[(histHead - 1 + HIST) % HIST];
                    lvl = live * (1 - fr) + (h1[k0] * (1 - fk) + h1[k1] * fk) * fr;
                } else {
                    float[] ha = hist[(histHead - r0 + HIST) % HIST], hb = hist[(histHead - r0 - 1 + 2 * HIST) % HIST];
                    lvl = (ha[k0] * (1 - fk) + ha[k1] * fk) * (1 - fr) + (hb[k0] * (1 - fk) + hb[k1] * fk) * fr;
                }
                lvl *= 1f - 0.35f * ballR[i];   // dışarı doğru hafifçe söner
                if (lvl < 0.03f) continue;
                float h = H * 0.62f * lvl * lvl;
                int kk = fk < 0.5f ? k0 : k1;
                if (h > y[i]) { y[i] = h; hue[i] = pickHue(bandHue[kk], i); br[i] = 0.45f + 0.7f * lvl + flash * 0.5f; }
            }
        }

        // ışık: düşen topun parlaması ve dalga halkası komşu topları aydınlatır
        Arrays.fill(lr, 0f); Arrays.fill(lg, 0f); Arrays.fill(lb, 0f);
        float[] rgb = new float[3];
        for (Glow g : glows) {
            float age = clk - g.t;
            if (age < 0 || age > 1f) continue;
            float f = g.s * (1 - age) * (1 - age), Rg = 0.12f + 0.32f * age;
            hsl(g.hue, 0.9f, 0.55f, rgb);
            for (int i = 0; i < N; i++) {
                float dx = bx[i] - g.x, dz = bz[i] - g.z, q = dx * dx + dz * dz;
                if (q > Rg * Rg) continue;
                float w = f * sq(1 - (float) Math.sqrt(q) / Rg) * 0.85f;
                lr[i] += rgb[0] * w; lg[i] += rgb[1] * w; lb[i] += rgb[2] * w;
            }
        }
        for (Ripple r : ripples) {
            float age = clk - r.t;
            if (age < 0 || age > r.dur) continue;
            float a = age / r.dur, Rr = r.maxR * (1 - (1 - a) * (1 - a)), f = r.s * (1 - a) * (1 - a);
            hsl(r.hue, r.sat, 0.6f, rgb);
            for (int i = 0; i < N; i++) {
                float dx = bx[i] - r.x, dz = bz[i] - r.z, q = (float) Math.sqrt(dx * dx + dz * dz);
                float k = 1 - Math.abs(q - Rr) / 0.06f;
                if (k <= 0) continue;
                float w = f * k * 0.6f;
                lr[i] += rgb[0] * w; lg[i] += rgb[1] * w; lb[i] += rgb[2] * w;
            }
        }

        for (int i = 0; i < N; i++) {
            if (y[i] > 0.01f) amt[i] = 1f; else amt[i] = Math.max(0f, amt[i] - dt * 1.4f);
            if (audioMode && (arcY == null || arcY[i] < 0.01f)) amt[i] = Math.min(1f, y[i] / (H * 0.35f));   // spektrumda parlaklık yükseklikle gelir
            if (cfg.trail && (arcY == null ? y[i] : arcY[i]) > 0.015f) {   // ışık izi (yalnızca vuruşla zıplayanlarda)
                int q = tNext; tNext = (tNext + 1) % TN;
                tx[q] = bx[i]; ty[q] = y[i] + 0.02f; tz[q] = bz[i]; tBorn[q] = clk;
                hsl(hue[i], 0.9f, 0.5f, rgb);
                float m = Math.min(1.25f, br[i]) * 0.55f;
                tCol[q] = Color.rgb(c255(rgb[0] * m), c255(rgb[1] * m), c255(rgb[2] * m));
            }
        }
    }

    // ---------------------------------------------------------------- kamera
    private void setupCamera() {
        float camD = 6.4f, camE = 0.5f, orbit = 0.6f;
        cP[0] = (float) (Math.sin(orbit) * camD * Math.cos(camE));
        cP[1] = (float) (camD * Math.sin(camE) + 0.3);
        cP[2] = (float) (Math.cos(orbit) * camD * Math.cos(camE));
        float lx = 0 - cP[0], ly = 0.45f - cP[1], lz = 0 - cP[2];
        float ln = (float) Math.sqrt(lx * lx + ly * ly + lz * lz);
        cF[0] = lx / ln; cF[1] = ly / ln; cF[2] = lz / ln;
        // sağ = ileri × yukarı
        cR[0] = cF[1] * 0 - cF[2] * 1; cR[1] = cF[2] * 0 - cF[0] * 0; cR[2] = cF[0] * 1 - cF[1] * 0;
        float rn = (float) Math.sqrt(cR[0] * cR[0] + cR[1] * cR[1] + cR[2] * cR[2]);
        cR[0] /= rn; cR[1] /= rn; cR[2] /= rn;
        cU[0] = cR[1] * cF[2] - cR[2] * cF[1]; cU[1] = cR[2] * cF[0] - cR[0] * cF[2]; cU[2] = cR[0] * cF[1] - cR[1] * cF[0];
        focal = W * 0.92f * camD / (2.5f * R);
        cx = W * 0.5f + (0.5f - xOffset) * W * 0.12f;   // ana ekranda sayfa kaydırınca hafif paralaks
        cy = Ht * cfg.pos;
    }

    /** Dünya noktası (disk dönüşü uygulanmış) → ekran. out: x, y, derinlik. */
    private boolean project(float x, float yy, float z, float[] out) {
        float c = (float) Math.cos(spin), s = (float) Math.sin(spin);
        float rx = x * c - z * s, rz = x * s + z * c;
        float vx = rx - cP[0], vy = yy - cP[1], vz = rz - cP[2];
        float px = vx * cR[0] + vy * cR[1] + vz * cR[2];
        float py = vx * cU[0] + vy * cU[1] + vz * cU[2];
        float pz = vx * cF[0] + vy * cF[1] + vz * cF[2];
        if (pz < 0.1f) return false;
        out[0] = cx + px / pz * focal;
        out[1] = cy - py / pz * focal;
        out[2] = pz;
        return true;
    }

    // ---------------------------------------------------------------- çizim
    public void draw(Canvas cv) {
        cv.drawColor(Color.BLACK);
        setupCamera();
        float[] p = new float[3], rgb = new float[3];

        // zemindeki parlamalar
        for (Glow g : glows) {
            float age = clk - g.t;
            if (age < 0 || age > 1f) continue;
            if (!project(g.x, 0.006f, g.z, p)) continue;
            float f = 1 - age, r = rad * (3 + 5 * age) * (0.6f + 0.4f * Math.min(1f, g.s)) * focal / p[2] * 0.6f;
            hsl(g.hue, 0.9f, 0.55f, rgb);
            int col = Color.argb(c255(0.75f * cfg.bright * Math.min(1f, g.s) * f * f), c255(rgb[0]), c255(rgb[1]), c255(rgb[2]));
            cv.save();
            cv.translate(p[0], p[1]);
            cv.scale(1f, 0.45f);
            add.setShader(new RadialGradient(0, 0, Math.max(1f, r), col, 0x00000000, Shader.TileMode.CLAMP));
            cv.drawCircle(0, 0, r, add);
            cv.restore();
        }
        add.setShader(null);

        // dalga halkaları
        for (Ripple r : ripples) {
            float age = clk - r.t;
            if (age < 0 || age > r.dur) continue;
            float a = age / r.dur, Rr = r.maxR * (1 - (1 - a) * (1 - a));
            hsl(r.hue, r.sat, 0.55f, rgb);
            float f = 0.8f * r.s * (1 - a) * (1 - a);
            line.setColor(Color.argb(c255(Math.min(1f, f)), c255(rgb[0]), c255(rgb[1]), c255(rgb[2])));
            line.setStrokeWidth(Math.max(1.5f, W / 540f));
            path.rewind();
            boolean first = true;
            for (int k = 0; k <= 48; k++) {
                double t = k / 48.0 * Math.PI * 2;
                if (!project(r.x + (float) Math.cos(t) * Rr, 0.004f, r.z + (float) Math.sin(t) * Rr, p)) { first = true; continue; }
                if (first) { path.moveTo(p[0], p[1]); first = false; } else path.lineTo(p[0], p[1]);
            }
            cv.drawPath(path, line);
        }

        // yerde yansıma: havadaki ışıklı toplar soluk ve ters
        for (int i = 0; i < N && cfg.refl; i++) {
            if (amt[i] < 0.02f || y[i] < 0.01f) continue;
            if (!project(bx[i], -(y[i] + 0.02f), bz[i], p)) continue;
            hsl(hue[i], 0.9f, 0.5f, rgb);
            float m = amt[i] * Math.min(1.25f, br[i]) * 0.3f, rr = rad * focal / p[2];
            add.setShader(new RadialGradient(p[0], p[1], rr * 3f,
                    Color.argb(c255(m), c255(rgb[0]), c255(rgb[1]), c255(rgb[2])), 0x00000000, Shader.TileMode.CLAMP));
            cv.drawCircle(p[0], p[1], rr * 3f, add);
        }
        add.setShader(null);

        // toplar: uzaktan yakına sırala (siyah toplar arkadakileri örter)
        for (int i = 0; i < N; i++) {
            if (project(bx[i], y[i] + 0.02f, bz[i], p)) { sx[i] = p[0]; sy[i] = p[1]; sz[i] = p[2]; }
            else sz[i] = -1;
        }
        Arrays.sort(order, (a, b) -> Float.compare(sz[b], sz[a]));

        // ışık izleri
        float stroke = Math.max(1f, rad * focal / 6.4f * 0.45f);
        for (int q = 0; q < TN; q++) {
            float a = (clk - tBorn[q]) / 0.45f;
            if (a < 0 || a >= 1) continue;
            if (!project(tx[q], ty[q], tz[q], p)) continue;
            float f = (1 - a) * (1 - a);
            int c = tCol[q];
            add.setColor(Color.argb(c255(f * cfg.bright), Color.red(c), Color.green(c), Color.blue(c)));
            cv.drawCircle(p[0], p[1], stroke * (0.6f + 0.4f * f), add);
        }

        for (int o = 0; o < N; o++) {
            int i = order[o];
            if (sz[i] < 0) continue;
            float rr = rad * focal / sz[i];
            hsl(hue[i], 0.9f, 0.5f, rgb);
            float m = Math.min(1.25f, br[i]) * cfg.bright;
            float r = clamp(rgb[0] * amt[i] * m + lr[i] * cfg.bright), g = clamp(rgb[1] * amt[i] * m + lg[i] * cfg.bright), b = clamp(rgb[2] * amt[i] * m + lb[i] * cfg.bright);
            fill.setShader(null);
            fill.setColor(Color.rgb(c255(r), c255(g), c255(b)));
            cv.drawCircle(sx[i], sy[i], rr, fill);
            float lum = Math.max(r, Math.max(g, b));
            if (lum > 0.02f) {
                // yumuşak ışık lekesi + küçük parlak çekirdek
                add.setShader(new RadialGradient(sx[i], sy[i], rr * 5f,
                        Color.argb(c255(Math.min(1f, lum) * 0.55f), c255(r), c255(g), c255(b)), 0x00000000, Shader.TileMode.CLAMP));
                cv.drawCircle(sx[i], sy[i], rr * 5f, add);
                add.setShader(null);
                add.setColor(Color.argb(c255(lum * 0.45f), 255, 255, 255));
                cv.drawCircle(sx[i] - rr * 0.3f, sy[i] - rr * 0.3f, rr * 0.35f, add);
            }
        }
        add.setShader(null);
    }

    // ---------------------------------------------------------------- yardımcılar
    private static float sq(float v) { return v * v; }
    private static float clamp(float v) { return v < 0 ? 0 : (v > 1 ? 1 : v); }
    private static int c255(float v) { return (int) (clamp(v) * 255f + 0.5f); }

    private static void hsl(float h, float s, float l, float[] out) {
        h = ((h % 1f) + 1f) % 1f;
        float q = l < 0.5f ? l * (1 + s) : l + s - l * s, p = 2 * l - q;
        out[0] = hue2rgb(p, q, h + 1f / 3f);
        out[1] = hue2rgb(p, q, h);
        out[2] = hue2rgb(p, q, h - 1f / 3f);
    }

    private static float hue2rgb(float p, float q, float t) {
        if (t < 0) t += 1;
        if (t > 1) t -= 1;
        if (t < 1f / 6f) return p + (q - p) * 6 * t;
        if (t < 1f / 2f) return q;
        if (t < 2f / 3f) return p + (q - p) * (2f / 3f - t) * 6;
        return p;
    }
}
