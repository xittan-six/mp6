package co.goop.mediaplayer.ui;

import java.util.List;

/**
 * The design tokens every screen draws with: the palette in use, the surfaces derived from
 * it, the semantic colours built on those, and the geometry and motion everything shares.
 *
 * <h2>One source of colour</h2>
 * Nothing in the GUI names a colour. A card asks for {@link #card()}, a switch for
 * {@link #accent()}, a label for {@link #muted()}; the palette decides what those are. A new
 * palette therefore restyles every screen, popup, toast and readout without a call site
 * knowing, and a component cannot drift out of the theme by accident.
 *
 * <h2>Theme changes are animated</h2>
 * Every base token is held twice, where it was and where it is going, and read through a
 * cross-fade. Switching palette eases the whole interface from one to the other over
 * {@link #THEME_MS} instead of cutting, and anything built from tokens (gradients, glows,
 * borders) follows for free. Outside a change the read is a single array load.
 *
 * Derived surfaces are cached on swap, not solved per call: each one is a 20-step binary
 * search over a contrast function, and a card asks for several of them.
 */
public final class Theme {

    private Theme() {
    }

    // ── tokens ────────────────────────────────────────────────────────────────

    private static final int BG = 0, INPUT = 1, HAIR = 2, SURFACE = 3, LINE = 4, RAISED = 5, HOVER = 6,
            TEXT = 7, MUTED = 8, DIM = 9, ACCENT = 10, ACCENT2 = 11, POS = 12, NEG = 13, OBS = 14, CROWN = 15,
            COUNT = 16;

    private static Palette current = Palette.SLIME;
    private static final int[] from = new int[COUNT], to = new int[COUNT], shown = new int[COUNT];
    private static long changedAt = Long.MIN_VALUE;
    /** The last frame's blend, so a frame of a few hundred reads blends once, not per read. */
    private static long blendedAt = -1;
    private static boolean settled = true;

    /** How long a palette change takes to wash across the interface. */
    public static final float THEME_MS = 460f;

    static {
        fill(to, current);
        System.arraycopy(to, 0, from, 0, COUNT);
        System.arraycopy(to, 0, shown, 0, COUNT);
    }

    private static void fill(int[] out, Palette p) {
        out[BG] = p.ground();
        out[INPUT] = p.input();
        out[HAIR] = p.hair();
        out[SURFACE] = p.surface();
        out[LINE] = p.line();
        out[RAISED] = p.raised();
        out[HOVER] = p.hover();
        out[TEXT] = p.textColor();
        out[MUTED] = p.mutedColor();
        out[DIM] = p.dimColor();
        out[ACCENT] = p.accentColor();
        out[ACCENT2] = p.accent2Color();
        out[POS] = p.posColor();
        out[NEG] = p.negColor();
        out[OBS] = p.obsColor();
        out[CROWN] = p.crownColor();
    }

    public static Palette palette() {
        return current;
    }

    public static List<Palette> palettes() {
        return Palette.ALL;
    }

    /** Switch palette, cross-fading every token from what is on screen now. */
    public static void set(Palette p) {
        if (p == null || p == current) return;
        // Start from what is showing, so a second click mid-change turns round smoothly.
        tokens();
        System.arraycopy(shown, 0, from, 0, COUNT);
        current = p;
        fill(to, p);
        changedAt = System.nanoTime();
        settled = false;
        blendedAt = -1;
    }

    /** Switch palette with no transition: loading the config must not animate on startup. */
    public static void apply(Palette p) {
        if (p == null) return;
        current = p;
        fill(to, p);
        System.arraycopy(to, 0, from, 0, COUNT);
        System.arraycopy(to, 0, shown, 0, COUNT);
        settled = true;
    }

    /** 0..1 through the current palette change; 1 when none is running. */
    public static float transition() {
        if (settled) return 1f;
        float ms = THEME_MS * motionScale();
        if (ms <= 0f) return 1f;
        return Math.min(1f, (System.nanoTime() - changedAt) / 1e6f / ms);
    }

    private static int[] tokens() {
        if (settled) return to;
        long frame = System.nanoTime() / 4_000_000L; // re-blend at most every 4ms
        if (frame == blendedAt) return shown;
        blendedAt = frame;
        float t = transition();
        if (t >= 1f) {
            settled = true;
            System.arraycopy(to, 0, shown, 0, COUNT);
            return to;
        }
        float e = Anim.inOutCubic(t);
        for (int i = 0; i < COUNT; i++) shown[i] = Draw.lerp(from[i], to[i], e);
        return shown;
    }

    private static int tok(int i) {
        return tokens()[i];
    }

    // ── ground ────────────────────────────────────────────────────────────────
    public static int bg()      { return tok(BG); }
    public static int surface() { return tok(SURFACE); }
    public static int raised()  { return tok(RAISED); }
    public static int hover()   { return tok(HOVER); }
    public static int input()   { return tok(INPUT); }
    public static int line()    { return tok(LINE); }
    public static int hair()    { return tok(HAIR); }

    // ── meaning ───────────────────────────────────────────────────────────────
    public static int text()    { return tok(TEXT); }
    public static int muted()   { return tok(MUTED); }
    public static int dim()     { return tok(DIM); }
    public static int accent()  { return tok(ACCENT); }
    /** The accent's partner, for gradients: never used alone, so it cannot carry meaning. */
    public static int accent2() { return tok(ACCENT2); }
    public static int pos()     { return tok(POS); }
    public static int neg()     { return tok(NEG); }
    public static int obs()     { return tok(OBS); }
    /** The mascot's crown, the one brand colour that is not the accent. */
    public static int crown()   { return tok(CROWN); }

    public static Palette.Motif motif() { return current.motif(); }

    // ── semantic, built from the tokens above ─────────────────────────────────
    // Kept as methods rather than more tokens so they follow a palette change exactly.

    /** Text or an icon sitting on a solid accent fill. */
    public static int onAccent() { return Draw.lerp(bg(), 0xFF000000, .35f); }
    /** A wash of accent, for selected rows and enabled cards. */
    public static int accentSoft() { return Draw.alpha(accent(), .14f); }
    /** A module card at rest. */
    public static int card() { return Draw.alpha(raised(), .62f); }
    /** A module card under the cursor. */
    public static int cardHot() { return Draw.alpha(hover(), .78f); }
    /** A card's rim at rest. */
    public static int border() { return Draw.alpha(line(), .72f); }
    /** A rim being pointed at. */
    public static int borderHot() { return Draw.lerp(line(), muted(), .45f); }
    /** The colour of drop shadows: near-black, tinted by the ground so it is never grey. */
    public static int shadow() { return Draw.lerp(bg(), 0xFF000000, .75f); }
    /** Section labels in the sidebar and above groups. */
    public static int label() { return Draw.lerp(dim(), muted(), .35f); }

    /**
     * Wash over the game behind the panel.
     *
     * Lighter on a light palette: a near-black scrim under a near-white panel is a
     * hard edge that makes the panel look pasted on rather than sitting above.
     */
    public static int scrim() {
        return current.light() ? 0x99202020 : Draw.alpha(Draw.lerp(bg(), 0xFF000000, .6f), .70f);
    }

    /** Low enough to see: at 92% a near-black panel read as solid, and nobody could tell it had changed. */
    public static final float DEFAULT_OPACITY = 0.97f;
    private static float panelOpacity = DEFAULT_OPACITY;

    /** How solid the menu's own panel is, 0..1. Cards on it stay solid, so text never loses contrast. */
    public static float panelOpacity() {
        return panelOpacity;
    }

    public static void panelOpacity(float value) {
        panelOpacity = Math.max(0.5f, Math.min(1f, value));
    }

    /**
     * Which menu Right Shift opens. Pages is the module browser; Dropdown is every
     * category as its own short column, for people who know where things are and want
     * one click to flip them.
     */
    public static final java.util.List<String> MENU_STYLES = java.util.List.of("Pages", "Dropdown");
    private static String menuStyle = "Pages";

    public static String menuStyle() { return menuStyle; }

    public static void menuStyle(String style) {
        if (MENU_STYLES.contains(style)) menuStyle = style;
    }

    public static boolean dropdown() { return "Dropdown".equals(menuStyle); }

    /** The menu's ground, see-through by {@link #panelOpacity()}. */
    public static int panel() {
        return Draw.alpha(bg(), panelOpacity);
    }

    // ── motion ────────────────────────────────────────────────────────────────

    /**
     * How much the interface moves. Smooth is the full set; Reduced halves every duration
     * and drops the decorative motion (glints, motif drift); Off lands everything at once.
     * Applied centrally in {@link Anim}, so no component can forget it.
     */
    public static final List<String> MOTION_STYLES = List.of("Smooth", "Reduced", "Off");
    private static String motion = "Smooth";

    public static String motion() { return motion; }

    public static void motion(String style) {
        if (MOTION_STYLES.contains(style)) motion = style;
    }

    /** Multiplier on every duration: 1, .5 or 0. */
    public static float motionScale() {
        return switch (motion) {
            case "Reduced" -> .5f;
            case "Off" -> 0f;
            default -> 1f;
        };
    }

    /** Whether purely decorative motion (glints, drifting bubbles) should play. */
    public static boolean decorative() {
        return "Smooth".equals(motion);
    }

    // ── geometry, which is not a matter of taste ──────────────────────────────
    /**
     * The panel as a share of the screen rather than a fixed inset, capped because text
     * does not grow with the window.
     */
    public static final float PANEL_W_PCT = 0.92f;
    public static final float PANEL_H_PCT = 0.90f;
    public static final int PANEL_MAX_W = 760;
    public static final int PANEL_MAX_H = 450;

    public static int panelW(int screenW) { return Math.min(PANEL_MAX_W, Math.round(screenW * PANEL_W_PCT)); }
    public static int panelH(int screenH) { return Math.min(PANEL_MAX_H, Math.round(screenH * PANEL_H_PCT)); }
    public static int panelX(int screenW) { return (screenW - panelW(screenW)) / 2; }
    public static int panelY(int screenH) { return (screenH - panelH(screenH)) / 2; }

    /**
     * Corners. Tighter than the first generation's 10/14: large radii on every box is what
     * made it read as a generic dashboard. Panels get a soft corner, controls a small one.
     */
    public static final int RADIUS      = 6;
    public static final int RADIUS_LG   = 9;
    public static final int RADIUS_SM   = 4;
    public static final int PANEL_INSET = 26;
    public static final int SIDEBAR_W   = 150;
    public static final int HEADER_H    = 42;
    public static final int PAD         = 14;
    public static final int GAP         = 6;
    public static final int CARD_H      = 66;
    public static final int CARD_MIN_W  = 156;
    public static final int SECTION_H   = 22;
    public static final int NAV_H       = 20;
    public static final int NAV_GAP     = 1;
    /** The gap between the sidebar card and the content card. */
    public static final int SPLIT       = 6;

    /**
     * How fast an animated value closes on its target, per second. Framerate-independent
     * easing rather than a fixed step, so the UI feels the same at 60fps and 240fps.
     */
    public static final float EASE_FAST = 16f;
    public static final float EASE_SLOW = 9f;
    /** Milliseconds for things that travel (scroll, a body opening, a panel sliding): see Anim.glide. */
    public static final float GLIDE_MS = 240f;
    /** Opening and closing a menu. */
    public static final float OPEN_MS = 260f, CLOSE_MS = 150f;
}
