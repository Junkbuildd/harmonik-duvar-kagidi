package com.junkbuildd.harmonik;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.app.WallpaperManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/** Ayar ekranı: parça seçimi ve "duvar kağıdı olarak ayarla" düğmesi. */
public class MainActivity extends Activity {

    static final String KEY_SONG = "song", KEY_SMOOTH = "smooth", KEY_SOURCE = "source";
    static final String SRC_PHONE = "phone", SRC_SONGS = "songs";
    private TextView micNote;
    private LinearLayout songBox;

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("harmonik", Context.MODE_PRIVATE);
    }

    private int dp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(Color.BLACK);
        getWindow().setNavigationBarColor(Color.BLACK);
        SharedPreferences sp = prefs(this);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(22), dp(36), dp(22), dp(28));
        col.setBackgroundColor(Color.BLACK);

        TextView title = new TextView(this);
        title.setText("Harmonik");
        title.setTextColor(Color.WHITE);
        title.setTextSize(30);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        col.addView(title);

        TextView sub = new TextView(this);
        sub.setText("Klasik parçaların notalarıyla zıplayan ışıklı toplar. Zemin tam siyah: AMOLED ekranda o pikseller kapalı kalır, pil dostu.");
        sub.setTextColor(0xFF9AA6BC);
        sub.setTextSize(15);
        sub.setPadding(0, dp(8), 0, dp(20));
        col.addView(sub);

        Button set = new Button(this);
        set.setText("Duvar kağıdı olarak ayarla");
        set.setAllCaps(false);
        set.setTextColor(Color.WHITE);
        set.setTextSize(17);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xFFFF4FA3, 0xFF8A5CFF, 0xFF3FC8E6});
        bg.setCornerRadius(dp(28));
        set.setBackground(bg);
        set.setMinHeight(dp(56));
        set.setOnClickListener(v -> openPicker());
        col.addView(set, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

        // --- müzik kaynağı
        TextView hs = new TextView(this);
        hs.setText("Müzik kaynağı");
        hs.setTextColor(Color.WHITE);
        hs.setTextSize(18);
        hs.setTypeface(Typeface.DEFAULT_BOLD);
        hs.setPadding(0, dp(26), 0, dp(6));
        col.addView(hs);
        RadioGroup src = new RadioGroup(this);
        String curSrc = sp.getString(KEY_SOURCE, SRC_PHONE);
        addOption(src, SRC_PHONE, "Telefonda çalan müzik (Spotify, YouTube, MP3…)", curSrc);
        addOption(src, SRC_SONGS, "Klasik parçalar (sessiz, notası birebir)", curSrc);
        col.addView(src);
        micNote = new TextView(this);
        micNote.setTextColor(0xFF9AA6BC);
        micNote.setTextSize(13);
        micNote.setPadding(0, dp(4), 0, 0);
        col.addView(micNote);
        src.setOnCheckedChangeListener((g, id) -> {
            RadioButton rb = g.findViewById(id);
            if (rb == null) return;
            String v = (String) rb.getTag();
            sp.edit().putString(KEY_SOURCE, v).apply();
            if (SRC_PHONE.equals(v) && !hasMic()) askMic();
            refresh(sp);
        });

        songBox = new LinearLayout(this);
        songBox.setOrientation(LinearLayout.VERTICAL);
        TextView h = new TextView(this);
        h.setText("Parça");
        h.setTextColor(Color.WHITE);
        h.setTextSize(18);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        h.setPadding(0, dp(26), 0, dp(6));
        songBox.addView(h);

        RadioGroup rg = new RadioGroup(this);
        String cur = sp.getString(KEY_SONG, "all");
        addOption(rg, "all", "Hepsi sırayla", cur);
        List<Songs.Song> songs = Songs.load(this);
        for (Songs.Song s : songs) addOption(rg, s.id, s.title, cur);
        rg.setOnCheckedChangeListener((g, id) -> {
            RadioButton rb = g.findViewById(id);
            if (rb != null) sp.edit().putString(KEY_SONG, (String) rb.getTag()).apply();
        });
        songBox.addView(rg);
        col.addView(songBox);
        refresh(sp);
        if (SRC_PHONE.equals(curSrc) && !hasMic()) askMic();

        // --- ayarlar
        TextView ha = new TextView(this);
        ha.setText("Ayarlar");
        ha.setTextColor(Color.WHITE);
        ha.setTextSize(18);
        ha.setTypeface(Typeface.DEFAULT_BOLD);
        ha.setPadding(0, dp(26), 0, dp(2));
        col.addView(ha);
        choice(col, sp, "Renk", "color", new String[]{"Notaya göre", "Halkaya göre", "Altın"}, new String[]{"note", "ring", "gold"}, "note");
        choice(col, sp, "Müziğe duyarlılık", "sens", new String[]{"Düşük", "Orta", "Yüksek"}, new String[]{"low", "mid", "high"}, "mid");
        choice(col, sp, "Ses nereden çıkıyor? (ritim gecikmesi)", "latency", new String[]{"Hoparlör", "Kablolu", "Bluetooth"}, new String[]{"speaker", "wired", "bt"}, "speaker");
        choice(col, sp, "Parlaklık", "bright", new String[]{"Kısık", "Orta", "Tam"}, new String[]{"low", "mid", "full"}, "full");
        choice(col, sp, "Dönüş", "spin", new String[]{"Durgun", "Yavaş", "Normal"}, new String[]{"off", "slow", "normal"}, "normal");
        choice(col, sp, "Diskin yeri", "pos", new String[]{"Üstte", "Ortada", "Altta"}, new String[]{"top", "mid", "bottom"}, "mid");
        check(col, sp, "Işık izi", "trail", true);
        check(col, sp, "Su damlası dalgası", "ripple", true);
        check(col, sp, "Yerde yansıma", "refl", true);

        CheckBox smooth = new CheckBox(this);
        smooth.setText("Akıcı hareket (60 kare/sn; kapalıyken 30, daha az pil)");
        smooth.setTextColor(0xFFDDE3EE);
        smooth.setTextSize(15);
        smooth.setChecked(sp.getBoolean(KEY_SMOOTH, true));
        smooth.setPadding(dp(6), dp(14), 0, dp(14));
        smooth.setOnCheckedChangeListener((v, on) -> sp.edit().putBoolean(KEY_SMOOTH, on).apply());
        col.addView(smooth);

        TextView credit = new TextView(this);
        credit.setText("Nota verileri: Mutopia Project — Ay Işığı 1. bölüm Stewart Holmes (CC BY-SA 2.5), Nocturne Op. 9 No. 2 Renato Biolcati Rinaldi (CC BY-SA 3.0), Rachmaninoff Prelüdü Petro Kostandy (CC BY-SA 4.0), Pachelbel Kanonu Michael Fischer v. Mollard (CC BY 4.0), diğerleri kamu malı. Maple Leaf Rag: music21 derlemi. \"Yağmur Sonrası\" özgün beste.");
        credit.setTextColor(0xFF6E7890);
        credit.setTextSize(12);
        credit.setPadding(0, dp(18), 0, 0);
        col.addView(credit);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Color.BLACK);
        sv.addView(col);
        setContentView(sv);
    }

    /** Kaydedilmiş ayarları sahne ayarına çevirir (duvar kağıdı servisi de kullanır). */
    static Scene.Settings readSettings(SharedPreferences sp) {
        Scene.Settings c = new Scene.Settings();
        c.color = sp.getString("color", "note");
        String sens = sp.getString("sens", "mid");
        c.sens = "low".equals(sens) ? 1.6f : "high".equals(sens) ? 1.15f : 1.35f;
        String b = sp.getString("bright", "full");
        c.bright = "low".equals(b) ? 0.55f : "mid".equals(b) ? 0.8f : 1f;
        String sp2 = sp.getString("spin", "normal");
        c.spinSpeed = "off".equals(sp2) ? 0f : "slow".equals(sp2) ? 0.1f : 0.25f;
        String pos = sp.getString("pos", "mid");
        c.pos = "top".equals(pos) ? 0.42f : "bottom".equals(pos) ? 0.68f : 0.56f;
        String lat = sp.getString("latency", "speaker");
        c.latencyMs = "bt".equals(lat) ? 260 : "wired".equals(lat) ? 40 : 90;
        c.trail = sp.getBoolean("trail", true);
        c.ripple = sp.getBoolean("ripple", true);
        c.refl = sp.getBoolean("refl", true);
        return c;
    }

    private void choice(LinearLayout col, SharedPreferences sp, String title, String key, String[] labels, String[] values, String def) {
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(0xFF9AA6BC);
        t.setTextSize(14);
        t.setPadding(0, dp(12), 0, dp(2));
        col.addView(t);
        RadioGroup g = new RadioGroup(this);
        g.setOrientation(RadioGroup.HORIZONTAL);
        String cur = sp.getString(key, def);
        for (int i = 0; i < labels.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setText(labels[i]);
            rb.setTag(values[i]);
            rb.setTextColor(0xFFDDE3EE);
            rb.setTextSize(15);
            rb.setMinHeight(dp(44));
            rb.setId(android.view.View.generateViewId());
            g.addView(rb, new RadioGroup.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (values[i].equals(cur)) rb.setChecked(true);
        }
        g.setOnCheckedChangeListener((gr, id) -> {
            RadioButton rb = gr.findViewById(id);
            if (rb != null) sp.edit().putString(key, (String) rb.getTag()).apply();
        });
        col.addView(g);
    }

    private void check(LinearLayout col, SharedPreferences sp, String label, String key, boolean def) {
        CheckBox c = new CheckBox(this);
        c.setText(label);
        c.setTextColor(0xFFDDE3EE);
        c.setTextSize(15);
        c.setMinHeight(dp(44));
        c.setChecked(sp.getBoolean(key, def));
        c.setOnCheckedChangeListener((v, on) -> sp.edit().putBoolean(key, on).apply());
        col.addView(c);
    }

    private boolean hasMic() {
        return checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    private void askMic() {
        requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 7);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        SharedPreferences sp = prefs(this);
        // izin değişti: duvar kağıdı ayarları yeniden okusun
        sp.edit().putLong("permStamp", System.currentTimeMillis()).apply();
        refresh(sp);
    }

    private void refresh(SharedPreferences sp) {
        boolean phone = SRC_PHONE.equals(sp.getString(KEY_SOURCE, SRC_PHONE));
        if (songBox != null) songBox.setAlpha(phone ? 0.4f : 1f);
        if (micNote == null) return;
        if (!phone) micNote.setText("Duvar kağıdı seçtiğin klasik parçaları sessizce çalar.");
        else if (hasMic()) micNote.setText("Toplar telefonda o an çalan müziğe göre zıplar. Ses yalnızca görüntü için kullanılır, hiçbir yere kaydedilmez ya da gönderilmez. Müzik çalmıyorken ekran karanlık kalır.");
        else micNote.setText("Çalan müziği duyabilmesi için Android \"ses kaydetme\" izni istiyor. İzin vermezsen duvar kağıdı klasik parçaları çalar.");
    }

    private void addOption(RadioGroup rg, String id, String label, String cur) {
        RadioButton rb = new RadioButton(this);
        rb.setText(label);
        rb.setTag(id);
        rb.setTextColor(0xFFDDE3EE);
        rb.setTextSize(16);
        rb.setGravity(Gravity.CENTER_VERTICAL);
        rb.setMinHeight(dp(46));
        rb.setId(android.view.View.generateViewId());
        rg.addView(rb);
        if (id.equals(cur)) rb.setChecked(true);
    }

    private void openPicker() {
        try {
            Intent i = new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER);
            i.putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, new ComponentName(this, HarmonikWallpaper.class));
            startActivity(i);
        } catch (Exception e) {
            try {
                startActivity(new Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER));
            } catch (Exception e2) {
                Toast.makeText(this, "Duvar kağıdı ayarları açılamadı. Ana ekrana uzun basıp Duvar kağıtları > Hareketli duvar kağıtları > Harmonik'i seç.", Toast.LENGTH_LONG).show();
            }
        }
    }
}
