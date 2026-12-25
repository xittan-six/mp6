package co.goop.mediaplayer.media;

import co.goop.mediaplayer.ui.Anim;
import co.goop.mediaplayer.ui.Draw;
import co.goop.mediaplayer.ui.HudLayout;
import co.goop.mediaplayer.ui.Setting;
import co.goop.mediaplayer.ui.Theme;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;

import java.util.ArrayList;
import java.util.List;

/**
 * Using the player with the mouse while chat is open: a strip of buttons and a volume slider
 * that slides out from under the card, plus the parts of the card itself that can be clicked
 * (the progress bar, the app's name) or scrolled (the lyrics, to time them).
 *
 * The card says where those parts are as it draws, in its own units; the mouse is turned into
 * the same units through where Edit HUD put the card and how big it is.
 */
final class Controls {
    private Controls() { }

    static boolean clickable = true, always, seekable = true, switchable = true, scrollLyrics = true, volumeBar = true;
    private static boolean shuffle = true, back = true, play = true, skip = true, repeat = true;
    private static double step = 5;

    private record Zone(String id, int x, int y, int w, int h) {
        boolean has(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private static final List<Zone> zones = new ArrayList<>();
    private static long drawnAt;
    private static final Anim out = new Anim();
    private static double mouseX = -1, mouseY = -1;
    private static Zone held;
    private static double heldAt;
    /** The volume just asked for, shown until the reader has caught up. */
    private static int asked = -1;
    private static long askedAt, sentAt;

    static List<Setting> settings() {
        return List.of(
                new Setting.Toggle("Clickable player", "Open chat, then click the player's buttons with your mouse.", () -> clickable, v -> clickable = v),
                new Setting.Toggle("Always show buttons", "Keep the buttons out when chat is closed too.", () -> always, v -> always = v),
                new Setting.Toggle("Play button", "Play or pause.", () -> play, v -> play = v),
                new Setting.Toggle("Skip button", "Next song.", () -> skip, v -> skip = v),
                new Setting.Toggle("Back button", "Previous song.", () -> back, v -> back = v),
                new Setting.Toggle("Shuffle button", "Greyed out when the app has no shuffle.", () -> shuffle, v -> shuffle = v),
                new Setting.Toggle("Repeat button", "Off, repeat all, repeat one. Greyed out when the app has no repeat.", () -> repeat, v -> repeat = v),
                new Setting.Toggle("Volume slider", "Your music app's own volume, not Minecraft's. In a browser it is the whole browser's.", () -> volumeBar, v -> volumeBar = v),
                new Setting.Toggle("Drag the progress bar", "Click or drag it to jump around in the song, if the app allows it.", () -> seekable, v -> seekable = v),
                new Setting.Toggle("Click the app name", "Switches to the next app when more than one is playing.", () -> switchable, v -> switchable = v));
    }

    static List<Setting> keys() {
        return List.of(
                new Setting.Section("Keys"),
                new Setting.KeyAction("media.playPause", "Play / pause key", "Play or pause what is playing.", "Play/Pause", () -> MediaSource.command("toggle")),
                new Setting.KeyAction("media.next", "Next track key", "Skip to the next track.", "Next", () -> MediaSource.command("next")),
                new Setting.KeyAction("media.previous", "Previous track key", "Go back a track.", "Previous", () -> MediaSource.command("prev")),
                new Setting.KeyAction("media.shuffle", "Shuffle key", "Shuffle on or off.", "Shuffle", () -> MediaSource.command("shuffle")),
                new Setting.KeyAction("media.repeat", "Repeat key", "Off, repeat all, repeat one.", "Repeat", () -> MediaSource.command("repeat")),
                new Setting.KeyAction("media.volumeUp", "Volume up key", "Turn your music up.", "Up", () -> nudge(1)),
                new Setting.KeyAction("media.volumeDown", "Volume down key", "Turn your music down.", "Down", () -> nudge(-1)),
                new Setting.Slider("Volume step", "How much each press or scroll changes the volume.", 1, 20, 1, () -> step, v -> step = v, "%"),
                new Setting.KeyAction("media.switchApp", "Switch app key", "Show the next app that is playing.", "Switch", MediaPlayer::nextApp));
    }

    static void init() {
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (!(screen instanceof ChatScreen)) return;
            ScreenEvents.afterExtract(screen).register((s, g, mx, my, delta) -> {
                mouseX = mx;
                mouseY = my;
                tip(g, mc.font, mx, my);
            });
            ScreenEvents.remove(screen).register(s -> { held = null; mouseX = mouseY = -1; });
            ScreenMouseEvents.allowMouseClick(screen).register((s, e) -> {
                if (e.button() != InputConstants.MOUSE_BUTTON_LEFT) return true;
                Zone z = at(e.x(), e.y());
                if (z == null || z.id.equals("lyrics")) return true;
                press(z, e.x());
                return false;
            });
            ScreenMouseEvents.allowMouseDrag(screen).register((s, e, dx, dy) -> {
                if (held == null) return true;
                hold(e.x());
                return false;
            });
            ScreenMouseEvents.allowMouseRelease(screen).register((s, e) -> {
                if (held == null) return true;
                hold(e.x());
                if (held.id.equals("seek")) MediaSource.seek((long) (heldAt * length()));
                else MediaSource.command("vol " + asked);
                held = null;
                return false;
            });
            ScreenMouseEvents.allowMouseScroll(screen).register((s, mx, my, dx, dy) -> {
                Zone z = at(mx, my);
                if (z == null || dy == 0) return true;
                if (z.id.equals("lyrics")) MediaPlayer.nudgeLyrics(dy > 0 ? 100 : -100);
                else if (z.id.equals("volume")) nudge(dy > 0 ? 1 : -1);
                else return true;
                return false;
            });
        });
    }

    static boolean chat() { return Minecraft.getInstance().gui.screen() instanceof ChatScreen; }
    private static boolean live() { return clickable && chat(); }

    // -- what the card tells us ----------------------------------------------------

    static void begin() {
        zones.clear();
        drawnAt = System.currentTimeMillis();
    }

    static void zone(String id, int x, int y, int w, int h) { zones.add(new Zone(id, x, y, w, h)); }

    /** Where in the song the bar is being dragged to, or the real position. */
    static long position(long real, long duration) {
        return held != null && held.id.equals("seek") ? (long) (heldAt * duration) : real;
    }

    private static long length() {
        MediaSource.Now n = MediaSource.now();
        return n == null ? 0 : n.duration();
    }

    private static double local(double mx, int[] b) { return (mx - b[0]) / HudLayout.liveScale(MediaPlayer.ID); }

    private static Zone at(double mx, double my) {
        if (!live() || System.currentTimeMillis() - drawnAt > 250) return null;
        int[] b = HudLayout.bounds(MediaPlayer.ID, Minecraft.getInstance().font, false);
        double x = local(mx, b), y = (my - b[1]) / HudLayout.liveScale(MediaPlayer.ID);
        for (Zone z : zones) if (z.has(x, y)) return z;
        return null;
    }

    private static void press(Zone z, double mx) {
        switch (z.id) {
            case "seek", "volume" -> { held = z; hold(mx); }
            case "app" -> MediaPlayer.nextApp();
            default -> MediaSource.command(z.id);
        }
    }

    private static void hold(double mx) {
        int[] b = HudLayout.bounds(MediaPlayer.ID, Minecraft.getInstance().font, false);
        // The volume zone starts at its little speaker, which is not part of the slider.
        int from = held.id.equals("volume") ? held.x + SPEAKER : held.x, w = held.id.equals("volume") ? held.w - SPEAKER : held.w;
        heldAt = Math.max(0, Math.min(1, (local(mx, b) - from) / w));
        if (!held.id.equals("volume")) return;
        int v = (int) Math.round(heldAt * 100);
        long t = System.currentTimeMillis();
        boolean send = v != asked && t - sentAt > 80;
        asked = v;
        askedAt = t;
        if (send) { sentAt = t; MediaSource.command("vol " + v); }
    }

    private static int volume(MediaSource.Now n) {
        if (asked >= 0 && (held != null || System.currentTimeMillis() - askedAt < 1200)) return asked;
        return n == null ? 70 : n.caps().volume();
    }

    private static void nudge(int way) {
        MediaSource.Now n = MediaSource.now();
        if (n == null || volume(n) < 0) return;
        asked = (int) Math.max(0, Math.min(100, volume(n) + way * step));
        askedAt = System.currentTimeMillis();
        MediaSource.command("vol " + asked);
        MediaPlayer.note("Volume " + asked + "%");
    }

    // -- the strip -----------------------------------------------------------------

    private static final int SPEAKER = 12;

    private static boolean narrow(int w) { return w < 190; }

    /** Room under the card for the strip, there whether or not it is out so nothing jumps. */
    static int room(int w) { return clickable && !buttons(null).isEmpty() ? (narrow(w) && volumeBar ? 34 : 20) : 0; }

    /** How far out the strip is, 0 to 1. */
    static float shown(boolean sample) {
        return sample ? 1f : Anim.outCubic(out.to(always || chat() ? 1f : 0f, Theme.EASE_FAST));
    }

    static void draw(GuiGraphicsExtractor g, int x, int cardBottom, int w, MediaSource.Now n) {
        int room = room(w);
        if (room == 0) return;
        float p = shown(n == null);
        if (p <= .01f) return;
        int sx = x + 8, sw = w - 16, h = room - 2, y = Math.round(cardBottom - h + p * room);
        Draw.roundedRect(g, sx, y, sw, h, Theme.RADIUS_SM, Draw.alpha(Theme.bg(), .82f));
        Draw.roundedRing(g, sx, y, sw, h, Theme.RADIUS_SM, Draw.alpha(Theme.line(), .5f));
        int vol = volume(n);
        boolean bar = volumeBar && vol >= 0, two = narrow(w);
        List<String> ids = buttons(n);
        int bw = ids.size() * 20, bx = bar && !two ? sx + 6 : sx + (sw - bw) / 2;
        int[] b = n == null ? null : HudLayout.bounds(MediaPlayer.ID, Minecraft.getInstance().font, false);
        double mx = b == null ? -1 : local(mouseX, b), my = b == null ? -1 : (mouseY - b[1]) / HudLayout.liveScale(MediaPlayer.ID);
        for (String id : ids) {
            boolean can = can(id, n), hot = can && live() && mx >= bx && mx < bx + 20 && my >= y && my < y + 18;
            boolean lit = n != null && (id.equals("shuffle") && n.caps().shuffle() == 1 || id.equals("repeat") && n.caps().repeat() > 0);
            if (hot) Draw.roundedRect(g, bx + 1, y + 1, 18, 16, Theme.RADIUS_SM, Theme.hover());
            int c = !can ? Draw.alpha(Theme.dim(), .5f) : lit ? Draw.lerp(Theme.accent(), Theme.text(), .15f) : hot || id.equals("toggle") ? Theme.text() : Theme.muted();
            icon(g, id.equals("toggle") && (n == null || n.playing()) ? "pause"
                    : id.equals("repeat") && n != null && n.caps().repeat() == 1 ? "repeat1" : id, bx + 5, y + 4, c);
            if (lit) Draw.rect(g, bx + 9, y + 15, 2, 1, Theme.accent());
            if (can && p > .9f) zone(id, bx, y, 20, 18);
            bx += 20;
        }
        if (bar) {
            int vw = two ? sw - 16 : Math.min(80, sx + sw - bx - 14), vx = two ? sx + 8 : sx + sw - vw - 8, vy = two ? y + 17 : y;
            icon(g, vol == 0 ? "mute" : "speaker", vx, vy + 4, Theme.muted());
            int tx = vx + SPEAKER, tw = vw - SPEAKER, f = Math.round(tw * vol / 100f);
            Draw.roundedRect(g, tx, vy + 8, tw, 3, 1, Draw.alpha(Theme.text(), .16f));
            if (f > 0) Draw.gradient(g, tx, vy + 8, f, 3, 1, Theme.accent(), Theme.accent2(), false);
            Draw.roundedRect(g, tx + Math.max(0, Math.min(tw - 5, f - 2)), vy + 7, 5, 5, 2, Theme.text());
            if (p > .9f) zone("volume", vx, vy, vw, 18);
        }
    }

    private static List<String> buttons(MediaSource.Now n) {
        List<String> l = new ArrayList<>(5);
        if (shuffle) l.add("shuffle");
        if (back) l.add("prev");
        if (play) l.add("toggle");
        if (skip) l.add("next");
        if (repeat) l.add("repeat");
        if (l.isEmpty() && n == null && volumeBar) l.add("");      // the strip still holds the volume
        return l;
    }

    private static boolean can(String id, MediaSource.Now n) {
        if (n == null) return true;
        MediaSource.Caps c = n.caps();
        return switch (id) {
            case "shuffle" -> c.shuffle() >= 0;
            case "repeat" -> c.repeat() >= 0;
            case "next" -> c.next();
            case "prev" -> c.prev();
            default -> true;
        };
    }

    /** A few words under the cursor saying what it is on. */
    private static void tip(GuiGraphicsExtractor g, Font font, int mx, int my) {
        Zone z = held != null ? held : at(mx, my);
        MediaSource.Now n = MediaSource.now();
        if (z == null || n == null) return;
        String s = switch (z.id) {
            case "shuffle" -> n.caps().shuffle() == 1 ? "Shuffle: on" : "Shuffle: off";
            case "repeat" -> n.caps().repeat() == 1 ? "Repeat: one song" : n.caps().repeat() == 2 ? "Repeat: all" : "Repeat: off";
            case "prev" -> "Back";
            case "next" -> "Skip";
            case "toggle" -> n.playing() ? "Pause" : "Play";
            case "volume" -> "Music volume " + volume(n) + "%";
            case "seek" -> held != null ? MediaPlayer.clock((long) (heldAt * n.duration())) : "Drag to jump";
            case "app" -> "Switch app";
            case "lyrics" -> "Scroll to time the lyrics";
            default -> "";
        };
        if (s.isEmpty()) return;
        int w = font.width(s) + 8, x = Math.max(2, Math.min(g.guiWidth() - w - 2, mx + 8)), y = Math.max(2, my - 16);
        g.nextStratum();
        Draw.box(g, x, y, w, 13, Theme.RADIUS_SM, Theme.surface(), Theme.border());
        Draw.text(g, font, s, x + 4, y + 3, Theme.text());
    }

    // -- icons: 10 by 10, drawn a run at a time ---------------------------------------

    private static final java.util.Map<String, String[]> ICONS = java.util.Map.of(
            "toggle", new String[]{"..#.......", "..###.....", "..#####...", "..#######.", "..########", "..#######.", "..#####...", "..###.....", "..#......."},
            "pause", new String[]{"..###.###.", "..###.###.", "..###.###.", "..###.###.", "..###.###.", "..###.###.", "..###.###.", "..###.###.", "..###.###."},
            "next", new String[]{"", ".#.....##.", ".###...##.", ".#####.##.", ".########.", ".#####.##.", ".###...##.", ".#.....##.", ""},
            "prev", new String[]{"", ".##.....#.", ".##...###.", ".##.#####.", ".########.", ".##.#####.", ".##...###.", ".##.....#.", ""},
            "shuffle", new String[]{".......#..", "###...###.", "...#.#.#..", "....#.....", "...#.#.#..", "###...###.", ".......#.."},
            "repeat", new String[]{"......#...", ".########.", ".#....#..#", ".#.......#", "#.......#.", "#..#....#.", ".########.", "...#......"},
            "repeat1", new String[]{"......#...", ".########.", ".#....#..#", ".#..#....#", "#..##...#.", "#...#...#.", ".###.####.", "....#....."},
            "speaker", new String[]{"...#......", "..##...#..", "####.#..#.", "####..#.#.", "####..#.#.", "####.#..#.", "..##...#..", "...#......"},
            "mute", new String[]{"...#......", "..##......", "####.#..#.", "####..##..", "####..##..", "####.#..#.", "..##......", "...#......"});

    static void icon(GuiGraphicsExtractor g, String name, int x, int y, int c) {
        String[] rows = ICONS.get(name);
        if (rows == null) return;
        y += (10 - rows.length) / 2;
        for (int r = 0; r < rows.length; r++) {
            String s = rows[r];
            for (int i = 0; i < s.length(); i++) {
                if (s.charAt(i) != '#') continue;
                int e = i;
                while (e < s.length() && s.charAt(e) == '#') e++;
                Draw.rect(g, x + i, y + r, e - i, 1, c);
                i = e;
            }
        }
    }
}
