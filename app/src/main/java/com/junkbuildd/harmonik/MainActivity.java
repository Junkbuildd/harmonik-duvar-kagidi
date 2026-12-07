package com.junkbuildd.harmonik;

import android.app.Activity;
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

    static final String KEY_SONG = "song", KEY_SMOOTH = "smooth";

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

        TextView h = new TextView(this);
        h.setText("Parça");
        h.setTextColor(Color.WHITE);
        h.setTextSize(18);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        h.setPadding(0, dp(26), 0, dp(6));
        col.addView(h);

        RadioGroup rg = new RadioGroup(this);
        String cur = sp.getString(KEY_SONG, "all");
        addOption(rg, "all", "Hepsi sırayla", cur);
        List<Songs.Song> songs = Songs.load(this);
        for (Songs.Song s : songs) addOption(rg, s.id, s.title, cur);
        rg.setOnCheckedChangeListener((g, id) -> {
            RadioButton rb = g.findViewById(id);
            if (rb != null) sp.edit().putString(KEY_SONG, (String) rb.getTag()).apply();
        });
        col.addView(rg);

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
