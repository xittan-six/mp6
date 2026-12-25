package co.goop.mediaplayer.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Font;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;

import java.util.HashMap;
import java.util.Map;

/**
 * Surfaces are built from fill and text to avoid a custom rendering pipeline.
 */
public final class Draw {

    private Draw() {
    }

    private static final int[][] CAP_INSETS = new int[65][];
    static {
        for (int r = 0; r < CAP_INSETS.length; r++) {
            CAP_INSETS[r] = new int[r];
            for (int i = 0; i < r; i++) CAP_INSETS[r][i] = computeInset(r, i);
        }
    }

    private static int computeInset(int r, int row) {
        double dy = r - row - 0.5;
        return (int) Math.round(r - Math.sqrt(Math.max(0, (double) r * r - dy * dy)));
    }

    static int capInset(int r, int row) {
        // Geometry depends only on radius, never palette, scale or position. Bound
        // the cache and retain the exact arithmetic for unusual larger radii.
        return r < CAP_INSETS.length ? CAP_INSETS[r][row] : computeInset(r, row);
    }

    // ── global fade and text style, set by a screen around its own drawing ──────

    /**
     * Everything drawn through this class is multiplied by this opacity. A screen sets it
     * for the length of its render to fade itself in and out as one piece; there is no
     * global alpha in the GUI pipeline, and every colour in the menu already passes here.
     */
    private static float opacity = 1f;
    /** Text without the vanilla drop shadow: crisp on a panel, where the shadow only smears. */
    private static boolean flat;

    public static float opacity() { return opacity; }

    /** Set the fade for what follows, returning the old one so a caller can restore it. */
    public static float opacity(float value) {
        float old = opacity;
        opacity = Math.max(0f, Math.min(1f, value));
        return old;
    }

    public static boolean flat() { return flat; }

    public static boolean flat(boolean value) {
        boolean old = flat;
        flat = value;
        return old;
    }

    /** A colour as the current fade will draw it. */
    public static int faded(int color) {
        if (opacity >= 1f) return color;
        int a = Math.round(((color >>> 24) & 0xFF) * opacity);
        return (a << 24) | (color & 0x00FFFFFF);
    }

    public static void rect(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
        if (w <= 0 || h <= 0) return;
        color = faded(color);
        if (color >>> 24 == 0) return;
        g.fill(x, y, x + w, y + h, color);
    }

    /**
     * A rounded rectangle filled with a gradient, top to bottom or left to right. The
     * corners are true curves; the colour of each vertex comes from where it sits.
     */
    public static void gradient(GuiGraphicsExtractor g, int x, int y, int w, int h, int radius,
                                int from, int to, boolean vertical) {
        if (w <= 0 || h <= 0) return;
        int r = Math.max(0, Math.min(radius, Math.min(w, h) / 2));
        ShapeRenderState.submit(g, ShapeRenderState.Kind.ROUNDED, x, y, w, h, r, 15, from, to,
                vertical ? ShapeRenderState.VERTICAL : ShapeRenderState.HORIZONTAL);
    }

    /** The accent run into its partner: the fill of anything that is on. */
    public static void accentFill(GuiGraphicsExtractor g, int x, int y, int w, int h, int radius, float alpha) {
        gradient(g, x, y, w, h, radius, alpha(Theme.accent(), alpha), alpha(Theme.accent2(), alpha), false);
    }

    /**
     * A soft drop shadow under a box: a few widening rounded rings, densest at the edge,
     * dropped a unit or two so the light reads as coming from above. Six shapes, no texture.
     */
    public static void shadow(GuiGraphicsExtractor g, int x, int y, int w, int h, int radius, float strength) {
        if (strength <= .01f || w <= 0 || h <= 0) return;
        int c = Theme.shadow();
        int layers = 6;
        for (int i = layers; i >= 1; i--) {
            float t = 1f - (i - 1) / (float) layers;
            float a = .085f * strength * t * t;
            roundedRect(g, x - i, y - i + 2, w + i * 2, h + i * 2, radius + i, alpha(c, a));
        }
    }

    /** A halo in {@code color} around a box, for focus and for things that are lit. */
    public static void glow(GuiGraphicsExtractor g, int x, int y, int w, int h, int radius, int color, float amount) {
        if (amount <= .01f) return;
        roundedRect(g, x - 3, y - 3, w + 6, h + 6, radius + 3, alpha(color, .05f * amount));
        roundedRect(g, x - 2, y - 2, w + 4, h + 4, radius + 2, alpha(color, .08f * amount));
        roundedRing(g, x - 1, y - 1, w + 2, h + 2, radius + 1, alpha(color, .35f * amount));
    }

    /** A filled box with a rim, the base of every card, field and popup. */
    public static void box(GuiGraphicsExtractor g, int x, int y, int w, int h, int radius, int fill, int rim) {
        roundedRect(g, x, y, w, h, radius, fill);
        roundedRing(g, x, y, w, h, radius, rim);
    }

    /**
     * A chevron for a dropdown, drawn from fills so it needs no texture and stays on the
     * pixel grid: four short rows narrowing to a point. {@code open} turns it over.
     */
    public static void chevron(GuiGraphicsExtractor g, int cx, int cy, int color, float open) {
        // Two chevrons cross-fade rather than rotating, which would blur on the pixel grid.
        float down = 1f - open;
        if (down > .02f) for (int i = 0; i < 3; i++)
            rect(g, cx - 3 + i, cy - 1 + i, 7 - i * 2, 1, alpha(color, ((color >>> 24) / 255f) * down));
        if (open > .02f) for (int i = 0; i < 3; i++)
            rect(g, cx - 3 + i, cy + 1 - i, 7 - i * 2, 1, alpha(color, ((color >>> 24) / 255f) * open));
    }

    /** A tick mark, for a selected option. */
    public static void check(GuiGraphicsExtractor g, int x, int y, int color) {
        rect(g, x, y + 3, 1, 2, color);
        rect(g, x + 1, y + 4, 1, 2, color);
        rect(g, x + 2, y + 5, 1, 1, color);
        rect(g, x + 3, y + 3, 1, 2, color);
        rect(g, x + 4, y + 2, 1, 2, color);
        rect(g, x + 5, y + 1, 1, 2, color);
        rect(g, x + 6, y, 1, 2, color);
    }

    /** A small cross, for clearing and closing. */
    public static void cross(GuiGraphicsExtractor g, int cx, int cy, int color) {
        for (int i = -2; i <= 2; i++) {
            rect(g, cx + i, cy + i, 1, 1, color);
            rect(g, cx + i, cy - i, 1, 1, color);
        }
    }

    /**
     * A rounded rectangle drawn as one body plus two banded caps.
     */
    public static void roundedRect(GuiGraphicsExtractor g, int x, int y, int w, int h,
                                   int radius, int color) {
        if (w <= 0 || h <= 0) return;

        int r = Math.min(radius, Math.min(w, h) / 2);

        if (r <= 0) {
            rect(g, x, y, w, h, color);
            return;
        }

        ShapeRenderState.submit(g, ShapeRenderState.Kind.ROUNDED, x, y, w, h, r, 15, color);
    }

    /**
     * A rounded rectangle with per-corner control.
     */
    public static void roundedRect(GuiGraphicsExtractor g, int x, int y, int w, int h,
                                   int radius, int color,
                                   boolean tl, boolean tr, boolean bl, boolean br) {
        if (w <= 0 || h <= 0) return;

        int r = Math.min(radius, Math.min(w, h) / 2);

        if (r <= 0 || (!tl && !tr && !bl && !br)) {
            rect(g, x, y, w, h, color);
            return;
        }

        int corners = (tl ? 1 : 0) | (tr ? 2 : 0) | (bl ? 4 : 0) | (br ? 8 : 0);
        ShapeRenderState.submit(g, ShapeRenderState.Kind.ROUNDED, x, y, w, h, r, corners, color);
    }

    /**
     * The ring only, with nothing painted inside it.
     *
     * roundedOutline cannot do this: it fills the whole shape in the border colour and then
     * paints a smaller one over the middle, which works only while that inner colour is
     * opaque. Hand it a transparent fill and the border colour stays covering everything -
     * which is exactly how a glass inventory at zero opacity still arrived as a solid sheet,
     * and why its opacity slider appeared to do nothing: it was only ever setting the alpha
     * of the part you could not see.
     *
     * Same cap arithmetic as roundedRect, so a ring and a filled shape of the same radius
     * agree on where the curve is.
     */
    public static void roundedRing(GuiGraphicsExtractor g, int x, int y, int w, int h,
                                   int radius, int color) {
        if (w <= 1 || h <= 1) return;
        int r = Math.min(radius, Math.min(w, h) / 2);

        if (r >= 0) {
            ShapeRenderState.submit(g, ShapeRenderState.Kind.RING, x, y, w, h, r, 15, color);
            return;
        }

        rect(g, x + r, y, w - 2 * r, 1, color);
        rect(g, x + r, y + h - 1, w - 2 * r, 1, color);
        rect(g, x, y + r, 1, h - 2 * r, color);
        rect(g, x + w - 1, y + r, 1, h - 2 * r, color);

        for (int i = 0; i < r; i++) {
            int inset = capInset(r, i);
            rect(g, x + inset, y + i, 1, 1, color);
            rect(g, x + w - inset - 1, y + i, 1, 1, color);
            rect(g, x + inset, y + h - i - 1, 1, 1, color);
            rect(g, x + w - inset - 1, y + h - i - 1, 1, 1, color);
        }
    }

    /** Four strips with the corner pixels absent, submitted as one GUI element. */
    public static void frame(GuiGraphicsExtractor g, int x, int y, int w, int h, int colour) {
        ShapeRenderState.submit(g, ShapeRenderState.Kind.FRAME, x, y, w, h, 0, 0, colour);
    }

    public static void corners(GuiGraphicsExtractor g, int x, int y, int w, int h, int length, int colour) {
        ShapeRenderState.submit(g, ShapeRenderState.Kind.CORNERS, x, y, w, h, length, 0, colour);
    }

    public static void badge(GuiGraphicsExtractor g, int x, int y, int size, int colour) {
        ShapeRenderState.submit(g, ShapeRenderState.Kind.BADGE, x, y, size, size, 0, 0, colour);
    }

    /**
     * Rounded outline, drawn as a filled shape with a smaller one punched into it.
     */
    public static void roundedOutline(GuiGraphicsExtractor g, int x, int y, int w, int h,
                                      int radius, int border, int fill) {
        roundedRect(g, x, y, w, h, radius, border);
        roundedRect(
                g,
                x + 1,
                y + 1,
                w - 2,
                h - 2,
                Math.max(0, radius - 1),
                fill
        );
    }

    /**
     * A pane of glass: a see-through fill with a faint rim and a lighter line along the
     * top. The rim is what makes a translucent box read as glass rather than as a box
     * nobody filled in; the top line is the light catching its edge. Both are the text
     * colour at low alpha, so they follow the palette - pale on dark, dark on pale.
     */
    public static void glass(GuiGraphicsExtractor g, int x, int y, int w, int h, int radius) {
        if (w <= 2 || h <= 2) return;
        roundedOutline(g, x, y, w, h, radius, alpha(Theme.text(), 0.14f), alpha(Theme.bg(), 0.5f));
        rect(g, x + radius, y + 1, w - radius * 2, 1, alpha(Theme.text(), 0.10f));
    }

    /** A pane inside a pane: no darker, just a rim and a breath of light. */
    public static void glassInner(GuiGraphicsExtractor g, int x, int y, int w, int h, int radius) {
        if (w <= 2 || h <= 2) return;
        roundedOutline(g, x, y, w, h, radius, alpha(Theme.text(), 0.10f), alpha(Theme.text(), 0.04f));
    }

    /** Blend two ARGB colours. t=0 gives a, t=1 gives b. */
    public static int lerp(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));

        int aa = (a >>> 24) & 0xFF;
        int ar = (a >> 16) & 0xFF;
        int ag = (a >> 8) & 0xFF;
        int ab = a & 0xFF;

        int ba = (b >>> 24) & 0xFF;
        int br = (b >> 16) & 0xFF;
        int bg = (b >> 8) & 0xFF;
        int bb = b & 0xFF;

        int na = (int) (aa + (ba - aa) * t);
        int nr = (int) (ar + (br - ar) * t);
        int ng = (int) (ag + (bg - ag) * t);
        int nb = (int) (ab + (bb - ab) * t);

        return (na << 24) | (nr << 16) | (ng << 8) | nb;
    }

    /** Same colour at a different opacity, for glows and pressed states. */
    public static int alpha(int color, float a) {
        int na = (int) (
                Math.max(0f, Math.min(1f, a)) * 255
        );

        return (na << 24) | (color & 0x00FFFFFF);
    }

    private static final int ORDERED_MAX = 4096;
    private static final Map<String, FormattedCharSequence> ordered = new HashMap<>();
    private static Language orderedIn;

    /**
     * A string in display order, worked out once.
     *
     * g.text with a String runs ICU's bidirectional pass on every call, for English text,
     * every frame. A profile of the menu had that as a quarter of everything allocated while
     * drawing, and every HUD line was paying it too. The result only depends on the string
     * and the language, so it is kept; a full map is emptied, since HUD numbers never repeat
     * and an eviction order is not worth keeping for them.
     */
    private static FormattedCharSequence ordered(String s) {
        Language language = Language.getInstance();
        if (language != orderedIn) {
            ordered.clear();
            orderedIn = language;
        }
        FormattedCharSequence line = ordered.get(s);
        if (line == null) {
            if (ordered.size() >= ORDERED_MAX) ordered.clear();
            line = language.getVisualOrder(FormattedText.of(s));
            ordered.put(s, line);
        }
        return line;
    }

    public static void text(GuiGraphicsExtractor g, Font font, String s,
                            int x, int y, int color) {
        color = faded(color);
        // Near-clear text is skipped rather than drawn: the font draws whatever alpha it is
        // given, and a fading label's shadow lingers as a smudge after the glyphs are gone.
        if (((color >>> 24) & 0xFF) < 6) return;
        g.text(font, ordered(s), x, y, color, !flat);
    }

    public static void textRight(GuiGraphicsExtractor g, Font font, String s,
                                 int right, int y, int color) {
        text(g, font, s, right - font.width(s), y, color);
    }

    public static void textCentered(GuiGraphicsExtractor g, Font font, String s,
                                    int cx, int y, int color) {
        text(g, font, s, cx - font.width(s) / 2, y, color);
    }

    private static final Map<String, FormattedCharSequence> bold = new HashMap<>();
    private static final Map<String, Integer> boldWidth = new HashMap<>();
    private static Language boldIn;

    /** Bold, for titles and headings. Cached like {@link #ordered}: the strings repeat every frame. */
    private static FormattedCharSequence bold(Font font, String s) {
        Language language = Language.getInstance();
        if (language != boldIn) {
            bold.clear();
            boldWidth.clear();
            boldIn = language;
        }
        FormattedCharSequence line = bold.get(s);
        if (line == null) {
            if (bold.size() >= 1024) { bold.clear(); boldWidth.clear(); }
            net.minecraft.network.chat.Component c = net.minecraft.network.chat.Component.literal(s)
                    .withStyle(net.minecraft.ChatFormatting.BOLD);
            line = language.getVisualOrder(c);
            bold.put(s, line);
            boldWidth.put(s, font.width(c));
        }
        return line;
    }

    public static int boldWidth(Font font, String s) {
        bold(font, s);
        Integer w = boldWidth.get(s);
        return w == null ? font.width(s) : w;
    }

    public static void textBold(GuiGraphicsExtractor g, Font font, String s, int x, int y, int color) {
        color = faded(color);
        if (((color >>> 24) & 0xFF) < 6) return;
        g.text(font, bold(font, s), x, y, color, !flat);
    }

    /** Cut a bold string to fit, with an ellipsis. */
    public static String fitBold(Font font, String s, int maxWidth) {
        if (boldWidth(font, s) <= maxWidth) return s;
        // Bold adds a unit per glyph; trimming the plain string by that margin is close enough.
        return fit(font, s, Math.max(0, maxWidth - Math.min(s.length(), maxWidth / 6)));
    }

    /**
     * The scale for display text that stays on the pixel grid: (scale + 1) / scale of the
     * GUI scale, so a glyph pixel is always a whole number of screen pixels. 1.5 at GUI
     * scale 2, 1.33 at 3, 1.25 at 4. Any other fraction blurs the bitmap font.
     */
    public static float displayScale() {
        var mc = net.minecraft.client.Minecraft.getInstance();
        int gs = mc == null || mc.getWindow() == null ? 2 : Math.max(1, (int) mc.getWindow().getGuiScale());
        return gs == 1 ? 2f : (gs + 1f) / gs;
    }

    /** A page title: bold, at the display scale. Returns its width in GUI units. */
    public static int title(GuiGraphicsExtractor g, Font font, String s, int x, int y, int color) {
        float sc = displayScale();
        if (g != null) {
            var pose = g.pose();
            pose.pushMatrix();
            pose.translate(x, y);
            pose.scale(sc, sc);
            textBold(g, font, s, 0, 0, color);
            pose.popMatrix();
        }
        return Math.round(boldWidth(font, s) * sc);
    }

    public static int titleHeight() {
        return Math.round(9 * displayScale());
    }

    /**
     * Cut to fit, with an ellipsis when it does not.
     */
    public static String fit(Font font, String s, int maxWidth) {
        if (font.width(s) <= maxWidth) return s;

        String ellipsis = "...";
        int room = maxWidth - font.width(ellipsis);

        if (room <= 0) return ellipsis;

        // One pass. Measuring a growing copy per character was quadratic, on every cut
        // label, every frame.
        return font.plainSubstrByWidth(s, room) + ellipsis;
    }

    /**
     * Break text onto at most {@code maxLines}, ellipsising only the last one.
     */
    public static java.util.List<String> wrap(Font font, String s,
                                              int maxWidth, int maxLines) {
        java.util.List<String> out = new java.util.ArrayList<>();

        StringBuilder line = new StringBuilder();

        for (String word : s.split(" ")) {
            String candidate = line.isEmpty()
                    ? word
                    : line + " " + word;

            if (font.width(candidate) <= maxWidth) {
                line.setLength(0);
                line.append(candidate);
                continue;
            }

            if (!line.isEmpty()) {
                out.add(line.toString());
            }

            line.setLength(0);
            line.append(word);

            if (out.size() == maxLines - 1) break;
        }

        if (out.size() < maxLines && !line.isEmpty()) {
            out.add(line.toString());
        }

        if (out.isEmpty()) {
            return java.util.List.of(fit(font, s, maxWidth));
        }

        int last = out.size() - 1;
        int consumed = 0;

        for (String l : out) {
            consumed += l.length() + 1;
        }

        if (consumed < s.length()) {
            out.set(
                    last,
                    fit(font, out.get(last) + " ...", maxWidth)
            );
        }

        return out;
    }

    /** A soft edge under a header or over a scroll boundary. */
    public static void fadeDown(GuiGraphicsExtractor g, int x, int y,
                                int w, int h, int color) {
        for (int i = 0; i < h; i++) {
            float t = 1f - (float) i / h;

            rect(g, x, y + i, w, 1, alpha(color, t * 0.5f));
        }
    }

    /**
     * The on/off switch, 20 by 10. The module rows and the settings pages each drew their
     * own: one rounded the knob's travel and kept it white, the other truncated it and
     * faded it from dim. The truncation landed the knob's last unit late, and the same
     * control looked different depending on where you met it.
     */
    public static final int TOGGLE_W = 20, TOGGLE_H = 10;

    public static void toggle(GuiGraphicsExtractor g, int x, int y, float t) {
        toggle(g, x, y, t, 0f);
    }

    /**
     * The switch, 20 by 10. Off is a recessed groove with a rim; on fills with the accent
     * running into its partner, and a faint halo comes up behind it so on reads as lit,
     * not only as a different colour. {@code hover} lifts the rim and the knob.
     */
    public static void toggle(GuiGraphicsExtractor g, int x, int y, float t, float hover) {
        t = Math.max(0f, Math.min(1f, t));
        if (t > .02f) roundedRect(g, x - 2, y - 2, TOGGLE_W + 4, TOGGLE_H + 4, 7, alpha(Theme.accent(), .10f * t));
        roundedRect(g, x, y, TOGGLE_W, TOGGLE_H, 5, lerp(Theme.input(), Theme.line(), .35f + .3f * hover));
        if (t > .01f) gradient(g, x, y, TOGGLE_W, TOGGLE_H, 5,
                alpha(Theme.accent(), t), alpha(Theme.accent2(), t), false);
        roundedRing(g, x, y, TOGGLE_W, TOGGLE_H, 5,
                alpha(lerp(Theme.line(), Theme.accent(), t), .9f - .5f * t));
        // The knob stretches while it travels and is back to a circle at either end, the way
        // a drop of liquid pulls toward where it is going. 4t(1-t) is 0 at both ends and 1
        // halfway; the stretch is whole units so the edges stay on the pixel grid.
        int knob = 8 + Math.round(3f * 4f * t * (1f - t));
        int left = x + 1 + Math.round((18 - knob) * t);
        int knobColor = lerp(lerp(Theme.dim(), Theme.muted(), hover), Theme.text(), t);
        roundedRect(g, left, y + 2, knob, 8, 4, alpha(Theme.shadow(), .35f));
        roundedRect(g, left, y + 1, knob, 8, 4, knobColor);
    }


    /**
     * A vertical scrollbar, 3 wide, shared by the browser and /pv. They had one each: /pv's
     * was 2 wide in the accent, the browser's 3 wide in the line colour, on panels that are
     * meant to read as one product. {@code hot} is 0..1, hovered or dragged.
     *
     * @return the thumb's top, so a drag can grab it where it was clicked
     */
    public static int scrollbar(GuiGraphicsExtractor g, int x, int top, int track, int max, float scroll, float hot) {
        int thumb = scrollThumb(track, max);
        int y = top + Math.round((track - thumb) * Math.max(0f, Math.min(1f, scroll / Math.max(1, max))));
        if (g != null) {
            // A hairline track that only shows when reached for; the thumb fills toward the
            // accent as the cursor arrives, so the bar never competes with the content.
            roundedRect(g, x, top, 3, track, 1, alpha(Theme.hair(), .4f + .6f * hot));
            roundedRect(g, x, y, 3, thumb, 1, lerp(Theme.line(), Theme.accent(), hot));
        }
        return y;
    }

    public static int scrollThumb(int track, int max) {
        return Math.min(track, Math.max(20, track * track / Math.max(1, track + max)));
    }

    /** The scroll a thumb grabbed {@code grab} units below its top lands on with the cursor at {@code my}. */
    public static int scrollFromThumb(int top, int track, int max, int my, int grab) {
        int room = Math.max(1, track - scrollThumb(track, max));
        return Math.max(0, Math.min(max, Math.round((my - grab - top) * max / (float) room)));
    }

    /**
     * A text cursor that holds still while you type and only blinks once you stop. There were
     * four, each with its own period, none of which reset on a keystroke, so the cursor could
     * be off at the very moment a letter appeared beside it. Watches the text and the
     * position itself, so no input handler has to remember to poke it.
     */
    public static final class Caret {
        private String text;
        private int pos = -1;
        private long at;

        public boolean on(String value, int cursor) {
            long now = System.currentTimeMillis();
            if (!value.equals(text) || cursor != pos) {
                text = value;
                pos = cursor;
                at = now;
            }
            long t = now - at;
            return t < 500 || ((t - 500) / 530) % 2 == 1;
        }
    }
}
