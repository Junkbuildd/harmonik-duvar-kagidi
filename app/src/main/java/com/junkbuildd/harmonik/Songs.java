package com.junkbuildd.harmonik;

import android.content.Context;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Parça verisi: assets/songs.txt — her satır "kimlik\tad\ttam nota süresi (sn)\tzaman:notaROLsüre,...;..." */
public final class Songs {

    public static final class Event {
        public float t;          // saniye
        public int[] midi;
        public float[] vel;      // 0..1
        public float[] dur;      // saniye
    }

    public static final class Song {
        public String id, title;
        public Event[] events;
        public float length;     // son olayın zamanı
    }

    private static List<Song> cache;

    public static synchronized List<Song> load(Context ctx) {
        if (cache != null) return cache;
        List<Song> out = new ArrayList<>();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(ctx.getAssets().open("songs.txt"), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                String[] p = line.split("\t");
                if (p.length < 4) continue;
                out.add(parse(p[0], p[1], Float.parseFloat(p[2]), p[3]));
            }
        } catch (Exception e) {
            // veri okunamazsa boş liste: duvar kağıdı yine siyah çalışır
        }
        cache = out;
        return out;
    }

    private static Song parse(String id, String title, float wholeSec, String data) {
        float u = wholeSec / 192f;
        String[] evs = data.split(";");
        Event[] events = new Event[evs.length];
        for (int i = 0; i < evs.length; i++) {
            String[] tp = evs[i].split(":");
            String[] ns = tp[1].split(",");
            Event e = new Event();
            e.t = Integer.parseInt(tp[0]) * u;
            e.midi = new int[ns.length];
            e.vel = new float[ns.length];
            e.dur = new float[ns.length];
            for (int k = 0; k < ns.length; k++) {
                String n = ns[k];
                int r = 0;
                while (r < n.length() && Character.isDigit(n.charAt(r))) r++;
                e.midi[k] = Integer.parseInt(n.substring(0, r));
                char role = n.charAt(r);
                e.vel[k] = role == 'c' ? 0.9f : role == 'b' ? 0.55f : 0.36f;
                e.dur[k] = Integer.parseInt(n.substring(r + 1)) * u;
            }
            events[i] = e;
        }
        Song s = new Song();
        s.id = id;
        s.title = title;
        s.events = events;
        s.length = events.length > 0 ? events[events.length - 1].t : 0;
        return s;
    }

    private Songs() {}
}
