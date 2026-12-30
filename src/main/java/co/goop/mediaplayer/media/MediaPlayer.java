package co.goop.mediaplayer.media;

import co.goop.mediaplayer.Config;
import co.goop.mediaplayer.ui.HudLayout;
import co.goop.mediaplayer.ui.Poly;
import co.goop.mediaplayer.ui.Anim;
import co.goop.mediaplayer.ui.Draw;
import co.goop.mediaplayer.ui.Setting;
import co.goop.mediaplayer.ui.Taken;
import co.goop.mediaplayer.ui.Theme;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Now playing, on the HUD: cover, title, artist, a progress bar, and the song's lyrics
 * scrolling in time, the line being sung brightest in the middle.
 *
 * The song comes from Windows' media controls ({@link MediaSource}), so it is whatever the
 * volume popup shows: Spotify, a browser, anything. Lyrics come from LRCLIB ({@link Lyrics}).
 * Drawn as a card in the theme's colours, with a wash of the cover's own colour
 * across the top so each song tints it a little.
 */
public final class MediaPlayer {

    private MediaPlayer() { }

    public static final String ID = "media.player";
    private static final int W = 232, PAD = 6, ART = 34, HEADER = ART + PAD * 2, LH = 12;

    private static boolean enabled = true;
    private static boolean lyricsOn = true;
    /** The visualiser takes the lyrics' place for a song that has none. */
    private static boolean fillIn = true;
    private static final Anim inCard = new Anim();
    private static boolean artOn = true;
    private static boolean hidePaused;
    private static String lyricLines = "5";

    // Cover art, loaded on the render thread from the reader's PNG.
    private static String artPath = "";
    private static Identifier artTex;
    private static int artCount;
    private static int tint = 0;
    private static int artSize = 256;
    /** A soft, blurred copy of the cover for the card's background, and two colours picked from it. */
    private static Identifier blurTex;
    private static final int BLUR = 128;
    private static int gradA, gradB;
    /** Bright colours from the cover, left to right, for the visualiser's Album gradient; null without a cover. */
    private static int[] barStops;

    static int[] barGradient() { return barStops; }

    static final List<String> BACKGROUNDS = List.of("Theme", "Album gradient", "Album image", "Blurred album image");
    private static boolean motif = true;
    private static String background = "Theme";
    private static double backgroundDim = 45;

    static final String CLASSIC = "Classic", SLIM = "Slim bar", COVER = "Big cover", VINYL = "Vinyl record";
    private static String layout = CLASSIC;

    /** Not kept in a fixed list, since it can name any app: Config lets any value through. */
    public static final String MUSIC_APP = "Music app";
    private static final String ANY_APP = "Automatic";
    private static String wanted = ANY_APP;

    private static final Anim scroll = new Anim();
    private static String scrollKey = "";
    private static boolean askedHistory;

    // -- settings ------------------------------------------------------------------

    public static Map<String, List<Setting>> tabs() {
        Map<String, List<Setting>> m = new LinkedHashMap<>();
        m.put("Player", join(List.of(
                new Setting.Toggle("Media Player",
                        "What is playing on your computer. Works with Spotify, browsers and any player Windows shows.",
                        () -> enabled, v -> enabled = v),
                new Setting.Section("Player"),
                new Setting.Choice("Player layout", "Click to switch: the usual card, a slim bar, a big cover, or a spinning record made from the cover.",
                        List.of(CLASSIC, SLIM, COVER, VINYL), () -> layout, v -> layout = v),
                new Setting.Toggle("Theme edge", "The theme's own decoration along the top of the player, like dripping goo or icicles.",
                        () -> motif, v -> motif = v),
                new Setting.Toggle("Album art", "The cover beside the title.", () -> artOn, v -> artOn = v),
                new Setting.Choice("Card background",
                        "Click to switch: the theme's card, a gradient of the cover's colours, the cover itself, or the cover softly blurred.",
                        BACKGROUNDS, () -> background, v -> background = v),
                new Setting.Slider("Background darkness",
                        "How much the album backgrounds are darkened so the text stays readable.",
                        0, 85, 5, () -> backgroundDim, v -> backgroundDim = v, "%"),
                new Setting.KeyAction("media.background", "Background key", "Switch to the next card background.",
                        "Next", MediaPlayer::nextBackground),
                new Setting.Toggle("Hide when paused", "Only show the player while something is playing.",
                        () -> hidePaused, v -> hidePaused = v),
                new Setting.Toggle("Keep clear of the HUD",
                        "Moves or shrinks MP6 when the scoreboard, chat, boss bars or anything else needs its spot, and hides it behind the player list.",
                        () -> HudLayout.keepClear, v -> HudLayout.keepClear = v)), SongPopup.settings()));
        m.put("Controls", join(List.of(new Setting.Section("On the player")), Controls.settings(),
                List.of(new Setting.Choice(MUSIC_APP, "Which app to show when more than one is playing.", appChoices(), () -> wanted, v -> wanted = v)),
                Controls.keys()));
        m.put("Lyrics", join(List.of(
                new Setting.Section("On the player"),
                new Setting.Toggle("Lyrics",
                        "Lyrics in time with the song, from the free LRCLIB library. Sends the song's name, artist, album and length there.",
                        () -> lyricsOn, v -> lyricsOn = v),
                new Setting.Choice("Lyric lines", "How many lines of lyrics to show at once. The slim bar always shows one.",
                        List.of("1", "3", "5", "7"), () -> lyricLines, v -> lyricLines = v),
                new Setting.Toggle("Visualiser when no lyrics", "For a song without lyrics, the visualiser moves up to where they would be until the song ends.",
                        () -> fillIn, v -> fillIn = v)),
                Karaoke.settings(), List.of(
                new Setting.Section("Lyric timing"),
                new Setting.Toggle("Scroll to time lyrics", "With chat open, scroll over the lyrics to move them. Remembered for each song.",
                        () -> Controls.scrollLyrics, v -> Controls.scrollLyrics = v),
                new Setting.KeyAction("media.lyricsEarlier", "Lyrics earlier key", "When this song's lyrics come too late.", "Earlier", () -> nudgeLyrics(-100)),
                new Setting.KeyAction("media.lyricsLater", "Lyrics later key", "When this song's lyrics come too soon.", "Later", () -> nudgeLyrics(100)),
                new Setting.Action("Reset this song's timing", "Back to the library's own timing.", "Reset", () -> nudgeLyrics(0)))));
        m.put("Visualiser", Visualizer.settings());
        return m;
    }

    public static List<Setting> extras() {
        return join(List.of(
                new Setting.Section("Song history"),
                new Setting.Toggle("Song history", "Remembers what you listen to, for your top songs and listening time. Stays on this computer.",
                        () -> Songs.history, v -> Songs.history = v),
                new Setting.KeyAction("media.history", "History key", "See this session and your top songs.", "Open", () -> askedHistory = true)),
                Quiet.settings());
    }

    @SafeVarargs
    private static List<Setting> join(List<? extends Setting>... parts) {
        List<Setting> l = new ArrayList<>();
        for (List<? extends Setting> p : parts) l.addAll(p);
        return l;
    }

    /** Whether the history was asked for since last time. */
    public static boolean takeHistory() {
        boolean b = askedHistory;
        askedHistory = false;
        return b;
    }

    static boolean enabled() { return enabled; }
    static boolean edge() { return motif; }

    private static void nextBackground() {
        background = BACKGROUNDS.get((BACKGROUNDS.indexOf(background) + 1) % BACKGROUNDS.size());
    }

    // -- which app -----------------------------------------------------------------

    /** The apps playing now, by the names the player shows. */
    private static List<String> appNames() {
        MediaSource.Now n = MediaSource.now();
        return n == null ? List.of() : n.apps().stream().map(MediaPlayer::appName).filter(s -> !s.isEmpty()).distinct().toList();
    }

    private static List<String> appChoices() {
        Set<String> l = new LinkedHashSet<>(List.of(ANY_APP));
        l.addAll(appNames());
        l.add(wanted);
        return List.copyOf(l);
    }

    /** The app picked in the settings, or nothing for whichever Windows says is current. */
    static String wantedApp() { return wanted.equals(ANY_APP) ? "" : wanted; }

    static void nextApp() {
        List<String> l = appNames();
        MediaSource.Now n = MediaSource.now();
        if (n == null || l.size() < 2) return;
        wanted = l.get((l.indexOf(appName(n.app())) + 1) % l.size());
        note("Switching to " + wanted);
    }

    // -- a few words on the card for a moment ------------------------------------------

    private static String note = "";
    private static long noteAt;

    static void note(String s) {
        note = s;
        noteAt = System.currentTimeMillis();
    }

    private static boolean noted() { return System.currentTimeMillis() - noteAt < 1500; }

    /** Moves this song's lyrics by ms, later for more than 0; 0 puts them back. */
    static void nudgeLyrics(int ms) {
        MediaSource.Now n = MediaSource.now();
        if (n == null) return;
        int to = ms == 0 ? 0 : Songs.offset(n.key()) + ms;
        Songs.offset(n.key(), to);
        String s = to == 0 ? "Lyrics on time" : String.format(Locale.ROOT, "Lyrics %.1fs %s", Math.abs(to) / 1000.0, to > 0 ? "later" : "earlier");
        note(s);
        Config.notice(s);
    }

    /** The cover's average colour, or 0 when there is no cover. */
    static int tint() { return artTex != null ? tint : 0; }

    public static void init() {
        Songs.load();
        Taken.init();
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            MediaSource.keep(enabled);
            AudioSpectrum.keep(enabled && Visualizer.wanted());
            AudioSpectrum.listenTo(Visualizer.source());
            Songs.tick(MediaSource.now());
            SongPopup.tick(MediaSource.now());
            Quiet.tick(mc);
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> { MediaSource.stop(); AudioSpectrum.stop(); Songs.save(); });
        Quiet.init();
        Controls.init();
        Visualizer.init();
        hud("media_player", ID, MediaPlayer::visible);
        hud("media_karaoke", Karaoke.ID, Karaoke::showing);
        hud("media_popup", SongPopup.ID, SongPopup::showing);
        HudLayout.register(ID, "MP6", 1f, .22f, () -> true, MediaPlayer::drawAt);
        Karaoke.init();
        SongPopup.init();
    }

    private static void hud(String name, String id, java.util.function.BooleanSupplier when) {
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("mediaplayer", name), (g, delta) -> {
            Minecraft mc = Minecraft.getInstance();
            if (!enabled || mc.gui.hud.isHidden() || mc.player == null || !when.getAsBoolean()) return;
            HudLayout.draw(id, g, mc.font, false);
        });
    }

    private static boolean visible() {
        MediaSource.Now n = MediaSource.now();
        if (n == null || !n.active() || n.title().isBlank()) return false;
        // With chat open it is always there, or there would be no way to press play again.
        if (Controls.clickable && Controls.chat()) return true;
        return !(hidePaused && !n.playing()) && !(SongPopup.on && SongPopup.alone);
    }

    private static int lines() {
        if (layout.equals(SLIM)) return 1;
        try {
            return Integer.parseInt(lyricLines);
        } catch (NumberFormatException e) {
            return 5;
        }
    }

    // -- the song ------------------------------------------------------------------

    /** Everything drawn about a song; now is null for the made-up one Edit HUD shows. */
    record Song(String title, String artist, String app, long pos, long dur, boolean playing,
                Lyrics.Result lyrics, String key, MediaSource.Now now) {
        boolean sample() { return now == null; }
        /** The position the lyrics go by: the song's, less this song's own nudge. */
        long lyricPos() { return now == null ? pos : pos - Songs.offset(key); }
    }

    /** The song to draw, or null when nothing is playing. */
    static Song song(boolean sample, boolean wantLyrics) {
        if (sample) {
            // Loops through the sample lines, so Edit HUD shows the lyrics filling and scrolling.
            return new Song("Midnight Mine", "The Cave Sounds", "Spotify", 50_000 + System.currentTimeMillis() % 38_000, 144_000,
                    true, SAMPLE, "sample", null);
        }
        MediaSource.Now n = MediaSource.now();
        if (n == null) return null;
        return new Song(n.title(), n.artist(), appName(n.app()), Controls.position(MediaSource.position(), n.duration()), n.duration(),
                n.playing(), wantLyrics ? Lyrics.get(n.title(), n.artist(), n.album(), n.duration()) : null, n.key(), n);
    }

    static int wash(Song s) { return !s.sample() && artOn && artTex != null && tint != 0 ? tint : Theme.accent(); }

    // ── drawing ──────────────────────────────────────────────────────────────

    private static int width() { return layout.equals(COVER) ? 150 : W; }

    private static int header() {
        return switch (layout) {
            case SLIM -> 27;
            case COVER -> PAD + bigArt() + 44;
            case VINYL -> 74;
            default -> HEADER;
        };
    }

    /** The card at (x, y); with a null g, only its size. Sample shows a made-up song for Edit HUD. */
    private static int[] drawAt(GuiGraphicsExtractor g, Font font, int x, int y, boolean sample) {
        int w = width(), top = header(), h = top + (lyricsOn ? lines() * LH + 8 : 0);
        // The buttons and the pop-out bars hang below the card; their room is counted so Edit HUD
        // and anchors see the whole thing and nothing jumps when they slide out.
        int pop = Visualizer.popHeight(), room = Controls.room(w);
        int[] size = {w, h + room + (pop > 0 ? pop + 2 : 0)};
        if (g == null) return size;
        Song s = song(sample, lyricsOn);
        if (s == null) return size;
        if (!sample) {
            loadArt(s.now().art());
            Controls.begin();
        }
        float in = sample ? 0 : inCard.to(lyricsOn && fillIn && Visualizer.on && none(s.lyrics()) ? 1f : 0f, Theme.EASE_FAST);
        if (pop > 0) Visualizer.drawPop(g, x, y + h + Math.round(room * Controls.shown(sample)), w, in, sample);
        Controls.draw(g, x, y + h, w, s.now());
        int wash = wash(s);
        drawBackground(g, x, y, w, h, sample, wash);
        switch (layout) {
            case SLIM -> slim(g, font, s, x, y, wash);
            case COVER -> bigCover(g, font, s, x, y, wash);
            case VINYL -> vinyl(g, font, s, x, y, wash);
            default -> classic(g, font, s, x, y, wash);
        }
        if (lyricsOn) {
            drawLyrics(g, font, x, y + top + 2, w, s, in);
            if (!sample && Controls.scrollLyrics) Controls.zone("lyrics", x, y + top, w, h - top);
        }
        return size;
    }

    private static void classic(GuiGraphicsExtractor g, Font font, Song s, int x, int y, int wash) {
        int tx = x + PAD;
        if (artOn) {
            cover(g, font, x + PAD, y + PAD, ART, 0, s.sample());
            tx += ART + PAD;
        }
        int right = x + W - PAD, tw = right - tx;
        int sw = app(g, font, s, right, y + PAD + 1, wash);
        Draw.textBold(g, font, Draw.fitBold(font, s.title(), tw - sw), tx, y + PAD + 1, Theme.text());
        int timeW = time(g, font, s, right, y + PAD + 13);
        artist(g, font, s, tx, y + PAD + 13, tw - timeW - 14);
        progress(g, s, tx, y + PAD + 27, tw, wash);
    }

    /** One line: a little cover, the title, the artist after it, and the time. */
    private static void slim(GuiGraphicsExtractor g, Font font, Song s, int x, int y, int wash) {
        int tx = x + PAD, right = x + W - PAD;
        if (artOn) {
            cover(g, font, x + 4, y + 4, 15, 0, s.sample());
            tx = x + 24;
        }
        int room = right - tx - time(g, font, s, right, y + 8) - 12;
        String title = Draw.fitBold(font, s.title(), Math.max(40, room * 2 / 3));
        if (Draw.boldWidth(font, s.title()) + 20 > room) title = Draw.fitBold(font, s.title(), room);
        Draw.textBold(g, font, title, tx, y + 8, Theme.text());
        int used = Draw.boldWidth(font, title) + 6;
        if (room - used > 24) artist(g, font, s, tx + used, y + 8, room - used);
        progress(g, s, x + PAD, y + 21, W - PAD * 2, wash);
    }

    private static final int BIG_ART = 138;

    /** The big cover's size: smaller on a short screen, so the lyrics and buttons under it still fit. */
    private static int bigArt() {
        float screen = Minecraft.getInstance().getWindow().getGuiScaledHeight() / HudLayout.scale(ID);
        int rest = PAD + 44 + (lyricsOn ? lines() * LH + 8 : 0) + Controls.room(150) + Visualizer.popHeight() + 6;
        return Math.max(56, Math.min(BIG_ART, (int) screen - rest));
    }

    private static void bigCover(GuiGraphicsExtractor g, Font font, Song s, int x, int y, int wash) {
        int w = width(), art = bigArt(), tx = x + PAD, right = x + w - PAD, ty = y + PAD + art + 5;
        cover(g, font, x + (w - art) / 2, y + PAD, art, Theme.RADIUS_SM, s.sample());
        Draw.textBold(g, font, Draw.fitBold(font, s.title(), w - PAD * 2), tx, ty, Theme.text());
        int timeW = time(g, font, s, right, ty + 12);
        artist(g, font, s, tx, ty + 12, w - PAD * 2 - timeW - 14);
        progress(g, s, tx, ty + 27, w - PAD * 2, wash);
    }

    private static float turned;
    private static long turnedAt;
    private static final Anim arm = new Anim();

    /** A record with the cover as its label, turning while the song plays, and an arm that swings onto it. */
    private static void vinyl(GuiGraphicsExtractor g, Font font, Song s, int x, int y, int wash) {
        final int d = 60, label = 26;
        int rx = x + PAD + 1, ry = y + 7;
        long t = System.nanoTime();
        if (s.playing() && Theme.decorative()) turned = (turned + Math.min(.1f, (t - turnedAt) / 1e9f) * 1.6f) % (float) (Math.PI * 2);
        turnedAt = t;
        Draw.roundedRect(g, rx, ry, d, d, d / 2, 0xFF0C0C10);
        for (int i = 2; i <= 14; i += 3) Draw.roundedRing(g, rx + i, ry + i, d - i * 2, d - i * 2, d / 2 - i, 0x16FFFFFF);
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(rx + d / 2f, ry + d / 2f);
        pose.rotate(turned);
        // Two faint streaks of light, so the turning shows on the black as well.
        Poly shine = new Poly();
        for (int i = 0; i < 2; i++) {
            int way = i == 0 ? 1 : -1;
            shine.quad(way * 14, -1, 0x24FFFFFF, way * 28, -5, 0x24FFFFFF, way * 28, 5, 0x08FFFFFF, way * 14, 2, 0x08FFFFFF);
        }
        shine.submit(g);
        cover(g, font, -label / 2, -label / 2, label, label / 2, s.sample());
        pose.popMatrix();
        Draw.roundedRect(g, rx + d / 2 - 2, ry + d / 2 - 2, 4, 4, 2, 0xFF0C0C10);
        Draw.roundedRing(g, rx, ry, d, d, d / 2, Draw.alpha(Theme.line(), .7f));
        pose.pushMatrix();
        pose.translate(rx + d + 3, ry + 2);
        pose.rotate(arm.to(s.playing() ? .5f : .02f, Theme.EASE_SLOW * .5f));
        Draw.roundedRect(g, -1, 0, 2, 31, 1, Theme.muted());
        Draw.roundedRect(g, -2, 28, 4, 7, 1, Theme.text());
        pose.popMatrix();
        Draw.roundedRect(g, rx + d, ry - 1, 6, 6, 3, Theme.muted());

        int tx = x + 82, right = x + W - PAD, tw = right - tx;
        int sw = app(g, font, s, right, y + 11, wash);
        if (sw > 0) Draw.text(g, font, s.playing() ? "Now spinning" : "Paused", tx, y + 11, Theme.dim());
        Draw.textBold(g, font, Draw.fitBold(font, s.title(), tw), tx, y + 24, Theme.text());
        int timeW = time(g, font, s, right, y + 37);
        artist(g, font, s, tx, y + 37, tw - timeW - 14);
        progress(g, s, tx, y + 54, tw, wash);
    }

    // -- the pieces every layout is made of --------------------------------------------

    /** The cover, cut to rounded corners (or a circle), or a note on the theme's colours without one. */
    static void cover(GuiGraphicsExtractor g, Font font, int x, int y, int size, int radius, boolean sample) {
        MediaSource.Now n = MediaSource.now();
        if (!sample && n != null) loadArt(n.art());
        if (!sample && artTex != null) {
            blitRounded(g, artTex, x, y, size, size, 0, 0, artSize, artSize, artSize, artSize, radius);
        } else {
            Draw.gradient(g, x, y, size, size, Math.max(radius, Theme.RADIUS_SM), Theme.accent(), Theme.accent2(), true);
            Draw.textCentered(g, font, "\u266a", x + size / 2, y + size / 2 - 4, Theme.onAccent());
        }
        Draw.roundedRing(g, x, y, size, size, Math.max(radius, Theme.RADIUS_SM), Draw.alpha(Theme.line(), .6f));
    }

    /** The app's name, ending at right; returns the room it takes. */
    private static int app(GuiGraphicsExtractor g, Font font, Song s, int right, int y, int wash) {
        if (s.app().isEmpty()) return 0;
        int w = font.width(s.app());
        Draw.textRight(g, font, s.app(), right, y, Draw.lerp(wash, Theme.text(), .35f));
        if (!s.sample() && Controls.switchable && s.now().apps().size() > 1) Controls.zone("app", right - w - 3, y - 2, w + 5, 12);
        return w + 6;
    }

    private static int time(GuiGraphicsExtractor g, Font font, Song s, int right, int y) {
        String time = clock(s.pos()) + " / " + clock(s.dur());
        int w = font.width(time);
        Draw.textRight(g, font, time, right, y, s.playing() ? Theme.text() : Theme.dim());
        if (!s.playing()) {
            // Two small bars before the time: paused.
            Draw.rect(g, right - w - 7, y, 2, 7, Theme.dim());
            Draw.rect(g, right - w - 4, y, 2, 7, Theme.dim());
        }
        return w;
    }

    private static void artist(GuiGraphicsExtractor g, Font font, Song s, int x, int y, int room) {
        boolean noted = !s.sample() && noted();
        Draw.text(g, font, Draw.fit(font, noted ? note : s.artist(), room), x, y, noted ? Theme.accent() : Theme.muted());
    }

    private static void progress(GuiGraphicsExtractor g, Song s, int x, int y, int w, int wash) {
        float f = s.dur() > 0 ? Math.min(1f, s.pos() / (float) s.dur()) : 0f;
        Draw.roundedRect(g, x, y, w, 3, 1, Draw.alpha(Theme.text(), .16f));
        int fill = Math.round(w * f);
        if (fill > 0) Draw.gradient(g, x, y, fill, 3, 1, Draw.lerp(wash, Theme.accent(), .5f), Theme.accent2(), false);
        if (fill > 0) Draw.roundedRect(g, x + fill - 2, y - 1, 5, 5, 2, Theme.text());
        if (!s.sample() && Controls.seekable && s.dur() > 0 && s.now().caps().seek()) Controls.zone("seek", x, y - 3, w, 9);
    }

    /**
     * The card behind everything. Theme: the usual dark card with the cover's colour washed
     * across the top. Album gradient: two colours picked from the cover, side to side. Album
     * image: the cover filling the card, cropped to fit. Blurred: the same, softly blurred,
     * like Spotify's lyrics screen. The album ones are darkened toward the bottom (by
     * Background darkness) so the title and lyrics stay readable over any cover. Without a
     * cover they fall back to the theme card; Edit HUD's sample uses the theme's own colours.
     */
    private static void drawBackground(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean sample, int wash) {
        String mode = background;
        boolean haveArt = !sample && artTex != null;
        if (mode.equals("Album gradient") && (haveArt || sample)) {
            int a = haveArt ? gradA : Draw.lerp(Theme.accent(), 0xFF000000, .45f);
            int b = haveArt ? gradB : Draw.lerp(Theme.accent2(), 0xFF000000, .55f);
            Draw.gradient(g, x, y, w, h, Theme.RADIUS, a, b, false);
            darken(g, x, y, w, h);
        } else if ((mode.equals("Album image") || mode.equals("Blurred album image")) && haveArt) {
            boolean blur = mode.startsWith("Blurred") && blurTex != null;
            Identifier tex = blur ? blurTex : artTex;
            int size = blur ? BLUR : artSize;
            // Cropped from the middle of the square cover to the card's shape.
            float uw = size, vh = size;
            if (w >= h) vh = size * h / (float) w; else uw = size * w / (float) h;
            blitRounded(g, tex, x, y, w, h, (size - uw) / 2f, (size - vh) / 2f, uw, vh, size, size, Theme.RADIUS);
            darken(g, x, y, w, h);
        } else {
            Draw.roundedRect(g, x, y, w, h, Theme.RADIUS, Draw.alpha(Theme.bg(), .78f));
            Draw.gradient(g, x, y, w, Math.min(h, 30), Theme.RADIUS, Draw.alpha(wash, .16f), Draw.alpha(wash, 0f), true);
        }
        Draw.roundedRing(g, x, y, w, h, Theme.RADIUS, Draw.alpha(Theme.line(), .5f));
        // Under the cover and the title, so it never hides them.
        if (motif) co.goop.mediaplayer.ui.Motif.draw(g, x, y, w, Theme.RADIUS);
    }

    /** Darker toward the bottom, where the lyrics are; lighter at the top so the cover shows. */
    private static void darken(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        float d = (float) backgroundDim / 100f;
        Draw.gradient(g, x, y, w, h, Theme.RADIUS, Draw.alpha(0xFF000000, d * .55f), Draw.alpha(0xFF000000, Math.min(.95f, d * 1.15f)), true);
    }

    /**
     * A texture drawn into a rounded rectangle. The game only draws textured squares, so
     * the corner rows are drawn one pixel tall each, narrower as they reach the corner.
     * The texture is addressed in screen pixels (its size scaled to match) so a one-pixel
     * row takes exactly its own slice of the image.
     */
    private static void blitRounded(GuiGraphicsExtractor g, Identifier tex, int x, int y, int w, int h,
                                    float u0, float v0, float uw, float vh, int texW, int texH, int r) {
        int colour = (Math.round(Draw.opacity() * 255) << 24) | 0xFFFFFF;
        float sx = w / uw, sy = h / vh;
        int tw = Math.round(texW * sx), th = Math.round(texH * sy);
        float bu = u0 * sx, bv = v0 * sy;
        r = Math.min(r, Math.min(w, h) / 2);
        if (h - 2 * r > 0)
            g.blit(RenderPipelines.GUI_TEXTURED, tex, x, y + r, bu, bv + r, w, h - 2 * r, w, h - 2 * r, tw, th, colour);
        for (int i = 0; i < r; i++) {
            double dy = r - i - .5;
            int in = (int) Math.round(r - Math.sqrt(r * r - dy * dy));
            int rw = w - 2 * in;
            if (rw <= 0) continue;
            g.blit(RenderPipelines.GUI_TEXTURED, tex, x + in, y + i, bu + in, bv + i, rw, 1, rw, 1, tw, th, colour);
            g.blit(RenderPipelines.GUI_TEXTURED, tex, x + in, y + h - 1 - i, bu + in, bv + h - 1 - i, rw, 1, rw, 1, tw, th, colour);
        }
    }

    /** Looked for, and there are none. */
    private static boolean none(Lyrics.Result r) {
        return r != null && (r.state() == Lyrics.State.NONE || r.state() == Lyrics.State.INSTRUMENTAL);
    }

    private static void drawLyrics(GuiGraphicsExtractor g, Font font, int x, int top, int w, Song s, float in) {
        Lyrics.Result r = s.lyrics();
        long pos = s.lyricPos();
        String key = s.key();
        int count = lines(), mid = count / 2, cx = x + w / 2, avail = w - PAD * (w < W ? 2 : 4);
        // A narrow card lets long lines get smaller before it cuts them.
        float least = w < W ? .5f : .65f;
        Draw.rect(g, x + PAD * 2, top - 2, w - PAD * 4, 1, Draw.alpha(Theme.line(), .35f));
        if (r == null || r.state() != Lyrics.State.FOUND) {
            String msg = r == null ? "" : switch (r.state()) {
                case LOADING -> "Finding lyrics\u2026";
                case INSTRUMENTAL -> "\u266a  Instrumental  \u266a";
                default -> "No synced lyrics for this song";
            };
            // Paused, the bars fold away and the words are back.
            float bars = in * Visualizer.shown();
            Visualizer.drawInCard(g, x + PAD * 2, top + 3, w - PAD * 4, count * LH - 2, bars);
            if (bars < .99f) Draw.textCentered(g, font, Draw.fit(font, msg, avail), cx, top + 4 + mid * LH + 2, Draw.alpha(Theme.dim(), 1f - bars));
            return;
        }
        List<Lyrics.Line> lines = r.lines();
        int cur = Lyrics.index(lines, pos);
        // Glide to the new line; jump when the song changed or was seeked a long way.
        if (!key.equals(scrollKey) || Math.abs(scroll.value() - cur) > 3) { scroll.set(cur); scrollKey = key; }
        float at = Theme.motionScale() > 0 ? scroll.to(cur, Theme.EASE_FAST) : cur;
        if (Theme.motionScale() <= 0) scroll.set(cur);
        float old = Draw.opacity();
        // Like Spotify: lines already sung stay lit, lines to come wait dim, and the line
        // being sung fills with light from left to right as it is sung, with a soft edge.
        int sungColour = Draw.lerp(Theme.muted(), Theme.text(), .7f);
        int waitColour = Draw.lerp(Theme.dim(), Theme.muted(), .6f);
        for (int i = cur - mid - 1; i <= cur + mid + 1; i++) {
            float d = i - at;
            float dist = Math.abs(d);
            if (dist > mid + .5f) continue;
            boolean real = i >= 0 && i < lines.size();
            String text = real ? lines.get(i).text() : "";
            if (i == -1 && cur < 0) text = "\u2022 \u2022 \u2022";          // before the first line
            boolean gap = real && text.isEmpty();
            if (gap) text = "\u266a";
            if (text.isEmpty()) continue;
            float edge = Math.min(1f, (mid + .5f - dist) * 2f);           // fades out at the top and bottom
            boolean now = i == cur;
            float scale = now ? 1.08f : 1f;
            scale = Math.max(least, Math.min(scale, avail / (float) font.width(text)));
            String shown = font.width(text) * scale > avail + .5f ? Draw.fit(font, text, Math.round(avail / scale)) : text;
            int ly = Math.round(top + 4 + (mid + d) * LH);
            var pose = g.pose();
            pose.pushMatrix();
            pose.translate(cx, ly + 4);
            pose.scale(scale, scale);
            if (now && real && !gap) {
                Draw.opacity(old * edge);
                fill(g, font, shown, Lyrics.sung(lines, i, pos) * shown.length() / Math.max(1, text.length()), waitColour, Theme.text(), Theme.text());
            } else {
                Draw.opacity(old * edge * (i < cur ? .85f : .7f));
                Draw.textCentered(g, font, shown, 0, -4, i < cur ? sungColour : now ? Theme.text() : waitColour);
            }
            pose.popMatrix();
        }
        Draw.opacity(old);
    }

    /**
     * A centred line lit up to {@code sung} characters: each character goes from the
     * waiting colour to the lit one over about a character and a half, so the light
     * sweeps across rather than stepping word by word. Lit runs from litA to litB along the line.
     */
    static void fill(GuiGraphicsExtractor g, Font font, String s, float sung, int dim, int litA, int litB) {
        int width = font.width(s), x = -width / 2;
        int i = 0, chars = 0;
        while (i < s.length()) {
            int cp = s.codePointAt(i);
            String ch = new String(Character.toChars(cp));
            float t = Math.max(0f, Math.min(1f, (sung - chars) / 1.5f + .33f));
            if (sung <= 0) t = 0;
            if (sung >= s.length()) t = 1;
            Draw.text(g, font, ch, x, -4, Draw.lerp(dim, Draw.lerp(litA, litB, (x + width / 2f) / Math.max(1, width)), t));
            x += font.width(ch);
            i += Character.charCount(cp);
            chars += Character.charCount(cp);
        }
    }

    static String clock(long ms) {
        long s = Math.max(0, ms / 1000);
        return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    /** "Spotify", "Brave", "Chrome": the player, from Windows' id for it. */
    static String appName(String id) {
        String s = id == null ? "" : id.toLowerCase(Locale.ROOT);
        if (s.contains("spotify")) return "Spotify";
        if (s.contains("brave")) return "Brave";
        if (s.contains("chrome")) return "Chrome";
        if (s.contains("msedge") || s.contains("edge")) return "Edge";
        if (s.contains("firefox") || s.matches("[0-9a-f]{16}")) return "Firefox";
        if (s.contains("opera")) return "Opera";
        if (s.contains("zunemusic") || s.contains("media player")) return "Media Player";
        if (s.contains("apple") || s.contains("itunes")) return "Apple Music";
        if (s.contains("vlc")) return "VLC";
        if (s.contains("discord")) return "Discord";
        String n = id == null ? "" : id.replaceAll("(?i)\\.exe$", "");
        int bang = n.lastIndexOf('!');
        if (bang >= 0) n = n.substring(bang + 1);
        return n.isEmpty() ? "" : Character.toUpperCase(n.charAt(0)) + n.substring(1);
    }

    /** The cover as a texture, swapped when the reader writes a new one; its average colour tints the card. */
    private static void loadArt(String path) {
        if (path == null) path = "";
        if (path.equals(artPath)) return;
        artPath = path;
        var textures = Minecraft.getInstance().getTextureManager();
        if (artTex != null) { textures.release(artTex); artTex = null; }
        if (blurTex != null) { textures.release(blurTex); blurTex = null; }
        tint = 0;
        barStops = null;
        if (path.isEmpty()) return;
        try (InputStream in = Files.newInputStream(Path.of(path))) {
            var img = com.mojang.blaze3d.platform.NativeImage.read(in);
            artSize = Math.max(1, img.getWidth());
            gradA = vivid(average(img, 0, 0, .5f, 1f));
            gradB = vivid(average(img, .5f, 0, 1f, 1f));
            barStops = new int[]{bright(average(img, 0, 0, .34f, 1f)), bright(mostVivid(img)), bright(average(img, .66f, 0, 1f, 1f))};
            var blurred = blur(img);
            if (blurred != null) {
                blurTex = Identifier.fromNamespaceAndPath("mediaplayer", "dynamic/media_blur_" + artCount);
                textures.register(blurTex, new net.minecraft.client.renderer.texture.DynamicTexture(() -> "mediaplayer blur", blurred));
            }
            long r = 0, gr = 0, b = 0;
            int count = 0;
            for (int yy = 0; yy < img.getHeight(); yy += 4) {
                for (int xx = 0; xx < img.getWidth(); xx += 4) {
                    int c = img.getPixel(xx, yy);
                    r += (c >> 16) & 255; gr += (c >> 8) & 255; b += c & 255;
                    count++;
                }
            }
            if (count > 0) tint = 0xFF000000 | (int) (r / count) << 16 | (int) (gr / count) << 8 | (int) (b / count);
            var tex = new net.minecraft.client.renderer.texture.DynamicTexture(() -> "mediaplayer art", img);
            artTex = Identifier.fromNamespaceAndPath("mediaplayer", "dynamic/media_art_" + (artCount++));
            textures.register(artTex, tex);
        } catch (Exception e) {
            artTex = null;
        }
    }

    /** The average colour of a part of the image, given as fractions of its width and height. */
    private static int average(com.mojang.blaze3d.platform.NativeImage img, float fx0, float fy0, float fx1, float fy1) {
        int w = img.getWidth(), h = img.getHeight();
        long r = 0, g = 0, b = 0;
        int n = 0;
        for (int y = (int) (fy0 * h); y < (int) (fy1 * h); y += 3) {
            for (int x = (int) (fx0 * w); x < (int) (fx1 * w); x += 3) {
                int c = img.getPixel(x, y);
                r += (c >> 16) & 255; g += (c >> 8) & 255; b += c & 255;
                n++;
            }
        }
        if (n == 0) return 0xFF202020;
        return 0xFF000000 | (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
    }

    /**
     * An averaged colour made worth looking at: averages come out muddy, so the colour is
     * made richer, and kept from being so bright that white text would vanish on it.
     */
    private static int vivid(int c) {
        float[] hsv = java.awt.Color.RGBtoHSB((c >> 16) & 255, (c >> 8) & 255, c & 255, null);
        float s = Math.min(1f, hsv[1] * 1.35f + .05f), v = Math.max(.22f, Math.min(.62f, hsv[2] * 1.1f));
        return 0xFF000000 | (java.awt.Color.HSBtoRGB(hsv[0], s, v) & 0xFFFFFF);
    }

    /** A colour made bright and rich enough to glow as a bar, whatever shade it started as. */
    private static int bright(int c) {
        float[] hsv = java.awt.Color.RGBtoHSB((c >> 16) & 255, (c >> 8) & 255, c & 255, null);
        float s = Math.min(1f, hsv[1] * 1.4f + .1f), v = Math.max(.78f, Math.min(1f, hsv[2] * 1.5f));
        return 0xFF000000 | (java.awt.Color.HSBtoRGB(hsv[0], s, v) & 0xFFFFFF);
    }

    /** The cover's most vivid colour: the pixel with the most saturation and brightness together. */
    private static int mostVivid(com.mojang.blaze3d.platform.NativeImage img) {
        int best = average(img, 0, 0, 1, 1);
        float score = -1;
        for (int y = 0; y < img.getHeight(); y += 4) {
            for (int x = 0; x < img.getWidth(); x += 4) {
                int c = img.getPixel(x, y);
                float[] hsv = java.awt.Color.RGBtoHSB((c >> 16) & 255, (c >> 8) & 255, c & 255, null);
                float sc = hsv[1] * hsv[2];
                if (sc > score) { score = sc; best = c; }
            }
        }
        return best;
    }

    /**
     * A soft copy of the cover: halved to BLUR pixels a side, then three passes of a box
     * blur each way, which is close to a true Gaussian blur and cheap enough to do once a song.
     */
    private static com.mojang.blaze3d.platform.NativeImage blur(com.mojang.blaze3d.platform.NativeImage img) {
        int s = BLUR, w = img.getWidth(), h = img.getHeight();
        if (w < 2 || h < 2) return null;
        int[] r = new int[s * s], g = new int[s * s], b = new int[s * s];
        for (int y = 0; y < s; y++) {
            for (int x = 0; x < s; x++) {
                int c = img.getPixel(Math.min(w - 1, x * w / s), Math.min(h - 1, y * h / s));
                r[y * s + x] = (c >> 16) & 255; g[y * s + x] = (c >> 8) & 255; b[y * s + x] = c & 255;
            }
        }
        for (int pass = 0; pass < 3; pass++) {
            for (int[] ch : new int[][]{r, g, b}) {
                boxPass(ch, s, 6, true);
                boxPass(ch, s, 6, false);
            }
        }
        var out = new com.mojang.blaze3d.platform.NativeImage(s, s, false);
        for (int y = 0; y < s; y++)
            for (int x = 0; x < s; x++)
                out.setPixel(x, y, 0xFF000000 | r[y * s + x] << 16 | g[y * s + x] << 8 | b[y * s + x]);
        return out;
    }

    /** One box-blur pass along rows (or columns), edges held at their own colour. */
    private static void boxPass(int[] ch, int s, int radius, boolean rows) {
        int[] line = new int[s];
        int span = radius * 2 + 1;
        for (int a = 0; a < s; a++) {
            for (int i = 0; i < s; i++) line[i] = rows ? ch[a * s + i] : ch[i * s + a];
            int sum = 0;
            for (int k = -radius; k <= radius; k++) sum += line[Math.max(0, Math.min(s - 1, k))];
            for (int i = 0; i < s; i++) {
                int v = sum / span;
                if (rows) ch[a * s + i] = v; else ch[i * s + a] = v;
                sum += line[Math.min(s - 1, i + radius + 1)] - line[Math.max(0, i - radius)];
            }
        }
    }

    private static final Lyrics.Result SAMPLE = new Lyrics.Result(Lyrics.State.FOUND, List.of(
            new Lyrics.Line(52_000, "Torch in my hand and the stars overhead"),
            new Lyrics.Line(58_000, "Digging for diamonds when I should be in bed"),
            new Lyrics.Line(64_000, "One more block and then I am done"),
            new Lyrics.Line(70_000, "Said that an hour before the sun"),
            new Lyrics.Line(76_000, "Down in the dark where the echoes play"),
            new Lyrics.Line(82_000, "Midnight mine, let me stay")));
}
