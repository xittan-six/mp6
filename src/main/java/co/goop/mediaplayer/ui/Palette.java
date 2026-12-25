package co.goop.mediaplayer.ui;

import java.util.List;

/**
 * A named colour scheme, and the maths that turns seven colours into a full UI.
 *
 * Ported from the desk dashboard's theme picker so the mod and the website can wear
 * the same palette and actually match. A palette lists only the colours that carry
 * MEANING - accent is a forecast or a selection, pos is realised money or a healthy
 * state, neg needs looking at, obs is a measurement - plus text at three weights.
 *
 * Every surface is DERIVED, never listed. Each level is a target contrast ratio
 * against the background, blended along the palette's own muted tint, so a new
 * palette keeps its hue, gets the same depth as every other one, and needs no
 * hand-tuning. Copying literal surface colours from another product is what made
 * the dashboard look flat before it worked this way: at 1.04 contrast the fill is
 * invisible and the 1px border ends up doing all the work.
 */
public record Palette(String name,
                      int bg, int accent, int text, int muted, int dim,
                      int pos, int neg, int obs, boolean light,
                      int accent2, int crown, Motif motif, String tagline) {

    /**
     * How a palette decorates the edges of things. Colour alone made the two themes read
     * as one menu with a different tint; a motif gives each its own texture, drawn by
     * {@link Chrome} wherever a panel has a top edge, so every screen picks it up.
     */
    public enum Motif {
        /** Goo hanging off top edges in short, uneven drips. */
        DRIP,
        /** Small rising bubbles along top edges. */
        BUBBLE,
        /** Faceted crystal shards hanging from top edges, with a glint that travels along them. */
        CRYSTAL,
        /** A molten seam along top edges: glowing drops of lava and embers rising off it. */
        LAVA,
        /** A dark rift along top edges, with specks of starlight sinking into it and slow ripples. */
        VOID,
        /** Gilded trim along top edges: a double gold rule set with jewels, and a sheen that sweeps across. */
        ROYAL,
        /** A rolling wave along top edges, foam on its crests and spray thrown off them. */
        WAVE,
        /** Leaves along top edges: small hanging vines, and now and then a leaf drifting down. */
        LEAF,
        /** Snow piled along top edges in soft drifts, small icicles under it, flakes drifting down. */
        SNOW,
        /** A horizon along top edges: a sun half-set on the rim, bands of afterglow, birds crossing. */
        SUNSET,
        /** A flowering branch along top edges, petals drifting off it on the wind. */
        BLOSSOM,
        /** A candy-cane striped rim, lollipops hanging from it, and sprinkles scattered below. */
        CANDY,
        /** A plain edge. */
        NONE
    }

    // ── the palettes ──────────────────────────────────────────────────────────

    public static final Palette SLIME = new Palette("Slime",
            0x152A15, 0x7BD35A, 0xE8FFD0, 0xA6D58A, 0x6C8B60,
            0x5FD04A, 0xE07058, 0x75C9B3, false,
            0x3FC7A0, 0xE8B84A, Motif.DRIP, "Swamp green, dripping");

    public static final Palette BUBBLEGUM = new Palette("Bubblegum",
            0x3A1A2C, 0xFF77C8, 0xFFEAF6, 0xE3A3C8, 0x9C6885,
            0x6EE7A8, 0xFF6B6B, 0x8FD8FF, false,
            0xB98CFF, 0xFFD27A, Motif.BUBBLE, "Bubblegum, fizzing");

    /** Deep navy ground, ice-blue accent running into sapphire, a frosted-silver crown. */
    public static final Palette BLUE_CRYSTAL = new Palette("Blue Crystal",
            0x0D1A33, 0x5CC8FF, 0xE6F6FF, 0x9FC4E4, 0x5E7FA2,
            0x5FE0B8, 0xFF7A8C, 0xB8A6FF, false,
            0x7A86FF, 0xDDF2FF, Motif.CRYSTAL, "Glacier blue, glinting");

    /** Scorched basalt ground, a molten red accent running into orange, an ember-gold crown. */
    public static final Palette RED_LAVA = new Palette("Red Lava",
            0x2A0E0A, 0xFF4A2E, 0xFFEDE4, 0xE0A08E, 0x9A6458,
            0x7FD66A, 0xFF5C7A, 0xFFC36B, false,
            0xFF9A1F, 0xFFD34D, Motif.LAVA, "Molten red, smouldering");

    /** Near-black violet ground, an electric purple accent running into magenta, a pale starlight crown. */
    public static final Palette PURPLE_VOID = new Palette("Purple Void",
            0x150B26, 0xA66BFF, 0xF1E8FF, 0xB9A3DD, 0x76659A,
            0x6EE0B0, 0xFF6B8A, 0x7FC8FF, false,
            0xE45BFF, 0xE9DEFF, Motif.VOID, "Deep purple, swallowing light");

    /** Dark bronze ground, a burnished gold accent running into amber, a champagne crown. */
    public static final Palette GOLD_ROYAL = new Palette("Gold Royal",
            0x1E160A, 0xF5C542, 0xFFF6E0, 0xD9C08C, 0x8F7A55,
            0x7FD67A, 0xFF6B5E, 0x8FC8FF, false,
            0xE89A2E, 0xFFF1CC, Motif.ROYAL, "Burnished gold, gilded");

    /** Deep-sea teal ground, a turquoise accent running into ocean blue, a pearl crown. */
    public static final Palette OCEAN = new Palette("Ocean",
            0x08222B, 0x2ED3C6, 0xE4FBF8, 0x94C9C4, 0x5A8A88,
            0x7FE08A, 0xFF7468, 0xFFC97A, false,
            0x2F8BFF, 0xF4E7C8, Motif.WAVE, "Deep sea, rolling");

    /**
     * Dark pine ground, a fern-green accent running into moss gold, and a berry-red crown so
     * the slime stands out against its own leaves. Kept deeper and bluer than
     * Slime's swamp lime, so the two greens are told apart at a glance.
     */
    public static final Palette FOREST = new Palette("Forest",
            0x0F1F17, 0x4FB477, 0xEAF5E6, 0xA9C9A4, 0x66846A,
            0x8BD86B, 0xE8705A, 0x8EC3E8, false,
            0xB7C95A, 0xD8504A, Motif.LEAF, "Pine and fern, rustling");

    /**
     * A winter night: grey slate ground (greyer than Blue Crystal's navy), a pale frost accent
     * running into silver-lilac, and a snow-white crown. Dark rather than a white page, so
     * every screen keeps the same depth and contrast as the other themes.
     */
    public static final Palette SNOW = new Palette("Snow",
            0x1A1F27, 0xBFD9F2, 0xF5F8FC, 0xB3BDCB, 0x6F7A8A,
            0x7FD8A0, 0xFF7A7A, 0xFFC97A, false,
            0xC9B8F0, 0xFFFFFF, Motif.SNOW, "Fresh powder, falling");

    /**
     * Dusk: a plum-indigo ground, a golden-orange accent running into rose, a sun-yellow
     * crown. The accent is warmer and more golden than Red Lava's, and the ground is violet
     * rather than scorched, so the two warm themes stay apart.
     */
    public static final Palette SUNSET = new Palette("Sunset",
            0x231431, 0xFFA24D, 0xFFF1E8, 0xE3B3B8, 0x9A7488,
            0x8BD88A, 0xFF6470, 0x9FC2FF, false,
            0xF2558A, 0xFFD66B, Motif.SUNSET, "Golden hour, fading");

    /**
     * Spring: a dark cherry-wood ground, a soft sakura-pink accent running into pale blush,
     * and a pollen-yellow crown. Softer and paler than Bubblegum's hot pink, and on
     * brown wood rather than plum, so the two pinks are easy to tell apart.
     */
    public static final Palette CHERRY_BLOSSOM = new Palette("Cherry Blossom",
            0x24161A, 0xF7A8C4, 0xFFF2F6, 0xD9AFBD, 0x8E6B77,
            0x8FD99A, 0xFF6B6B, 0x9FC9F0, false,
            0xFFD3E2, 0xFFE08A, Motif.BLOSSOM, "Sakura petals, drifting");

    /**
     * A sweet shop: a dark chocolate ground, a mint accent running into candy pink, and a
     * lemon-drop crown. Mint-to-pink is a pairing no other theme uses, so it reads as its
     * own thing next to Bubblegum and Cherry Blossom.
     */
    public static final Palette CANDY = new Palette("Candy",
            0x2A1A14, 0x4FE3C1, 0xFFF5EE, 0xE0BBA8, 0x957363,
            0x8FE07A, 0xFF5A5A, 0x8FC6FF, false,
            0xFF6FB5, 0xFFE45C, Motif.CANDY, "Mint and bubblegum, sprinkled");

    public static final List<Palette> ALL = List.of(
            SLIME,
            BUBBLEGUM,
            BLUE_CRYSTAL,
            RED_LAVA,
            PURPLE_VOID,
            GOLD_ROYAL,
            OCEAN,
            FOREST,
            SNOW,
            SUNSET,
            CHERRY_BLOSSOM,
            CANDY);

    /** Every theme there is, your own last. */
    public static List<Palette> all() {
        List<Palette> l = new java.util.ArrayList<>(ALL);
        l.add(MyTheme.palette());
        return l;
    }

    /** A palette from four colours; the quieter texts are the main one sunk toward the background. */
    static Palette custom(String name, int accent, int accent2, int bg, int text, Motif motif) {
        return new Palette(name, bg, accent, text, mix(text, bg, .32f), mix(text, bg, .58f),
                0x5FD04A, 0xE07058, 0x75C9B3, false, accent2, mix(accent, 0xFFFFFF, .5f), motif, "Made by you");
    }

    // ── the surface ladder ────────────────────────────────────────────────────

    /**
     * The ground everything sits on.
     *
     * Driven toward near-black first so panels have somewhere to sit ABOVE. A light
     * palette inverts: darkening its panels would drop the muted text drawn for them
     * to unreadable, so its page greys down and its panels climb toward white, which
     * is the direction those text colours were chosen against.
     */
    public int ground() {
        return 0xFF000000 | mix(bg, light ? 0xFFFFFF : 0x000000, light ? 0.10f : 0.60f);
    }

    private int tint() {
        return light ? 0xFFFFFF : muted;
    }

    public int input()   { return step(1.06f); }   // fields read recessed
    public int hair()    { return step(1.18f); }   // row dividers
    public int surface() { return step(1.32f); }   // panels, sidebar
    public int line()    { return step(1.62f); }   // borders
    public int raised()  { return step(1.80f); }   // cards inside panels
    public int hover()   { return step(2.05f); }   // a card under the cursor

    /** Solve for the blend that hits a contrast ratio against the ground. */
    private int step(float target) {
        int base = ground() & 0xFFFFFF;
        int hue = tint();
        float lo = 0f, hi = 1f;
        for (int i = 0; i < 20; i++) {
            float m = (lo + hi) / 2f;
            if (contrast(base, mix(base, hue, m)) < target) lo = m; else hi = m;
        }
        return 0xFF000000 | mix(base, hue, (lo + hi) / 2f);
    }

    // ── colour maths ──────────────────────────────────────────────────────────

    private static int mix(int a, int b, float t) {
        int r = Math.round(((a >> 16) & 0xFF) + ((((b >> 16) & 0xFF)) - ((a >> 16) & 0xFF)) * t);
        int g = Math.round(((a >> 8) & 0xFF) + ((((b >> 8) & 0xFF)) - ((a >> 8) & 0xFF)) * t);
        int bl = Math.round((a & 0xFF) + ((b & 0xFF) - (a & 0xFF)) * t);
        return (r << 16) | (g << 8) | bl;
    }

    private static float toLinear(int c) {
        float v = c / 255f;
        return v <= 0.04045f ? v / 12.92f : (float) Math.pow((v + 0.055f) / 1.055f, 2.4);
    }

    private static float luminance(int rgb) {
        return 0.2126f * toLinear((rgb >> 16) & 0xFF)
                + 0.7152f * toLinear((rgb >> 8) & 0xFF)
                + 0.0722f * toLinear(rgb & 0xFF);
    }

    private static float contrast(int a, int b) {
        float x = luminance(a), y = luminance(b);
        return (Math.max(x, y) + 0.05f) / (Math.min(x, y) + 0.05f);
    }

    // ── opaque accessors, so callers never deal with the missing alpha ────────

    public int accentColor() { return 0xFF000000 | accent; }
    public int accent2Color() { return 0xFF000000 | accent2; }
    public int crownColor()  { return 0xFF000000 | crown; }
    public int textColor()   { return 0xFF000000 | text; }
    public int mutedColor()  { return 0xFF000000 | muted; }
    public int dimColor()    { return 0xFF000000 | dim; }
    public int posColor()    { return 0xFF000000 | pos; }
    public int negColor()    { return 0xFF000000 | neg; }
    public int obsColor()    { return 0xFF000000 | obs; }
}
