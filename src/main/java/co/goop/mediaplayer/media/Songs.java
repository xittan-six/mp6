package co.goop.mediaplayer.media;

import com.google.gson.Gson;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What is remembered about songs: how far each one's lyrics were nudged, and what has been
 * listened to. Kept in config/mediaplayer-songs.json on this computer and sent nowhere.
 */
public final class Songs {
    private Songs() { }

    public static final class Entry {
        public String title = "", artist = "";
        public int plays;
        public long ms;
        String key() { return title + "\u0000" + artist; }
    }

    private static final class Data {
        Map<String, Integer> offsets = new LinkedHashMap<>();
        List<Entry> songs = new ArrayList<>();
        long total;
    }

    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("mediaplayer-songs.json");
    private static final int MAX_OFFSETS = 1000, MAX_SONGS = 3000, COUNTS_AFTER = 30_000;
    static boolean history = true;

    private static Data data = new Data();
    private static final Map<String, Entry> INDEX = new LinkedHashMap<>();
    /** This session's songs, newest first. */
    private static final List<Entry> SESSION = new ArrayList<>();
    private static long sessionMs, heard, last, savedAt;
    private static String playing = "";
    private static boolean counted, dirty;

    static void load() {
        if (!Files.exists(FILE)) return;
        try {
            Data d = new Gson().fromJson(Files.readString(FILE), Data.class);
            if (d == null) return;
            if (d.offsets == null) d.offsets = new LinkedHashMap<>();
            if (d.songs == null) d.songs = new ArrayList<>();
            d.songs.removeIf(e -> e == null || e.title == null || e.artist == null);
            data = d;
            for (Entry e : d.songs) INDEX.put(e.key(), e);
        } catch (Exception e) {
            System.err.println("[MP6] could not read songs: " + e);
            // Put aside rather than written over.
            try { Files.move(FILE, FILE.resolveSibling("mediaplayer-songs.bad.json"), StandardCopyOption.REPLACE_EXISTING); } catch (Exception ignored) { }
        }
    }

    public static void save() {
        if (!dirty) return;
        try {
            Path tmp = FILE.resolveSibling(FILE.getFileName() + ".tmp");
            Files.writeString(tmp, new Gson().toJson(data));
            Files.move(tmp, FILE, StandardCopyOption.REPLACE_EXISTING);
            dirty = false;
        } catch (Exception e) {
            System.err.println("[MP6] could not save songs: " + e);
        }
    }

    // -- lyric timing ------------------------------------------------------------

    /** Milliseconds this song's lyrics are held back; less than 0 brings them forward. */
    static int offset(String key) { return data.offsets.getOrDefault(key, 0); }

    static void offset(String key, int ms) {
        data.offsets.remove(key);
        if (ms != 0) data.offsets.put(key, Math.max(-20_000, Math.min(20_000, ms)));
        while (data.offsets.size() > MAX_OFFSETS) data.offsets.remove(data.offsets.keySet().iterator().next());
        dirty = true;
    }

    // -- history -----------------------------------------------------------------

    static void tick(MediaSource.Now n) {
        long t = System.currentTimeMillis(), dt = Math.min(1000, Math.max(0, t - last));
        last = t;
        if (dirty && t - savedAt > 120_000) { savedAt = t; save(); }
        if (!history || n == null || !n.playing() || n.title().isBlank() || n.title().equalsIgnoreCase("Advertisement")) return;
        if (!n.key().equals(playing)) {
            playing = n.key();
            heard = 0;
            counted = false;
        }
        heard += dt;
        // A song you skip straight past is not one you listened to.
        if (!counted && heard >= COUNTS_AFTER) {
            counted = true;
            Entry e = INDEX.get(playing);
            if (e == null) {
                e = new Entry();
                e.title = n.title();
                e.artist = n.artist();
                INDEX.put(playing, e);
                data.songs.add(e);
                trim();
            }
            e.plays++;
            listened(e, heard);
            session(n, heard);
        } else if (counted) {
            Entry e = INDEX.get(playing);
            if (e == null) { counted = false; heard = 0; return; }     // cleared while it plays
            listened(e, dt);
            SESSION.getFirst().ms += dt;
            sessionMs += dt;
        }
    }

    private static void listened(Entry e, long ms) {
        e.ms += ms;
        data.total += ms;
        dirty = true;
    }

    private static void session(MediaSource.Now n, long ms) {
        Entry s = null;
        for (Entry e : SESSION) if (e.key().equals(n.key())) s = e;
        if (s == null) {
            s = new Entry();
            s.title = n.title();
            s.artist = n.artist();
        }
        SESSION.remove(s);
        SESSION.addFirst(s);
        s.plays++;
        s.ms += ms;
        sessionMs += ms;
    }

    private static void trim() {
        if (data.songs.size() <= MAX_SONGS) return;
        Entry least = data.songs.stream().limit(MAX_SONGS / 2).min(Comparator.comparingLong(e -> e.ms)).orElseThrow();
        data.songs.remove(least);
        INDEX.remove(least.key());
    }

    public static List<Entry> session() { return List.copyOf(SESSION); }
    public static long sessionMs() { return sessionMs; }
    public static long totalMs() { return data.total; }

    /** Most played first, the longer listened to first among equals. */
    public static List<Entry> top() {
        return data.songs.stream().sorted(Comparator.<Entry>comparingInt(e -> -e.plays).thenComparingLong(e -> -e.ms)).limit(100).toList();
    }

    public static void clear() {
        data.songs.clear();
        data.total = sessionMs = 0;
        INDEX.clear();
        SESSION.clear();
        counted = false;
        heard = 0;
        dirty = true;
        save();
    }
}
