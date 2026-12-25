package co.goop.mediaplayer.media;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Time-synced lyrics from LRCLIB, a free, open lyrics library that needs no account or key.
 * Only the song's title, artist, album and length are sent, and only while lyrics are on.
 *
 * The exact lookup is tried first (it matches on length too, so a live version does not get
 * the studio timings), then a looser search, then the same again with the title tidied of
 * " - Remastered 2011" and "(Official Video)" tails. Results are kept for the session.
 */
final class Lyrics {

    private Lyrics() { }

    /**
     * One line. wordAt and wordStart are set when the lyrics have word timings
     * ({@code <mm:ss.xx>} before each word): when each word starts, and the character it starts at.
     */
    record Line(long at, String text, long[] wordAt, int[] wordStart) {
        Line(long at, String text) { this(at, text, null, null); }
    }

    /**
     * How many characters of line i have been sung at this moment, fractional so the fill
     * moves smoothly. With word timings it follows them exactly. Without, the singing is
     * assumed to run at a steady pace from the line's start, about as long as its length
     * suggests but never past the next line, which is close for most songs.
     */
    static float sung(List<Line> lines, int i, long pos) {
        if (i < 0 || i >= lines.size()) return 0;
        Line l = lines.get(i);
        int n = l.text().length();
        if (n == 0 || pos < l.at()) return 0;
        long next = i + 1 < lines.size() ? lines.get(i + 1).at() : l.at() + 5_000;
        long[] w = l.wordAt();
        int[] s = l.wordStart();
        if (w != null && w.length > 0) {
            if (pos < w[0]) return 0;
            int k = w.length - 1;
            for (int j = 1; j < w.length; j++) if (w[j] > pos) { k = j - 1; break; }
            int from = s[k], to = k + 1 < s.length ? s[k + 1] : n;
            long end = k + 1 < w.length ? w[k + 1] : Math.min(next, w[k] + Math.max(400, (to - from) * 90L));
            float f = end > w[k] ? Math.min(1f, (pos - w[k]) / (float) (end - w[k])) : 1f;
            return from + f * (to - from);
        }
        long gap = Math.max(300, next - l.at());
        long dur = Math.max(500, Math.min(gap - 150, Math.max(900, n * 80L)));
        return Math.min(1f, (pos - l.at()) / (float) dur) * n;
    }

    /** Loading, found (lines), or none. */
    enum State { LOADING, FOUND, NONE, INSTRUMENTAL }

    record Result(State state, List<Line> lines) { }

    private static final Result LOADING = new Result(State.LOADING, List.of());
    private static final Result NONE = new Result(State.NONE, List.of());
    private static final Pattern STAMP = Pattern.compile("\\[(\\d+):(\\d+(?:\\.\\d+)?)]");
    private static final Pattern WORD = Pattern.compile("<(\\d+):(\\d+(?:\\.\\d+)?)>");
    private static final Pattern TAIL = Pattern.compile(
            "(?i)\\s*(?:[-\u2013\u2014]\\s*(?:\\d{4}\\s+)?(?:remaster(?:ed)?|live|mono|stereo|radio edit|single version|edit)\\b.*"
                    + "|[(\\[](?:official|lyric|lyrics|audio|video|visuali[sz]er|music video|remaster|hd|4k|feat\\.?|ft\\.?)[^)\\]]*[)\\]])");

    private static final Map<String, Result> CACHE = Collections.synchronizedMap(new LinkedHashMap<>(32, .75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Result> e) { return size() > 64; }
    });
    private static HttpClient http;

    /** The lyrics for this song, starting a fetch the first time it is asked for. */
    static Result get(String title, String artist, String album, long durationMs) {
        if (title == null || title.isBlank()) return NONE;
        String key = title + "\u0000" + artist;
        Result r = CACHE.get(key);
        if (r != null) return r;
        CACHE.put(key, LOADING);
        Thread t = new Thread(() -> CACHE.put(key, fetch(title, artist, album, durationMs)), "Media Player lyrics");
        t.setDaemon(true);
        t.start();
        return LOADING;
    }

    /** The line playing at this moment, or -1 before the first. */
    static int index(List<Line> lines, long at) {
        int lo = 0, hi = lines.size() - 1, found = -1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (lines.get(mid).at() <= at) { found = mid; lo = mid + 1; } else hi = mid - 1;
        }
        return found;
    }

    private static Result fetch(String title, String artist, String album, long durationMs) {
        try {
            Result r = attempt(title, artist, album, durationMs);
            if (r != null) return r;
            String tidy = TAIL.matcher(title).replaceAll("").trim();
            if (!tidy.isEmpty() && !tidy.equals(title)) {
                r = attempt(tidy, artist, album, durationMs);
                if (r != null) return r;
            }
            // Browser videos are often "Artist - Song" with the channel as artist.
            int dash = tidy.indexOf(" - ");
            if (dash > 0) {
                r = attempt(tidy.substring(dash + 3).trim(), tidy.substring(0, dash).trim(), "", durationMs);
                if (r != null) return r;
            }
        } catch (Exception e) {
            // Offline or the library is down: no lyrics, the player still works.
        }
        return NONE;
    }

    private static Result attempt(String title, String artist, String album, long durationMs) throws Exception {
        StringBuilder q = new StringBuilder("https://lrclib.net/api/get?track_name=").append(enc(title))
                .append("&artist_name=").append(enc(artist));
        if (album != null && !album.isBlank()) q.append("&album_name=").append(enc(album));
        if (durationMs > 0) q.append("&duration=").append(Math.round(durationMs / 1000.0));
        HttpResponse<String> res = send(q.toString());
        if (res.statusCode() == 200) {
            Result r = read(JsonParser.parseString(res.body()).getAsJsonObject());
            if (r != null) return r;
        }
        res = send("https://lrclib.net/api/search?track_name=" + enc(title) + "&artist_name=" + enc(artist));
        if (res.statusCode() != 200) return null;
        JsonArray all = JsonParser.parseString(res.body()).getAsJsonArray();
        // The closest length among those with timings.
        JsonObject best = null;
        double bestGap = Double.MAX_VALUE;
        for (JsonElement e : all) {
            JsonObject o = e.getAsJsonObject();
            if (str(o, "syncedLyrics").isBlank() && !bool(o, "instrumental")) continue;
            double gap = durationMs > 0 && o.has("duration") && !o.get("duration").isJsonNull()
                    ? Math.abs(o.get("duration").getAsDouble() - durationMs / 1000.0) : 0;
            if (gap < bestGap) { bestGap = gap; best = o; }
        }
        // Libraries disagree on length by a few seconds (fade-outs, intros); past this it is another version.
        if (best == null || bestGap > 12) return null;
        return read(best);
    }

    private static Result read(JsonObject o) {
        if (bool(o, "instrumental")) return new Result(State.INSTRUMENTAL, List.of());
        String synced = str(o, "syncedLyrics");
        if (synced.isBlank()) return null;
        List<Line> lines = new ArrayList<>();
        for (String raw : synced.split("\n")) {
            Matcher m = STAMP.matcher(raw);
            List<Long> stamps = new ArrayList<>();
            int end = 0;
            while (m.find() && m.start() == end) {
                stamps.add(Math.round((Integer.parseInt(m.group(1)) * 60 + Double.parseDouble(m.group(2))) * 1000));
                end = m.end();
            }
            if (stamps.isEmpty()) continue;
            String rest = raw.substring(end);
            Matcher wm = WORD.matcher(rest);
            if (!wm.find()) {
                String text = rest.trim();
                for (long at : stamps) lines.add(new Line(at, text));
                continue;
            }
            // Word timings: take the stamps out, remembering where each word starts.
            wm.reset();
            StringBuilder sb = new StringBuilder();
            List<Long> wordAt = new ArrayList<>();
            List<Integer> wordStart = new ArrayList<>();
            int last = 0;
            while (wm.find()) {
                sb.append(rest, last, wm.start());
                wordAt.add(Math.round((Integer.parseInt(wm.group(1)) * 60 + Double.parseDouble(wm.group(2))) * 1000));
                wordStart.add(sb.length());
                last = wm.end();
            }
            sb.append(rest.substring(last));
            String full = sb.toString();
            int lead = full.length() - full.stripLeading().length();
            String text = full.strip();
            long[] wa = new long[wordAt.size()];
            int[] ws = new int[wordAt.size()];
            for (int k = 0; k < wa.length; k++) {
                wa[k] = wordAt.get(k);
                ws[k] = Math.max(0, Math.min(text.length(), wordStart.get(k) - lead));
            }
            for (long at : stamps) lines.add(new Line(at, text, wa, ws));
        }
        if (lines.isEmpty()) return null;
        lines.sort((a, b) -> Long.compare(a.at(), b.at()));
        return new Result(State.FOUND, List.copyOf(lines));
    }

    private static HttpResponse<String> send(String url) throws Exception {
        if (http == null) http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(6))
                .followRedirects(HttpClient.Redirect.NORMAL).build();
        HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(8))
                .header("User-Agent", "MP6 (Minecraft mod; https://lrclib.net)").GET().build();
        return http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private static String enc(String s) {
        return URLEncoder.encode(s == null ? "" : s, StandardCharsets.UTF_8);
    }

    private static String str(JsonObject o, String k) {
        JsonElement e = o.get(k);
        return e == null || e.isJsonNull() ? "" : e.getAsString();
    }

    private static boolean bool(JsonObject o, String k) {
        JsonElement e = o.get(k);
        return e != null && !e.isJsonNull() && e.getAsBoolean();
    }
}
