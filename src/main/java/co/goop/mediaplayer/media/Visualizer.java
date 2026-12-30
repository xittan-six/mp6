package co.goop.mediaplayer.media;

import co.goop.mediaplayer.ui.HudLayout;
import co.goop.mediaplayer.ui.Poly;
import co.goop.mediaplayer.ui.Anim;
import co.goop.mediaplayer.ui.Draw;
import co.goop.mediaplayer.ui.Setting;
import co.goop.mediaplayer.ui.Taken;
import co.goop.mediaplayer.ui.Theme;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import java.util.TreeSet;

/**
 * Live bars that dance to whatever is playing.
 *
 * Three places to put them: popping out from under the Media Player card, floating on their
 * own anywhere (placed in Edit HUD), or running along any edges of the screen. How they
 * look is up to you: bars, rounded, LED blocks or a wave; mirrored from the middle or bass
 * to treble; theme, album, rainbow or your own colour; how many, how tall, how far apart,
 * how bright, how jumpy, peak caps and a glow.
 */
public final class Visualizer {

    private Visualizer() { }

    public static final String FLOAT_ID = "media.visualizer";

    static final String POP = "Pop out of player", FLOATING = "Floating", EDGES = "Screen edges", CIRCLE = "Album circle";
    static boolean on = true;
    static String placement = POP;
    static boolean edgeBottom = true, edgeTop, edgeLeft, edgeRight;
    static String style = "Rounded";
    static boolean mirror;
    static String colourMode = "Theme";
    static int custom = 0xFF7CF0B0;
    static double count = 32, height = 22, edgeHeight = 40, width = 170, gap = 1, opacity = 85, circle = 56,
            sensitivity = 150, threshold = 0, smoothing = 40;
    static boolean peaks = true, glow = true, onlyMusic = true, onlyApp = true, backing = true;

    // Smoothed levels, falling peaks and each band's recent average.
    private static final float[] level = new float[AudioSpectrum.BANDS], average = new float[AudioSpectrum.BANDS], peak = new float[AudioSpectrum.BANDS];
    private static long lastFrame, playedAt;
    private static String lastApp = "";
    /** The loudness lately: it falls slowly enough that the gaps between beats do not count as quiet. */
    private static float loud = AudioSpectrum.QUIET;
    private static final Anim pop = new Anim();

    static List<Setting> settings() {
        return List.of(
                new Setting.Section("Visualiser"),
                new Setting.Toggle("Visualiser", "Live bars that move with the sound your computer is playing.",
                        () -> on, v -> on = v),
                new Setting.Choice("Placement", "Under the player, floating, along the screen's edges, or around the album cover. Place it with Move on screen.",
                        List.of(POP, FLOATING, EDGES, CIRCLE), () -> placement, v -> placement = v),
                new Setting.Toggle("Bottom edge", "With Screen edges: along the bottom.", () -> edgeBottom, v -> edgeBottom = v),
                new Setting.Toggle("Top edge", "With Screen edges: along the top.", () -> edgeTop, v -> edgeTop = v),
                new Setting.Toggle("Left edge", "With Screen edges: down the left side.", () -> edgeLeft, v -> edgeLeft = v),
                new Setting.Toggle("Right edge", "With Screen edges: down the right side.", () -> edgeRight, v -> edgeRight = v),
                new Setting.Choice("Bar style", "Four kinds of bar, one smooth line, or sparks that burst on the beat.", List.of("Bars", "Rounded", "Blocks", "Wave", "Line", "Particles"),
                        () -> style, v -> style = v),
                new Setting.Toggle("Mirror", "Bass in the middle, treble out to both ends.", () -> mirror, v -> mirror = v),
                new Setting.Choice("Bar colours",
                        "Theme colours, the cover's colour, a gradient of the cover's colours across the bars, a moving rainbow, or your own.",
                        List.of("Theme", "Album", "Album gradient", "Rainbow", "Custom"), () -> colourMode, v -> colourMode = v),
                new Setting.Color("Custom bar colour", "Used when Bar colours is Custom. Chroma cycles through every colour.",
                        () -> custom, v -> custom = v),
                new Setting.Slider("Bar count", "How many bars.", 8, 96, 4, () -> count, v -> count = v, ""),
                new Setting.Slider("Bar height", "How tall the bars can grow, popped out or floating.", 8, 80, 2,
                        () -> height, v -> height = v, "px"),
                new Setting.Slider("Floating width", "How wide the floating bars are.", 60, 400, 10,
                        () -> width, v -> width = v, "px"),
                new Setting.Slider("Circle size", "How big the cover is inside the album circle.", 30, 140, 2,
                        () -> circle, v -> circle = v, "px"),
                new Setting.Slider("Edge height", "How far into the screen the edge bars can reach.", 10, 140, 5,
                        () -> edgeHeight, v -> edgeHeight = v, "px"),
                new Setting.Slider("Bar gap", "Space between bars.", 0, 4, 1, () -> gap, v -> gap = v, "px"),
                new Setting.Slider("Bar opacity", "How solid the bars are.", 10, 100, 5, () -> opacity, v -> opacity = v, "%"),
                new Setting.Slider("Sensitivity", "How strongly the bars react. 100% is the plain reading; higher brings up quiet sounds and hits harder on the beat, lower keeps only the loud ones.", 50, 400, 10,
                        () -> sensitivity, v -> sensitivity = v, "%"),
                new Setting.Slider("Threshold", "How loud the sound has to be before the bars move. 0 picks up everything, even very quiet music; 100 only the loudest.", 0, 100, 1,
                        () -> threshold, v -> threshold = v, "%"),
                new Setting.Slider("Smoothing", "Low is snappy and jumpy, high is smooth and flowing.", 0, 100, 5,
                        () -> smoothing, v -> smoothing = v, "%"),
                new Setting.Toggle("Peak caps", "A small cap that floats down after each bar's highest point.", () -> peaks, v -> peaks = v),
                new Setting.Toggle("Bar glow", "A soft glow behind the bars that pulses with the beat.", () -> glow, v -> glow = v),
                new Setting.Toggle("Floating backing", "A dark card behind the floating bars.", () -> backing, v -> backing = v),
                new Setting.Toggle("Only while music plays",
                        "Hide the bars unless the player shows something playing. Off: they react to any sound, game sounds included.",
                        () -> onlyMusic, v -> onlyMusic = v),
                new Setting.Toggle("Ignore game sounds",
                        "With Only while music plays: listen to the music app alone, so loud game sounds and calls don't flatten the bars. Needs Windows 10 version 2004 or later.",
                        () -> onlyApp, v -> onlyApp = v));
    }

    static void init() {
        // Edge bars sit under the hotbar and hearts, and stop short of everything else.
        HudElementRegistry.addFirst(Identifier.fromNamespaceAndPath("mediaplayer", "media_visualizer_edges"), (g, delta) -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.gui.hud.isHidden() || mc.player == null || !EDGES.equals(placement)) return;
            float p = shown();
            if (p <= .01f) return;
            int sw = mc.getWindow().getGuiScaledWidth(), sh = mc.getWindow().getGuiScaledHeight();
            int eh = (int) edgeHeight;
            float[] v = levels(false);
            if (edgeBottom) edge(g, 0, sh - eh, sw, eh, 0, v, p);
            if (edgeTop) edge(g, 0, 0, sw, eh, 1, v, p);
            if (edgeLeft) edge(g, 0, 0, eh, sh, 2, v, p);
            if (edgeRight) edge(g, sw - eh, 0, eh, sh, 3, v, p);
        });
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("mediaplayer", "media_visualizer"), (g, delta) -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.gui.hud.isHidden() || mc.player == null || !floating() || shown() <= .01f) return;
            HudLayout.draw(FLOAT_ID, g, mc.font, false);
        });
        HudLayout.register(FLOAT_ID, "Visualiser", .5f, .9f, Visualizer::floating, Visualizer::drawFloating);
    }

    /** Whether the bars are set to float on their own, so Edit HUD has them to place. */
    static boolean floating() { return on && (FLOATING.equals(placement) || CIRCLE.equals(placement)); }

    /** Whether the bars should be up, 0 to 1 with the pop in and out. */
    static float shown() {
        boolean want = on && MediaPlayer.enabled();
        if (want && onlyMusic) {
            MediaSource.Now n = MediaSource.now();
            long t = System.currentTimeMillis();
            if (n != null && n.playing()) playedAt = t;
            // Apps say they stopped for a moment between two songs; that is not worth folding away for.
            want = n != null && t - playedAt < 1200;
        }
        float m = Theme.motionScale();
        if (m <= 0) { pop.set(want ? 1f : 0f); return want ? 1f : 0f; }
        return Anim.outCubic(Math.max(0f, Math.min(1f, pop.to(want ? 1f : 0f, Theme.EASE_FAST * .6f))));
    }

    /** The app the bars listen to, or nothing for every sound there is. */
    static String source() {
        MediaSource.Now n = MediaSource.now();
        if (!onlyMusic || !onlyApp) lastApp = "";
        else if (n != null) lastApp = n.app();
        return lastApp;
    }

    /** Keeps the audio helper running while the bars could be wanted. */
    static boolean wanted() {
        return on && MediaPlayer.enabled();
    }

    private static int[] drawFloating(GuiGraphicsExtractor g, Font font, int x, int y, boolean sample) {
        if (CIRCLE.equals(placement)) {
            int d = (int) circle, all = d + 2 * ((int) height + 4);
            if (g != null) ring(g, font, x + all / 2, y + all / 2, d, levels(sample), sample ? 1f : shown(), sample);
            return new int[]{all, all};
        }
        int w = (int) width, h = (int) height + (backing ? 8 : 0);
        if (g == null) return new int[]{w, h};
        float p = sample ? 1f : shown();
        if (backing) {
            Draw.roundedRect(g, x, y, w, h, Theme.RADIUS_SM, Draw.alpha(Theme.bg(), .72f * p));
            Draw.roundedRing(g, x, y, w, h, Theme.RADIUS_SM, Draw.alpha(Theme.line(), .45f * p));
            bars(g, x + 4, y + 4, w - 8, h - 8, 0, levels(sample), p);
        } else {
            bars(g, x, y, w, h, 0, levels(sample), p);
        }
        return new int[]{w, h};
    }

    /**
     * Under the Media Player card: a strip that slides down out of it when music starts and
     * back in when it stops. Drawn before the card, so the card covers it while tucked away.
     */
    static int popHeight() {
        return on && POP.equals(placement) ? (int) height + 8 : 0;
    }

    /** inCard: how far the bars have moved up into the card in place of lyrics, 0 to 1. */
    static void drawPop(GuiGraphicsExtractor g, int x, int cardBottom, int w, float inCard, boolean sample) {
        int ph = popHeight();
        if (ph == 0) return;
        float p = sample ? 1f : shown() * (1f - inCard);
        if (p <= .01f) return;
        int sx = x + 8, sw = w - 16;
        // Tucked behind the card's bottom edge at 0, hanging just below it at 1.
        int top = Math.round(cardBottom - ph + p * (ph + 2));
        Draw.roundedRect(g, sx, top, sw, ph, Theme.RADIUS_SM, Draw.alpha(Theme.bg(), .74f));
        Draw.roundedRing(g, sx, top, sw, ph, Theme.RADIUS_SM, Draw.alpha(Theme.line(), .45f));
        bars(g, sx + 4, top + 4, sw - 8, ph - 8, 0, levels(sample), p);
    }

    /** On the card itself, filling the room lyrics would have had. */
    static void drawInCard(GuiGraphicsExtractor g, int x, int y, int w, int h, float p) {
        if (p <= .01f) return;
        // The glow reaches past the bars: kept off the title above.
        g.enableScissor(x - 8, y - 3, x + w + 8, y + h + 5);
        bars(g, x, y, w, h, 0, levels(false), p);
        g.disableScissor();
    }

    // ── levels ───────────────────────────────────────────────────────────────

    /** This frame's smoothed levels; a made-up dance for Edit HUD's sample. */
    private static float[] levels(boolean sample) {
        if (sample) {
            float[] v = new float[AudioSpectrum.BANDS];
            double t = System.currentTimeMillis() / 1000.0;
            for (int i = 0; i < v.length; i++) {
                double f = i / (double) v.length;
                v[i] = (float) Math.max(0, Math.min(1, .55 - f * .35 + .3 * Math.sin(t * 5 + i * .22) * Math.sin(t * 1.7 + i * .065)
                        + (i < 12 ? .25 * Math.max(0, Math.sin(t * 7.5)) : 0)));
            }
            return v;
        }
        update();
        return level;
    }

    /** Once a frame: rise quickly toward the newest reading, fall back at a pace set by Smoothing. */
    private static void update() {
        long now = System.nanoTime();
        float dt = lastFrame == 0 ? 0 : Math.min(.1f, (now - lastFrame) / 1e9f);
        if (dt < .002f && lastFrame != 0) return;
        lastFrame = now;
        float[] raw = AudioSpectrum.bands();
        float s = (float) smoothing / 100f, gain = (float) sensitivity / 100f;
        float rise = 1f - (float) Math.pow(1f - (.98f - s * .45f), dt * 60f);
        float fall = 4.8f - s * 3.6f;
        // Sensitivity bends the curve instead of multiplying: quiet detail comes up, the loudest
        // stays the loudest, and a steady sound is never cut off flat at the top. 100% is the plain reading.
        // On top of that, a band jumping above its own recent average gets a kick, so beats stand out.
        // Under the threshold the bars sink rather than cut out. Even 0 leaves out the hiss between songs.
        loud = Math.max(AudioSpectrum.loudness(), loud - 30f * dt);
        float heard = Math.max(0f, Math.min(1f, (loud + 94f - (float) threshold * .74f) / 10f));
        float curve = 1f / gain, settle = 1f - (float) Math.exp(-dt / .35f);
        for (int i = 0; i < level.length; i++) {
            float kick = Math.max(0, raw[i] * heard - average[i]) * .6f * gain;
            average[i] += (raw[i] * heard - average[i]) * settle;
            float target = Math.min(1f, (float) Math.pow(raw[i] * heard, curve) + kick);
            level[i] = target > level[i] ? level[i] + (target - level[i]) * rise : Math.max(target, level[i] - fall * dt);
            peak[i] = Math.max(level[i], peak[i] - .45f * dt);
        }
    }

    // ── drawing ──────────────────────────────────────────────────────────────

    /** How far past the bars their glow reaches. */
    private static final int SPILL = 24;
    /** The same bars are being drawn again in another part of the edge: nothing should move on. */
    private static boolean again;

    /** Bars along an edge of the screen, cut short wherever part of the HUD other than the hotbar is in the way. */
    private static void edge(GuiGraphicsExtractor g, int x, int y, int w, int h, int dir, float[] v, float pop) {
        boolean across = dir < 2;
        int length = across ? w : h, reach = (across ? h : w) + SPILL;
        // Each as {from, to} along the edge and how far in from it.
        List<int[]> blocks = new ArrayList<>();
        TreeSet<Integer> cuts = new TreeSet<>(List.of(0, length));
        if (HudLayout.keepClear) for (Taken.Box b : Taken.boxes()) {
            if (b.kind() == Taken.Kind.BASE) continue;
            int from = Math.max(0, across ? b.x0() - x : b.y0() - y), to = Math.min(length, across ? b.x1() - x : b.y1() - y);
            int in = Math.max(0, switch (dir) { case 0 -> y + h - b.y1(); case 1 -> b.y0() - y; case 2 -> b.x0() - x; default -> x + w - b.x1(); });
            if (from >= to || in >= reach) continue;
            blocks.add(new int[]{from, to, in});
            cuts.add(from);
            cuts.add(to);
        }
        if (blocks.isEmpty()) { bars(g, x, y, w, h, dir, v, pop); return; }
        for (int from : cuts) {
            Integer to = cuts.higher(from);
            if (to == null) break;
            int in = reach;
            for (int[] b : blocks) if (b[0] < to && b[1] > from) in = Math.min(in, b[2]);
            if (in == 0) continue;
            switch (dir) {
                case 0 -> g.enableScissor(x + from, y + h - in, x + to, y + h);
                case 1 -> g.enableScissor(x + from, y, x + to, y + in);
                case 2 -> g.enableScissor(x, y + from, x + in, y + to);
                default -> g.enableScissor(x + w - in, y + from, x + w, y + to);
            }
            bars(g, x, y, w, h, dir, v, pop);
            g.disableScissor();
            again = true;
        }
        again = false;
    }

    /**
     * Bars in a box. dir: 0 grow up from the bottom, 1 down from the top, 2 right from the
     * left, 3 left from the right. pop scales them in as they appear.
     */
    static void bars(GuiGraphicsExtractor g, int x, int y, int w, int h, int dir, float[] src, float pop) {
        boolean across = dir < 2;
        int length = across ? w : h, depth = across ? h : w;
        int gp = (int) gap;
        int n = Math.max(2, Math.min((int) count, length / (gp + 1)));
        float slot = (length + gp) / (float) n;
        float alpha = (float) opacity / 100f;
        float old = Draw.opacity(Draw.opacity() * alpha * Math.min(1f, pop * 1.5f));

        if (glow && Theme.decorative()) {
            float avg = 0;
            for (float v : src) avg += v;
            avg /= src.length;
            Draw.glow(g, x, y, w, h, Theme.RADIUS_SM, colour(.5f, avg), Math.min(1f, avg * 1.4f) * .7f);
        }
        if (style.equals("Particles")) {
            sparks(g, x, y, w, h, dir, length, depth, src, pop);
            Draw.opacity(old);
            return;
        }
        if (style.equals("Line")) {
            line(g, x, y, w, h, dir, n, slot, depth, src, pop);
            Draw.opacity(old);
            return;
        }
        for (int i = 0; i < n; i++) {
            float pos = n == 1 ? 0 : i / (float) (n - 1);
            // The stretch of the spectrum this bar stands for.
            float mid = mirror ? Math.abs(i + .5f - n / 2f) * 2f / n : (i + .5f) / n, half = (mirror ? 1f : .5f) / n;
            float lo = Math.max(0f, mid - half), hi = Math.min(1f, mid + half);
            float v = sample(src, lo, hi) * pop;
            float pk = peaks ? sample(peak, lo, hi) * pop : 0;
            int a = Math.round(i * slot), b = Math.round((i + 1) * slot) - gp;
            int thick = Math.max(1, b - a);
            int len = Math.max(1, Math.round(v * depth));
            int c = colour(pos, v);
            int tip = Draw.lerp(c, 0xFFFFFFFF, .25f);
            drawBar(g, x, y, w, h, dir, a, thick, len, c, tip);
            if (peaks && pk > v + .02f) {
                int pl = Math.min(depth - 1, Math.round(pk * depth));
                rectAlong(g, x, y, w, h, dir, a, thick, pl, 1, Draw.alpha(tip, .9f));
            }
        }
        Draw.opacity(old);
    }

    /** The level of bar i of n: its own stretch of the spectrum, mirrored if asked. */
    private static float at(float[] src, int i, int n) {
        float mid = mirror ? Math.abs(i + .5f - n / 2f) * 2f / n : (i + .5f) / n, half = (mirror ? 1f : .5f) / n;
        return sample(src, Math.max(0f, mid - half), Math.min(1f, mid + half));
    }

    private static float px(int dir, int x, int w, float along, float out) { return dir < 2 ? x + along : dir == 2 ? x + out : x + w - out; }
    private static float py(int dir, int y, int h, float along, float out) { return dir > 1 ? y + along : dir == 1 ? y + out : y + h - out; }

    /** One smooth curve through the tops of the bars, a wash of colour under it, the peaks as a fainter line. */
    private static void line(GuiGraphicsExtractor g, int x, int y, int w, int h, int dir, int n, float slot, int depth, float[] src, float pop) {
        final int fine = 5;
        int m = (n - 1) * fine + 1;
        float[] top = new float[n], hold = new float[n];
        for (int i = 0; i < n; i++) { top[i] = at(src, i, n) * pop; hold[i] = at(peak, i, n) * pop; }
        float[] xs = new float[m], ys = new float[m], hx = new float[m], hy = new float[m];
        int[] c = new int[m], faint = new int[m];
        // The ends reach the box's edges, so the line spans all of it.
        float step = slot * n / (n - 1), room = depth - 2;
        Poly under = new Poly(), over = new Poly();
        for (int i = 0; i < m; i++) {
            float along = Math.min(dir < 2 ? w : h, i * step / fine), v = curve(top, i / fine, i % fine / (float) fine), pos = i / (float) (m - 1);
            float k = 1 + v * room;
            xs[i] = px(dir, x, w, along, k);
            ys[i] = py(dir, y, h, along, k);
            c[i] = Draw.lerp(colour(pos, v), 0xFFFFFFFF, .2f);
            float q = 1 + curve(hold, i / fine, i % fine / (float) fine) * room;
            hx[i] = px(dir, x, w, along, q);
            hy[i] = py(dir, y, h, along, q);
            faint[i] = Draw.alpha(c[i], .4f);
            if (i == 0) continue;
            float before = Math.min(dir < 2 ? w : h, (i - 1) * step / fine);
            under.quad(xs[i - 1], ys[i - 1], Draw.alpha(c[i - 1], .4f), xs[i], ys[i], Draw.alpha(c[i], .4f),
                    px(dir, x, w, along, 0), py(dir, y, h, along, 0), Draw.alpha(c[i], .05f),
                    px(dir, x, w, before, 0), py(dir, y, h, before, 0), Draw.alpha(c[i - 1], .05f));
        }
        under.submit(g);
        if (peaks && src == level) over.ribbon(hx, hy, faint, .6f);
        over.ribbon(xs, ys, c, 1.2f);
        over.submit(g);
    }

    /** A curve that passes through every point (Catmull-Rom), kept from dipping under 0. */
    private static float curve(float[] p, int i, float t) {
        int n = p.length;
        float a = p[Math.max(0, i - 1)], b = p[Math.min(n - 1, i)], c = p[Math.min(n - 1, i + 1)], d = p[Math.min(n - 1, i + 2)];
        float v = .5f * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t * t * t);
        return Math.max(0, Math.min(1, v));
    }

    /** Bars standing out from the cover all the way round: bass at the top, treble at the bottom, both sides alike. */
    private static void ring(GuiGraphicsExtractor g, Font font, int cx, int cy, int d, float[] src, float pop, boolean sample) {
        float old = Draw.opacity(Draw.opacity() * (float) opacity / 100f * Math.min(1f, pop * 1.5f));
        float r = d / 2f + 2, bass = 0;
        for (int i = 0; i < 16; i++) bass += src[i] / 16f;
        if (glow && Theme.decorative()) Draw.glow(g, cx - d / 2, cy - d / 2, d, d, d / 2, colour(.2f, bass), Math.min(1f, bass * 1.4f) * .8f);
        int n = Math.max(12, (int) count) & ~1, half = n / 2;
        boolean smooth = style.equals("Line") || style.equals("Wave");
        Poly p = new Poly();
        int m = smooth ? n * 4 + 1 : n;
        float[] tops = new float[half + 1];
        for (int i = 0; i <= half; i++) tops[i] = sample(src, Math.max(0f, (i - .5f) / half), Math.min(1f, (i + .5f) / half)) * pop;
        // Both sides meet at the top: level it there, or the curve comes to a dent.
        if (smooth) tops[0] = tops[1] = Math.max(tops[0], tops[1]);
        float[] xs = new float[m], ys = new float[m];
        int[] cs = new int[m];
        float thick = Math.max(.8f, (float) (Math.PI * 2 * r / n - gap));
        for (int i = 0; i < m; i++) {
            float turn = i / (float) (smooth ? m - 1 : m), f = turn <= .5f ? turn * 2 : 2 - turn * 2;
            float v = smooth ? curve(tops, (int) (f * half), f * half - (int) (f * half)) : tops[Math.min(half, Math.round(f * half))];
            double a = turn * Math.PI * 2 - Math.PI / 2;
            float ca = (float) Math.cos(a), sa = (float) Math.sin(a), to = r + 1 + v * (float) height;
            int c = colour(f, v);
            if (smooth) {
                xs[i] = cx + ca * to;
                ys[i] = cy + sa * to;
                cs[i] = c;
            } else {
                p.bar(cx + ca * r, cy + sa * r, Draw.alpha(c, .75f), cx + ca * to, cy + sa * to, Draw.lerp(c, 0xFFFFFFFF, .25f), thick);
                if (style.equals("Particles") && v > .3f) p.dot(cx + ca * (to + 2 + v * 3), cy + sa * (to + 2 + v * 3), .8f, c);
            }
        }
        if (smooth) p.ribbon(xs, ys, cs, 1.4f);
        p.submit(g);
        Draw.opacity(old * Math.min(1f, pop * 1.5f));
        MediaPlayer.cover(g, font, cx - d / 2, cy - d / 2, d, d / 2, sample);
        Draw.opacity(old);
    }

    // -- sparks --------------------------------------------------------------------

    /** One spark, placed as shares of its box so it fits any size: along it, and out from its base. */
    private static final class Spark { float a, o, va, vo, age, life, size; }

    @SuppressWarnings("unchecked")
    private static final List<Spark>[] SPARKS = new List[]{new ArrayList<Spark>(), new ArrayList<Spark>(), new ArrayList<Spark>(), new ArrayList<Spark>()};
    private static final long[] sparkAt = new long[4];
    private static final float[] usual = new float[4], due = new float[4];
    private static final int MAX_SPARKS = 320;
    private static final Random RANDOM = new Random();

    /**
     * Sparks thrown up from the base. Loud parts of the sound send up a steady few from their own
     * place along it; a bass hit well above the last moment's usual throws a burst from all along.
     */
    private static void sparks(GuiGraphicsExtractor g, int x, int y, int w, int h, int dir, int length, int depth, float[] src, float pop) {
        List<Spark> all = SPARKS[dir];
        long now = System.nanoTime();
        float dt = again ? 0 : Math.min(.05f, (now - sparkAt[dir]) / 1e9f), bass = 0;
        sparkAt[dir] = now;
        for (int i = 0; i < 16; i++) bass += src[i] / 16f;
        int burst = !again && bass > .25f && bass > usual[dir] * 1.35f + .05f ? (int) (length / 9f * Math.min(1f, bass + .3f)) : 0;
        usual[dir] += (bass - usual[dir]) * Math.min(1f, dt * (burst > 0 ? 14 : 5));
        for (int i = 0; i < burst; i++) spark(all, RANDOM.nextFloat(), .8f + RANDOM.nextFloat() * .9f, 3);
        due[dir] = Math.min(60, due[dir] + dt * length * 1.5f);
        for (; due[dir] >= 1; due[dir]--) {
            float a = RANDOM.nextFloat(), band = mirror ? Math.abs(a - .5f) * 2 : a, v = sample(src, band, band);
            if (RANDOM.nextFloat() < v * v * 1.8f) spark(all, a, .45f + v * (.6f + RANDOM.nextFloat() * .5f), 2.2f);
        }
        Poly p = new Poly();
        for (Iterator<Spark> it = all.iterator(); it.hasNext(); ) {
            Spark s = it.next();
            s.age += dt;
            s.vo -= 1.5f * dt;
            s.a += s.va * dt;
            s.o += s.vo * dt;
            if (s.age > s.life || s.o < 0 || s.a < 0 || s.a > 1) { it.remove(); continue; }
            float left = 1 - s.age / s.life, r = s.size * (.5f + .5f * left) / 2;
            int c = Draw.lerp(colour(s.a, 1), 0xFFFFFFFF, .45f * left);
            p.dot(px(dir, x, w, s.a * length, Math.min(1f, s.o) * depth), py(dir, y, h, s.a * length, Math.min(1f, s.o) * depth), r, Draw.alpha(c, Math.min(1f, left * 1.8f) * pop));
        }
        // A thin glow along the base, so there is something there between beats.
        int parts = 24;
        for (int i = 0; i < parts; i++) {
            float a = i / (float) parts, b = (i + 1) / (float) parts, v = at(src, i, parts) * pop;
            int c = Draw.alpha(colour(a, v), .25f + .6f * v);
            p.bar(px(dir, x, w, a * length, .8f), py(dir, y, h, a * length, .8f), c, px(dir, x, w, b * length, .8f), py(dir, y, h, b * length, .8f), c, .8f + v);
        }
        p.submit(g);
    }

    private static void spark(List<Spark> all, float a, float up, float size) {
        if (all.size() >= MAX_SPARKS) return;
        Spark s = new Spark();
        s.a = a;
        s.va = (RANDOM.nextFloat() - .5f) * .12f;
        s.vo = up * 1.15f;
        s.life = .5f + RANDOM.nextFloat() * .7f;
        s.size = size * (.7f + RANDOM.nextFloat() * .6f);
        all.add(s);
    }

    private static void drawBar(GuiGraphicsExtractor g, int x, int y, int w, int h, int dir, int a, int thick, int len, int c, int tip) {
        switch (style) {
            case "Blocks" -> {
                for (int s = 0; s < len; s += 3) rectAlong(g, x, y, w, h, dir, a, thick, s, Math.min(2, len - s), Draw.lerp(c, tip, s / (float) Math.max(1, len)));
            }
            case "Wave" -> {
                rectAlong(g, x, y, w, h, dir, a, thick, 0, len, Draw.alpha(c, .28f));
                rectAlong(g, x, y, w, h, dir, a, thick, Math.max(0, len - 2), 2, tip);
            }
            case "Bars" -> gradientAlong(g, x, y, w, h, dir, a, thick, len, 0, c, tip);
            default -> gradientAlong(g, x, y, w, h, dir, a, thick, len, Math.min(3, Math.min(thick, len) / 2), c, tip);
        }
    }

    /** A rect along a bar: from {@code from} to {@code from + len} out from the bar's base. */
    private static void rectAlong(GuiGraphicsExtractor g, int x, int y, int w, int h, int dir, int a, int thick, int from, int len, int c) {
        if (len <= 0) return;
        switch (dir) {
            case 0 -> Draw.rect(g, x + a, y + h - from - len, thick, len, c);
            case 1 -> Draw.rect(g, x + a, y + from, thick, len, c);
            case 2 -> Draw.rect(g, x + from, y + a, len, thick, c);
            default -> Draw.rect(g, x + w - from - len, y + a, len, thick, c);
        }
    }

    /** A whole bar, its colour brightening toward the tip. */
    private static void gradientAlong(GuiGraphicsExtractor g, int x, int y, int w, int h, int dir, int a, int thick, int len, int r, int base, int tip) {
        int dim = Draw.alpha(base, .75f);
        switch (dir) {
            case 0 -> Draw.gradient(g, x + a, y + h - len, thick, len, r, tip, dim, true);
            case 1 -> Draw.gradient(g, x + a, y, thick, len, r, dim, tip, true);
            case 2 -> Draw.gradient(g, x, y + a, len, thick, r, dim, tip, false);
            default -> Draw.gradient(g, x + w - len, y + a, len, thick, r, tip, dim, false);
        }
    }

    /**
     * The level of the stretch lo..hi (0 to 1) of the spectrum: the loudest band in it. Bars
     * share their edges, so a note never falls between two of them. With more bars than bands
     * it is the point between the two nearest bands instead.
     */
    private static float sample(float[] src, float lo, float hi) {
        float a = lo * src.length, b = hi * src.length;
        if (b - a >= 1f) {
            float best = 0;
            int to = Math.min(src.length, (int) Math.ceil(b - .001f));
            for (int i = Math.max(0, (int) (a + .001f)); i < to; i++) best = Math.max(best, src[i]);
            return best;
        }
        float f = Math.max(0, Math.min(src.length - 1, (a + b) / 2 - .5f));
        int i = Math.min(src.length - 2, (int) f);
        float t = f - i;
        return src[i] * (1 - t) + src[i + 1] * t;
    }
    private static int colour(float pos, float v) {
        return switch (colourMode) {
            case "Album" -> Draw.lerp(MediaPlayer.tint() != 0 ? MediaPlayer.tint() : Theme.accent(), Theme.accent2(), pos * .6f);
            case "Album gradient" -> {
                // The cover's colours from left to right, spread across the bars.
                int[] stops = MediaPlayer.barGradient();
                if (stops == null) yield Draw.lerp(Theme.accent(), Theme.accent2(), pos);
                float at = Math.max(0, Math.min(1, pos)) * (stops.length - 1);
                int i = Math.min(stops.length - 2, (int) at);
                yield Draw.lerp(stops[i], stops[i + 1], at - i);
            }
            case "Rainbow" -> 0xFF000000 | (Mth.hsvToRgb((pos * .8f + (System.currentTimeMillis() % 8000) / 8000f) % 1f, .62f, 1f) & 0xFFFFFF);
            case "Custom" -> Setting.Color.live(custom) == 0 ? Theme.accent() : 0xFF000000 | (Setting.Color.live(custom) & 0xFFFFFF);
            default -> Draw.lerp(Theme.accent(), Theme.accent2(), pos);
        };
    }
}
