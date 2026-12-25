package co.goop.mediaplayer.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * Where each HUD element sits and how big it is. Positions are a share of the free screen
 * (0 the left or top edge, 1 the right or bottom), so they hold at any window size or GUI scale.
 */
public final class HudLayout {
    private HudLayout() { }

    /** Draws the element and returns {width, height}; with a null g it only measures. */
    public interface Renderer {
        int[] draw(GuiGraphicsExtractor g, Font font, int x, int y, boolean sample);
    }

    private static final class Element {
        final String label;
        final float defX, defY;
        final Renderer renderer;
        final BooleanSupplier used;
        float x, y, scale = 1f;
        // Where it is standing to keep clear of the HUD: moved this far from its place, and this much smaller.
        float dx, dy, fit = 1f;
        long betterSince, drawnAt;
        final Anim shown = new Anim();
        Element(String label, float x, float y, BooleanSupplier used, Renderer renderer) {
            this.used = used;
            this.label = label;
            this.x = defX = x;
            this.y = defY = y;
            this.renderer = renderer;
        }
    }

    public static final float MIN_SCALE = .5f, MAX_SCALE = 2.5f;
    private static final Map<String, Element> ELEMENTS = new LinkedHashMap<>();

    /** used: whether it is switched on, so Edit HUD has something to place. */
    public static void register(String id, String label, float x, float y, BooleanSupplier used, Renderer renderer) {
        ELEMENTS.put(id, new Element(label, x, y, used, renderer));
    }

    public static List<String> used() { return ELEMENTS.keySet().stream().filter(id -> ELEMENTS.get(id).used.getAsBoolean()).toList(); }

    public static List<String> ids() { return List.copyOf(ELEMENTS.keySet()); }
    public static String label(String id) { return ELEMENTS.get(id).label; }
    public static float fx(String id) { return ELEMENTS.get(id).x; }
    public static float fy(String id) { return ELEMENTS.get(id).y; }
    public static float scale(String id) { return ELEMENTS.get(id).scale; }

    public static void place(String id, float x, float y) {
        Element e = ELEMENTS.get(id);
        e.x = unit(x, e.defX);
        e.y = unit(y, e.defY);
    }

    public static void setScale(String id, float s) {
        if (Float.isFinite(s)) ELEMENTS.get(id).scale = Math.round(Math.max(MIN_SCALE, Math.min(MAX_SCALE, s)) * 20) / 20f;
    }

    public static void reset(String id) {
        Element e = ELEMENTS.get(id);
        e.x = e.defX;
        e.y = e.defY;
        e.scale = 1f;
    }

    private static float unit(float v, float fallback) {
        return Float.isFinite(v) ? Math.max(0f, Math.min(1f, v)) : fallback;
    }

    /** The scale it is drawn at now: its own, or less where there was no room for that. */
    public static float liveScale(String id) { return ELEMENTS.get(id).scale * ELEMENTS.get(id).fit; }

    /** Whether it is away from its own place to keep clear of something. */
    public static boolean moved(String id) { return ELEMENTS.get(id).dx != 0 || ELEMENTS.get(id).dy != 0; }

    /** {x, y, w, h} on screen right now; the sample is always in its own place. */
    public static int[] bounds(String id, Font font, boolean sample) {
        Element e = ELEMENTS.get(id);
        if (sample) return home(e, font, true, 1f);
        int[] b = home(e, font, false, e.fit);
        b[0] += Math.round(e.dx);
        b[1] += Math.round(e.dy);
        return b;
    }

    private static int[] home(Element e, Font font, boolean sample, float fit) {
        var window = Minecraft.getInstance().getWindow();
        int[] size = e.renderer.draw(null, font, 0, 0, sample);
        int w = Math.round(size[0] * e.scale * fit), h = Math.round(size[1] * e.scale * fit);
        return new int[]{Math.round(e.x * Math.max(0, window.getGuiScaledWidth() - w)),
                Math.round(e.y * Math.max(0, window.getGuiScaledHeight() - h)), w, h};
    }

    public static void draw(String id, GuiGraphicsExtractor g, Font font, boolean sample) {
        // Edit HUD draws its own samples in the same places.
        if (!sample && Minecraft.getInstance().gui.screen() instanceof EditHudScreen) return;
        Element e = ELEMENTS.get(id);
        if (!sample && !settle(e, font)) { e.shown.set(0); return; }
        int[] b = bounds(id, font, sample);
        float scale = sample ? e.scale : liveScale(id), old = Draw.opacity();
        if (!sample) Draw.opacity(old * e.shown.to(1f, Theme.EASE_FAST));
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(b[0], b[1]);
        pose.scale(scale, scale);
        e.renderer.draw(g, font, 0, 0, sample);
        pose.popMatrix();
        Draw.opacity(old);
    }

    // -- keeping clear of the HUD ------------------------------------------------------

    /** Never drawn over the player list, scoreboard, hotbar and the like. */
    public static boolean keepClear = true;

    private static final int MARGIN = 3;
    private static final float[] FITS = {1f, .85f, .7f, .55f};
    /** How long a better place has to stay free before going there, so nothing hops about with every chat line. */
    private static final long PATIENCE = 1200;

    private record Spot(float fit, int dx, int dy) {
        double away() { return Math.hypot(dx, dy); }
    }

    /**
     * Finds the element somewhere to stand, and says whether it may be drawn. In its own place if that
     * is free, or the nearest that is, smaller if it must be. It leaves at once when something turns up
     * where it is, and strolls back once there has been room for a while. The player list and titles are
     * only up for a moment, so it hides from those rather than jump away and back.
     */
    private static boolean settle(Element e, Font font) {
        long now = System.currentTimeMillis();
        long last = e.drawnAt;
        e.drawnAt = now;
        if (!keepClear) {
            e.dx = e.dy = 0;
            e.fit = 1f;
            return true;
        }
        List<Taken.Box> up = Taken.boxes(), lasting = new ArrayList<>(up);
        lasting.removeIf(b -> b.kind() == Taken.Kind.BRIEF);
        int[] at = home(e, font, false, e.fit);
        int hx = at[0], hy = at[1], w = at[2], h = at[3];
        if (hit(lasting, clampX(hx + e.dx, w), clampY(hy + e.dy, h), w, h)) {
            Spot s = search(e, font, lasting);
            e.betterSince = 0;
            if (s == null) return false;
            stand(e, s);
        } else if (moved(e)) {
            e.dx = clampX(hx + e.dx, w) - hx;
            e.dy = clampY(hy + e.dy, h) - hy;
            Spot s = search(e, font, lasting);
            boolean home = s != null && s.fit == 1f && s.dx == 0 && s.dy == 0;
            boolean better = s != null && (home || s.fit > e.fit || s.fit == e.fit && s.away() + 8 < Math.hypot(e.dx, e.dy));
            if (!better) e.betterSince = 0;
            else if (e.betterSince == 0) e.betterSince = now;
            else if (now - e.betterSince > PATIENCE) {
                float step = Theme.motionScale() <= 0 ? 1f : 1f - (float) Math.exp(-Math.min(100, now - last) / 90f);
                float dx = e.dx + (s.dx - e.dx) * step, dy = e.dy + (s.dy - e.dy) * step;
                // Straight there if the way is blocked, or it would pass over what it is avoiding.
                if (s.fit != e.fit || Math.hypot(s.dx - dx, s.dy - dy) < .5 || hit(lasting, Math.round(hx + dx), Math.round(hy + dy), w, h)) stand(e, s);
                else { e.dx = dx; e.dy = dy; }
            }
        }
        at = home(e, font, false, e.fit);
        for (Taken.Box b : up)
            if (b.kind() == Taken.Kind.BRIEF && b.hits(at[0] + Math.round(e.dx), at[1] + Math.round(e.dy), at[2], at[3])) return false;
        return true;
    }

    private static boolean moved(Element e) { return e.dx != 0 || e.dy != 0 || e.fit != 1f; }

    private static void stand(Element e, Spot s) {
        e.fit = s.fit;
        e.dx = s.dx;
        e.dy = s.dy;
    }

    private static int clampX(float x, int w) { return Math.max(0, Math.min(Minecraft.getInstance().getWindow().getGuiScaledWidth() - w, Math.round(x))); }
    private static int clampY(float y, int h) { return Math.max(0, Math.min(Minecraft.getInstance().getWindow().getGuiScaledHeight() - h, Math.round(y))); }

    private static boolean near(Taken.Box b, int x, int y, int w, int h) { return b.hits(x - MARGIN, y - MARGIN, w + MARGIN * 2, h + MARGIN * 2); }

    private static boolean hit(List<Taken.Box> boxes, int x, int y, int w, int h) {
        for (Taken.Box b : boxes) if (b.hits(x, y, w, h)) return true;
        return false;
    }

    /** Not touching anything, with a little space around it. */
    private static boolean free(List<Taken.Box> boxes, int x, int y, int w, int h) {
        for (Taken.Box b : boxes) if (near(b, x, y, w, h)) return false;
        return true;
    }

    /** The nearest free place, as big as it can be; null when there is none. */
    private static Spot search(Element e, Font font, List<Taken.Box> boxes) {
        // Clear of the mod's other parts as well, if that can be done.
        List<Taken.Box> all = new ArrayList<>(boxes);
        long now = System.currentTimeMillis();
        ELEMENTS.forEach((id, o) -> {
            if (o == e || now - o.drawnAt > 250) return;
            int[] b = bounds(id, font, false);
            all.add(new Taken.Box(Taken.Kind.PANEL, b[0], b[1], b[0] + b[2], b[1] + b[3]));
        });
        // The buttons are for when chat is open, so an open chat alone never hides the player.
        List<Taken.Box> least = new ArrayList<>(boxes);
        least.removeIf(b -> b.kind() == Taken.Kind.OPEN_CHAT);
        for (List<Taken.Box> avoid : List.of(all, boxes, least))
            for (float fit : FITS) {
                Spot s = nearest(home(e, font, false, fit), fit, avoid);
                if (s != null) return s;
            }
        return null;
    }

    /** The nearest free place is its own, or right beside something: only those need looking at. */
    private static Spot nearest(int[] at, float fit, List<Taken.Box> avoid) {
        int w = at[2], h = at[3];
        // Its own place was chosen by hand: right up against something is fine there.
        if (!hit(avoid, at[0], at[1], w, h)) return new Spot(fit, 0, 0);
        List<Integer> xs = new ArrayList<>(List.of(at[0])), ys = new ArrayList<>(List.of(at[1]));
        for (Taken.Box b : avoid) {
            xs.add(clampX(b.x0() - MARGIN - w, w));
            xs.add(clampX(b.x1() + MARGIN, w));
            ys.add(clampY(b.y0() - MARGIN - h, h));
            ys.add(clampY(b.y1() + MARGIN, h));
        }
        Spot best = null;
        for (int x : xs) for (int y : ys) {
            Spot s = new Spot(fit, x - at[0], y - at[1]);
            if ((best == null || s.away() < best.away()) && free(avoid, x, y, w, h)) best = s;
        }
        return best;
    }
}