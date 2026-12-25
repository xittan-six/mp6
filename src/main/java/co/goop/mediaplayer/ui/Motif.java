package co.goop.mediaplayer.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Each theme's own animated edge: dripping goo, icicles, rolling waves and the rest. */
public final class Motif {
    private Motif() { }

    private static final int[] DRIPS = {7, 4, 10, 5, 8, 3, 6};

    /**
     * The motif along a panel's top edge. Slime's goo drips from it; Bubblegum fizzes,
     * a few bubbles rising off it. Kept short and above the text, and still when animations
     * are reduced, so it is identity and never noise.
     */
    public static void draw(GuiGraphicsExtractor g, int x, int y, int w, int radius) {
        int left = x + radius + 4, right = x + w - radius - 4;
        if (right - left < 20 || Theme.motif() == Palette.Motif.NONE) return;
        double time = Theme.decorative() ? System.nanoTime() / 1e9 : 0;
        int goo = Theme.accent();
        if (Theme.motif() == Palette.Motif.DRIP) {
            Draw.gradient(g, left, y - 1, right - left, 2, 1, Draw.alpha(goo, .0f), Draw.alpha(goo, .9f), false);
            Draw.gradient(g, left + (right - left) / 2, y - 1, (right - left) / 2, 2, 1, Draw.alpha(goo, .9f), Draw.alpha(goo, .15f), false);
            for (int i = 0, dx = left + 14; dx + 6 < right; i++, dx += 37 + (i * 13) % 19) {
                // Each drip swells and shrinks a unit on its own slow beat.
                int len = DRIPS[i % DRIPS.length] + (int) Math.round(Math.sin(time * 1.3 + i * 1.7));
                float edge = Math.min(1f, Math.min(dx - left, right - dx) / 40f);
                int c = Draw.alpha(goo, .85f * edge);
                Draw.roundedRect(g, dx, y - 1, 5, len + 2, 2, c);
                Draw.roundedRect(g, dx - 1, y + len - 1, 7, 4, 2, c);
            }
        } else if (Theme.motif() == Palette.Motif.CRYSTAL) {
            crystals(g, left, right, y, time);
        } else if (Theme.motif() == Palette.Motif.LAVA) {
            lava(g, left, right, y, time);
        } else if (Theme.motif() == Palette.Motif.VOID) {
            voidRift(g, left, right, y, time);
        } else if (Theme.motif() == Palette.Motif.ROYAL) {
            royal(g, left, right, y, time);
        } else if (Theme.motif() == Palette.Motif.WAVE) {
            waves(g, left, right, y, time);
        } else if (Theme.motif() == Palette.Motif.LEAF) {
            leaves(g, left, right, y, time);
        } else if (Theme.motif() == Palette.Motif.SNOW) {
            snow(g, left, right, y, time);
        } else if (Theme.motif() == Palette.Motif.SUNSET) {
            sunset(g, left, right, y, time);
        } else if (Theme.motif() == Palette.Motif.BLOSSOM) {
            blossom(g, left, right, y, time);
        } else if (Theme.motif() == Palette.Motif.CANDY) {
            candy(g, left, right, y, time);
        } else {
            for (int i = 0, dx = left + 10; dx < right; i++, dx += 23 + (i * 7) % 17) {
                // Bubbles rise and fade on a loop; still bubbles sit just above the rim.
                double phase = (time * (.35 + (i % 3) * .12) + i * .37) % 1.0;
                int rise = (int) Math.round(phase * 9);
                float a = (float) (1 - phase) * Math.min(1f, Math.min(dx - left, right - dx) / 40f);
                int size = 2 + (i * 5) % 3;
                int by = y - 3 - size - rise;
                if (i % 2 == 0) Draw.roundedRing(g, dx, by, size + 2, size + 2, (size + 2) / 2, Draw.alpha(goo, .75f * a));
                else Draw.roundedRect(g, dx, by, size, size, size / 2, Draw.alpha(goo, .6f * a));
            }
            Draw.gradient(g, left, y - 1, right - left, 1, 0, Draw.alpha(goo, .1f), Draw.alpha(Theme.accent2(), .6f), false);
        }
    }

    /**
     * Purple Void's edge: a thin rift, darker than the panel, rimmed in violet and magenta.
     * Specks of starlight drift up off the rim, twinkle, and are pulled back down into it;
     * now and then a ripple spreads from a point on the rift and fades. Without animation
     * the specks sit still above the rim and there are no ripples.
     */
    private static void voidRift(GuiGraphicsExtractor g, int left, int right, int y, double time) {
        int violet = Theme.accent(), magenta = Theme.accent2(), star = Theme.crown();
        int abyss = Draw.lerp(Theme.bg(), 0xFF000000, .55f);
        int span = right - left;
        // The rift: a dark core between two glowing lips, brightest in the middle.
        Draw.rect(g, left, y, span, 1, Draw.alpha(abyss, .9f));
        Draw.gradient(g, left, y - 1, span / 2, 1, 0, Draw.alpha(violet, .1f), Draw.alpha(magenta, .9f), false);
        Draw.gradient(g, left + span / 2, y - 1, span / 2, 1, 0, Draw.alpha(magenta, .9f), Draw.alpha(violet, .1f), false);
        Draw.gradient(g, left, y + 1, span / 2, 1, 0, Draw.alpha(violet, 0f), Draw.alpha(violet, .5f), false);
        Draw.gradient(g, left + span / 2, y + 1, span / 2, 1, 0, Draw.alpha(violet, .5f), Draw.alpha(violet, 0f), false);
        boolean moving = Theme.decorative();
        // Ripples: every few seconds one opens from a point on the rift and widens out.
        if (moving) {
            for (int k = 0; k < 2; k++) {
                double phase = (time / 4.0 + k * .5) % 1.0;
                int slot = (int) Math.floor(time / 4.0 + k * .5);
                int cx = left + 30 + Math.floorMod(slot * 97 + k * 53, Math.max(1, span - 60));
                int rw = 6 + (int) Math.round(phase * 40);
                float a = (float) (1 - phase) * .6f;
                Draw.rect(g, cx - rw / 2, y - 1, rw, 1, Draw.alpha(star, a * .7f));
                Draw.rect(g, cx - rw / 4, y - 2, rw / 2, 1, Draw.alpha(magenta, a * .5f));
            }
        }
        // Starlight: rises a little, hangs, sinks back into the rift; twinkles throughout.
        for (int i = 0, dx = left + 7; dx < right; i++, dx += 19 + (i * 11) % 15) {
            float edge = Math.min(1f, Math.min(dx - left, right - dx) / 40f);
            double phase = moving ? (time * (.22 + (i % 5) * .05) + i * .29) % 1.0 : .5;
            // Up for the first half, down for the second: a slow arc out of and into the void.
            int lift = (int) Math.round(Math.sin(phase * Math.PI) * (4 + i % 4 * 2));
            double tw = moving ? .55 + .45 * Math.sin(time * 4 + i * 1.9) : .8;
            float a = (float) (Math.sin(phase * Math.PI) * tw) * edge;
            if (a < .04f) continue;
            int c = Draw.lerp(violet, star, (float) tw);
            int sx = dx, sy = y - 2 - lift;
            if (i % 4 == 0) {
                // A brighter star: a small cross.
                Draw.rect(g, sx - 1, sy, 3, 1, Draw.alpha(c, .5f * a));
                Draw.rect(g, sx, sy - 1, 1, 3, Draw.alpha(c, .5f * a));
            }
            Draw.rect(g, sx, sy, 1, 1, Draw.alpha(c, a));
        }
    }

    /**
     * Gold Royal's edge: gilded trim. Two gold rules, a bright one on the rim and a thinner one
     * just under it, joined by small diamond studs; every third stud is a jewel with a tiny
     * pendant hanging from it. A polished sheen sweeps along the gold every few seconds. Without
     * animation the trim is the same, just without the sheen.
     */
    private static void royal(GuiGraphicsExtractor g, int left, int right, int y, double time) {
        int gold = Theme.accent(), amber = Theme.accent2(), shine = Theme.crown();
        int span = right - left;
        int deep = Draw.lerp(amber, 0xFF000000, .3f);
        // The rules: bright on the rim, darker beneath, fading out toward the corners.
        Draw.gradient(g, left, y - 1, span / 2, 2, 1, Draw.alpha(amber, .2f), Draw.alpha(gold, .95f), false);
        Draw.gradient(g, left + span / 2, y - 1, span / 2, 2, 1, Draw.alpha(gold, .95f), Draw.alpha(amber, .2f), false);
        Draw.gradient(g, left + 6, y + 3, span / 2 - 6, 1, 0, Draw.alpha(deep, 0f), Draw.alpha(amber, .7f), false);
        Draw.gradient(g, left + span / 2, y + 3, span / 2 - 6, 1, 0, Draw.alpha(amber, .7f), Draw.alpha(deep, 0f), false);
        // Where the sheen is, 0..1 along the edge; far off when animation is off.
        double sweep = Theme.decorative() ? (time / 4.0) % 1.0 * 1.5 - .25 : -10;
        if (sweep > -1) {
            int sx = left + (int) Math.round(sweep * span);
            int from = Math.max(left, sx - 14), to = Math.min(right, sx + 14);
            if (to > from) {
                int mid = Math.max(from, Math.min(to, sx));
                if (mid > from) Draw.gradient(g, from, y - 1, mid - from, 1, 0, Draw.alpha(shine, 0f), Draw.alpha(shine, .9f), false);
                if (to > mid) Draw.gradient(g, mid, y - 1, to - mid, 1, 0, Draw.alpha(shine, .9f), Draw.alpha(shine, 0f), false);
            }
        }
        for (int i = 0, dx = left + 18; dx + 4 < right; i++, dx += 26) {
            float edge = Math.min(1f, Math.min(dx - left, right - dx) / 40f);
            float lit = (float) Math.max(0, 1 - Math.abs((dx - left) / (double) Math.max(1, span) - sweep) * 10);
            int stud = Draw.alpha(Draw.lerp(gold, shine, lit), edge);
            boolean jewel = i % 3 == 1;
            if (jewel) {
                // A cut jewel in a gold setting, with a small drop hanging under it.
                Draw.rect(g, dx - 1, y, 5, 3, Draw.alpha(deep, edge));
                Draw.rect(g, dx, y - 1, 3, 5, Draw.alpha(deep, edge));
                Draw.rect(g, dx, y, 3, 3, stud);
                Draw.rect(g, dx + 1, y + 1, 1, 1, Draw.alpha(shine, (.5f + .5f * lit) * edge));
                Draw.rect(g, dx + 1, y + 5, 1, 2, Draw.alpha(amber, .8f * edge));
                Draw.rect(g, dx, y + 7, 3, 2, Draw.alpha(gold, .9f * edge));
            } else {
                // A small diamond stud bridging the two rules.
                Draw.rect(g, dx + 1, y, 1, 3, stud);
                Draw.rect(g, dx, y + 1, 3, 1, stud);
            }
        }
    }

    /**
     * Ocean's edge: water hanging under the rim with a wave rolling along its surface, two
     * swells of different length added together so it never looks like a clean sine. Where
     * the wave peaks, the crest turns to foam and now and then throws a droplet up. Drawn in
     * 3-pixel columns, so a wide panel is a couple of hundred fills, not one per pixel.
     * Without animation the water lies still in the same shape.
     */
    private static void waves(GuiGraphicsExtractor g, int left, int right, int y, double time) {
        int sea = Theme.accent(), deep = Theme.accent2(), foam = Theme.crown();
        double t = Theme.decorative() ? time : 0;
        int span = right - left;
        Draw.gradient(g, left, y - 1, span / 2, 1, 0, Draw.alpha(deep, .2f), Draw.alpha(sea, .9f), false);
        Draw.gradient(g, left + span / 2, y - 1, span / 2, 1, 0, Draw.alpha(sea, .9f), Draw.alpha(deep, .2f), false);
        final int COL = 3;
        for (int x = left; x < right; x += COL) {
            int w = Math.min(COL, right - x);
            float edge = Math.min(1f, Math.min(x - left, right - x) / 40f);
            double h = 3.2 + 1.8 * Math.sin(x * .07 - t * 1.6) + 1.1 * Math.sin(x * .023 + t * .9 + 1.3);
            int depth = Math.max(1, (int) Math.round(h));
            // Water: lighter at the surface, deeper below, all fading out toward the corners.
            Draw.gradient(g, x, y, w, depth, 0, Draw.alpha(sea, .75f * edge), Draw.alpha(deep, .35f * edge), true);
            // Foam where the wave is high.
            float crest = (float) Math.max(0, (h - 4.6) / 1.8);
            if (crest > 0) Draw.rect(g, x, y + depth - 1, w, 1, Draw.alpha(foam, Math.min(1f, crest) * .9f * edge));
        }
        if (!Theme.decorative()) return;
        // Spray: a droplet thrown up off a crest, arcing and falling back.
        for (int k = 0; k < 4; k++) {
            double phase = (time * .6 + k * .25) % 1.0;
            int slot = (int) Math.floor(time * .6 + k * .25);
            int sx = left + 20 + Math.floorMod(slot * 131 + k * 71, Math.max(1, span - 40));
            int up = (int) Math.round(Math.sin(phase * Math.PI) * 6);
            int dx = (int) Math.round(phase * 4);
            float a = (float) Math.sin(phase * Math.PI) * Math.min(1f, Math.min(sx - left, right - sx) / 40f);
            Draw.rect(g, sx + dx, y - 2 - up, 1, 1, Draw.alpha(foam, .9f * a));
            if (k % 2 == 0) Draw.rect(g, sx + dx + 2, y - 1 - up / 2, 1, 1, Draw.alpha(sea, .8f * a));
        }
    }

    /**
     * Sunset's edge: the rim is a horizon. A sun sits half-set on it about two thirds along,
     * banded like a low sun seen through haze, with a soft glow that breathes; the rim runs
     * rose to gold toward it; thin bands of afterglow lie below; and now and then a pair of
     * birds crosses the sky above. Without animation the sun is the same and no birds fly.
     */
    private static void sunset(GuiGraphicsExtractor g, int left, int right, int y, double time) {
        int gold = Theme.accent(), rose = Theme.accent2(), sun = Theme.crown();
        int span = right - left;
        if (span < 60) return;
        int cx = left + span * 2 / 3;
        boolean moving = Theme.decorative();
        // The horizon: rose at the far ends, gold where the sun is.
        Draw.gradient(g, left, y - 1, cx - left, 2, 1, Draw.alpha(rose, .15f), Draw.alpha(gold, .95f), false);
        Draw.gradient(g, cx, y - 1, right - cx, 2, 1, Draw.alpha(gold, .95f), Draw.alpha(rose, .15f), false);
        // Afterglow under the horizon, fading downward and outward from the sun.
        Draw.gradient(g, cx - 90, y + 2, 90, 1, 0, Draw.alpha(rose, 0f), Draw.alpha(rose, .45f), false);
        Draw.gradient(g, cx, y + 2, 90, 1, 0, Draw.alpha(rose, .45f), Draw.alpha(rose, 0f), false);
        Draw.gradient(g, cx - 50, y + 5, 50, 1, 0, Draw.alpha(gold, 0f), Draw.alpha(gold, .3f), false);
        Draw.gradient(g, cx, y + 5, 50, 1, 0, Draw.alpha(gold, .3f), Draw.alpha(gold, 0f), false);
        // The glow around the sun, breathing slowly.
        float breath = moving ? (float) (.75 + .25 * Math.sin(time * 1.2)) : .85f;
        Draw.roundedRect(g, cx - 13, y - 13, 26, 13, 6, Draw.alpha(gold, .10f * breath));
        Draw.roundedRect(g, cx - 10, y - 10, 20, 10, 5, Draw.alpha(gold, .14f * breath));
        // The sun: a half disc on the rim, built row by row, yellow at the top to gold at the
        // horizon, with two thin haze bands cut across its lower half.
        final int R = 7;
        for (int r = 0; r < R; r++) {
            int half = (int) Math.round(Math.sqrt(R * R - (r + .5) * (r + .5)));
            int row = y - 2 - r;
            if (r == 1 || r == 3) {
                Draw.rect(g, cx - half, row, half * 2, 1, Draw.alpha(rose, .35f));
                continue;
            }
            Draw.rect(g, cx - half, row, half * 2, 1, Draw.lerp(gold, sun, r / (float) (R - 1)));
        }
        if (!moving) return;
        // Birds: a pair of small "v"s crossing the sky every so often, flapping.
        double phase = (time / 9.0) % 1.0;
        if (phase < .6) {
            float p = (float) (phase / .6);
            int bx = right - (int) Math.round(p * (span + 20));
            float a = Math.min(1f, Math.min(p * 6, (1 - p) * 6));
            boolean up = Math.sin(time * 9) > 0;
            for (int b = 0; b < 2; b++) {
                int x = bx + b * 9, by = y - 11 + b * 3;
                if (x < left + 4 || x > right - 6) continue;
                int c = Draw.alpha(Theme.bg(), .9f * a);
                Draw.rect(g, x, by + (up ? 0 : 1), 1, 1, c);
                Draw.rect(g, x + 1, by + 1, 1, 1, c);
                Draw.rect(g, x + 2, by + (up ? 0 : 1), 1, 1, c);
                Draw.rect(g, x - 1, by + (up ? -1 : 1), 1, 1, Draw.alpha(c, .7f));
                Draw.rect(g, x + 3, by + (up ? -1 : 1), 1, 1, Draw.alpha(c, .7f));
            }
        }
    }

    /**
     * Cherry Blossom's edge: a dark branch runs along the rim, dipping slightly and putting out
     * short twigs; small four-petal flowers with pollen-yellow hearts sit along it, a
     * few still in bud. Petals come loose and drift down and sideways on a breeze, turning
     * over as they go. Without animation the branch and flowers stay and no petals fall.
     */
    private static void blossom(GuiGraphicsExtractor g, int left, int right, int y, double time) {
        int petal = Theme.accent(), blush = Theme.accent2(), heart = Theme.crown();
        int bark = Draw.lerp(Theme.bg(), 0xFF000000, .25f);
        int barkLit = Draw.lerp(Theme.bg(), Theme.muted(), .25f);
        int span = right - left;
        // The branch: a two-pixel line that wanders a pixel up and down along the rim.
        for (int x = left; x < right; x += 4) {
            float edge = Math.min(1f, Math.min(x - left, right - x) / 30f);
            int dy = (int) Math.round(Math.sin(x * .045) * 1.2);
            int w = Math.min(4, right - x);
            Draw.rect(g, x, y - 1 + dy, w, 2, Draw.alpha(bark, .95f * edge));
            Draw.rect(g, x, y - 1 + dy, w, 1, Draw.alpha(barkLit, .6f * edge));
        }
        for (int i = 0, dx = left + 16; dx + 8 < right; i++, dx += 27 + (i * 13) % 17) {
            float edge = Math.min(1f, Math.min(dx - left, right - dx) / 40f);
            int by = y - 1 + (int) Math.round(Math.sin(dx * .045) * 1.2);
            // A short twig angled off the branch, the flower at its end.
            boolean upward = i % 2 == 0;
            int tx = dx + 2, ty = upward ? by - 3 : by + 3;
            Draw.rect(g, dx, upward ? by - 1 : by + 2, 1, 1, Draw.alpha(bark, edge));
            Draw.rect(g, dx + 1, upward ? by - 2 : by + 3, 1, 1, Draw.alpha(bark, edge));
            if (i % 5 == 3) {
                // A bud: a small closed blush oval.
                Draw.roundedRect(g, tx, ty - 1, 3, 3, 1, Draw.alpha(blush, .9f * edge));
                Draw.rect(g, tx + 1, ty - 1, 1, 1, Draw.alpha(petal, edge));
                continue;
            }
            // A flower: four petals around the heart and one in the middle of the light side.
            int p = Draw.alpha(petal, .95f * edge), pl = Draw.alpha(blush, .95f * edge);
            Draw.rect(g, tx, ty - 2, 2, 2, pl);
            Draw.rect(g, tx - 2, ty, 2, 2, p);
            Draw.rect(g, tx + 2, ty, 2, 2, p);
            Draw.rect(g, tx, ty + 2, 2, 2, p);
            Draw.rect(g, tx - 1, ty - 1, 1, 1, Draw.alpha(pl, .6f));
            Draw.rect(g, tx, ty, 2, 2, Draw.alpha(heart, edge));
        }
        if (!Theme.decorative()) return;
        // Petals on the wind: drift right and down, sway, turn over, and fade.
        for (int k = 0; k < 6; k++) {
            double phase = (time * (.14 + (k % 3) * .03) + k / 6.0) % 1.0;
            int slot = (int) Math.floor(time * (.14 + (k % 3) * .03) + k / 6.0);
            int sx = left + 10 + Math.floorMod(slot * 113 + k * 67, Math.max(1, span - 40));
            int fx = sx + (int) Math.round(phase * 18 + Math.sin(phase * 8 + k) * 2);
            int fy = y + 1 + (int) Math.round(phase * 20);
            if (fx >= right - 2) continue;
            float a = (float) Math.min(1, Math.min(phase * 6, (1 - phase) * 2.5))
                    * Math.min(1f, Math.min(fx - left, right - fx) / 40f);
            if (a < .04f) continue;
            int c = Draw.alpha(k % 2 == 0 ? petal : blush, .9f * a);
            // Turning over: wide, then narrow, then wide again.
            if (Math.sin(time * 3 + k * 1.3) > 0) Draw.rect(g, fx, fy, 2, 1, c);
            else Draw.rect(g, fx, fy, 1, 2, c);
        }
    }

    /** Kept short: a lollipop must not hang down over a panel's title. */
    private static final int[] STICKS = {3, 5, 2, 4, 3};

    /**
     * Candy's edge: the rim is a candy cane, slanted pink and white stripes that slowly roll
     * along it. Lollipops hang from it on short sticks, their swirl turning; between them,
     * sprinkles in the theme's sweet colours are scattered just under the rim and twinkle.
     * Without animation the stripes and swirls hold still.
     */
    private static void candy(GuiGraphicsExtractor g, int left, int right, int y, double time) {
        int mint = Theme.accent(), pink = Theme.accent2(), lemon = Theme.crown();
        int cream = Theme.text();
        boolean moving = Theme.decorative();
        // The cane: 3 rows tall, stripes 4 wide, each row shifted one so they slant.
        int roll = moving ? (int) Math.floor(time * 6) : 0;
        for (int row = 0; row < 3; row++) {
            int ry = y - 2 + row;
            for (int x = left; x < right; x += 4) {
                int w = Math.min(4, right - x);
                float edge = Math.min(1f, Math.min(x - left, right - x) / 30f);
                boolean pinkStripe = Math.floorMod((x - left) / 4 + row + roll, 2) == 0;
                Draw.rect(g, x, ry, w, 1, Draw.alpha(pinkStripe ? pink : cream, (row == 0 ? .95f : .85f) * edge));
            }
        }
        int[] sweets = {pink, mint, lemon, cream, Theme.obs()};
        for (int i = 0, dx = left + 22; dx + 8 < right; i++, dx += 46 + (i * 19) % 27) {
            float edge = Math.min(1f, Math.min(dx - left, right - dx) / 40f);
            int stick = STICKS[i % STICKS.length];
            Draw.rect(g, dx + 2, y + 1, 1, stick, Draw.alpha(cream, .85f * edge));
            // The lollipop: a round sweet in two colours with a highlight that circles it.
            int cy = y + 1 + stick, col = i % 2 == 0 ? mint : pink, other = i % 2 == 0 ? pink : lemon;
            Draw.roundedRect(g, dx - 1, cy, 7, 7, 3, Draw.alpha(col, edge));
            Draw.roundedRect(g, dx + 1, cy + 2, 3, 3, 1, Draw.alpha(other, edge));
            double a = moving ? time * 2.4 + i : i;
            int hx = dx + 2 + (int) Math.round(Math.cos(a) * 2), hy = cy + 3 + (int) Math.round(Math.sin(a) * 2);
            Draw.rect(g, hx, hy, 1, 1, Draw.alpha(cream, .95f * edge));
        }
        // Sprinkles: little two-pixel bars lying at angles just under the rim.
        for (int k = 0, sx = left + 9; sx + 2 < right; k++, sx += 11 + (k * 7) % 9) {
            float edge = Math.min(1f, Math.min(sx - left, right - sx) / 40f);
            int sy = y + 3 + (k * 5) % 6;
            float tw = moving ? (float) (.65 + .35 * Math.sin(time * 3 + k * 1.7)) : .85f;
            int c = Draw.alpha(sweets[k % sweets.length], tw * edge);
            if (k % 2 == 0) Draw.rect(g, sx, sy, 2, 1, c);
            else Draw.rect(g, sx, sy, 1, 2, c);
        }
    }

    private static final int[] ICICLES = {4, 2, 6, 3, 5, 2};

    /**
     * Snow's edge: soft drifts heaped on top of the rim, made of a few overlapping mounds
     * with a cool shadow under them; small icicles hanging beneath; and flakes falling down
     * across the top of the panel, each swaying on its own and fading as it lands. Without
     * animation the drifts and icicles stay and the flakes sit still where they are.
     */
    private static void snow(GuiGraphicsExtractor g, int left, int right, int y, double time) {
        int frost = Theme.accent(), lilac = Theme.accent2(), white = Theme.crown();
        int span = right - left;
        // The rim, then the drifts sitting on it: wide low mounds, brighter on top.
        Draw.gradient(g, left, y - 1, span / 2, 1, 0, Draw.alpha(lilac, .2f), Draw.alpha(frost, .8f), false);
        Draw.gradient(g, left + span / 2, y - 1, span / 2, 1, 0, Draw.alpha(frost, .8f), Draw.alpha(lilac, .2f), false);
        for (int i = 0, dx = left + 8; dx + 10 < right; i++, dx += 40 + (i * 23) % 31) {
            float edge = Math.min(1f, Math.min(dx - left, right - dx) / 40f);
            int w = 22 + (i * 17) % 16, h = 3 + i % 2;
            int end = Math.min(right, dx + w);
            int ww = end - dx;
            if (ww < 6) break;
            Draw.roundedRect(g, dx, y - h, ww, h + 1, Math.min(h, ww / 2), Draw.alpha(white, .92f * edge));
            Draw.roundedRect(g, dx + ww / 4, y - h - 1, ww / 2, 2, 1, Draw.alpha(white, .92f * edge));
            Draw.rect(g, dx + 2, y, ww - 4, 1, Draw.alpha(lilac, .45f * edge));
        }
        // Icicles under the rim: thin tapering points in pale frost.
        for (int i = 0, dx = left + 21; dx + 3 < right; i++, dx += 17 + (i * 7) % 13) {
            float edge = Math.min(1f, Math.min(dx - left, right - dx) / 40f);
            int len = ICICLES[i % ICICLES.length];
            Draw.rect(g, dx, y + 1, 2, Math.max(1, len - 1), Draw.alpha(frost, .7f * edge));
            Draw.rect(g, dx, y + len, 1, 1, Draw.alpha(white, .8f * edge));
        }
        // Flakes: fall from just above the rim to about two rows below, swaying, then fade.
        boolean moving = Theme.decorative();
        for (int k = 0, fx0 = left + 11; fx0 < right; k++, fx0 += 21 + (k * 9) % 14) {
            double phase = moving ? (time * (.12 + (k % 5) * .025) + k * .37) % 1.0 : (k * .37) % 1.0;
            int fx = fx0 + (int) Math.round(Math.sin(phase * 7 + k) * 3);
            int fy = y - 4 + (int) Math.round(phase * 22);
            float a = (float) Math.min(1, Math.min(phase * 5, (1 - phase) * 3))
                    * Math.min(1f, Math.min(fx0 - left, right - fx0) / 40f);
            if (a < .04f) continue;
            if (k % 3 == 0) {
                // A bigger flake: a small six-armed cross.
                Draw.rect(g, fx - 1, fy, 3, 1, Draw.alpha(white, .55f * a));
                Draw.rect(g, fx, fy - 1, 1, 3, Draw.alpha(white, .55f * a));
            }
            Draw.rect(g, fx, fy, 1, 1, Draw.alpha(white, .9f * a));
        }
    }

    private static final int[] VINES = {8, 4, 11, 5, 7, 3, 9, 6};

    /**
     * Forest's edge: a mossy rim with short vines hanging from it, each a stem with small
     * leaves set alternately left and right and swaying gently. Every so often a leaf comes
     * loose and drifts down, rocking as it falls, and fades. Without animation the vines hang
     * still and nothing falls.
     */
    private static void leaves(GuiGraphicsExtractor g, int left, int right, int y, double time) {
        int fern = Theme.accent(), moss = Theme.accent2(), berry = Theme.crown();
        int stem = Draw.lerp(fern, 0xFF000000, .35f);
        boolean moving = Theme.decorative();
        int span = right - left;
        Draw.gradient(g, left, y - 1, span / 2, 2, 1, Draw.alpha(moss, .2f), Draw.alpha(fern, .9f), false);
        Draw.gradient(g, left + span / 2, y - 1, span / 2, 2, 1, Draw.alpha(fern, .9f), Draw.alpha(moss, .2f), false);
        for (int i = 0, dx = left + 14; dx + 6 < right; i++, dx += 31 + (i * 13) % 19) {
            float edge = Math.min(1f, Math.min(dx - left, right - dx) / 40f);
            int len = VINES[i % VINES.length];
            // The sway grows toward the free end of the vine.
            double sway = moving ? Math.sin(time * 1.1 + i * 1.7) : 0;
            for (int row = 0; row < len; row++) {
                int off = (int) Math.round(sway * row / (double) len * 2);
                Draw.rect(g, dx + off, y + row, 1, 1, Draw.alpha(stem, .9f * edge));
                if (row % 3 == 1) {
                    // A leaf on alternating sides: two pixels wide, lit on top.
                    boolean onLeft = (row / 3 + i) % 2 == 0;
                    int lx = onLeft ? dx + off - 2 : dx + off + 1;
                    Draw.rect(g, lx, y + row, 2, 1, Draw.alpha(fern, .95f * edge));
                    Draw.rect(g, lx, y + row + 1, 2, 1, Draw.alpha(Draw.lerp(fern, moss, .5f), .8f * edge));
                }
            }
            // Every fourth vine carries a berry at its tip.
            if (i % 4 == 2) {
                int off = (int) Math.round(sway * 2);
                Draw.roundedRect(g, dx + off - 1, y + len, 3, 3, 1, Draw.alpha(berry, edge));
            }
        }
        if (!moving) return;
        // Falling leaves: loose ones drift down and sideways, rocking, and fade near the end.
        for (int k = 0; k < 3; k++) {
            double phase = (time * .18 + k / 3.0) % 1.0;
            int slot = (int) Math.floor(time * .18 + k / 3.0);
            int sx = left + 24 + Math.floorMod(slot * 149 + k * 89, Math.max(1, span - 48));
            int fx = sx + (int) Math.round(Math.sin(phase * 9 + k) * 4);
            int fy = y + 2 + (int) Math.round(phase * 18);
            float a = (float) Math.min(1, (1 - phase) * 2.5) * Math.min(1f, Math.min(sx - left, right - sx) / 40f);
            boolean tilt = Math.sin(phase * 9 + k) > 0;
            int c = Draw.alpha(k == 1 ? moss : fern, .85f * a);
            Draw.rect(g, fx, fy, 2, 1, c);
            Draw.rect(g, tilt ? fx + 1 : fx - 1, fy + 1, 2, 1, Draw.alpha(c, .7f));
        }
    }

    private static final int[] BLOBS = {6, 3, 8, 4, 5, 2, 7};

    /**
     * Red Lava's edge: a molten seam whose heat pulses slowly along its length, heavy drops
     * that swell, stretch and glow hotter at the tip, and a few embers drifting up off the
     * rim and cooling from gold to red as they rise. Without animation the drops hang still
     * and the embers are left out.
     */
    private static void lava(GuiGraphicsExtractor g, int left, int right, int y, double time) {
        int hot = Theme.accent(), heat = Theme.accent2(), core = Theme.crown();
        // The seam: red at the ends, orange in the middle, with a bright band that drifts.
        Draw.gradient(g, left, y - 1, (right - left) / 2, 2, 1, Draw.alpha(hot, .2f), Draw.alpha(heat, .95f), false);
        Draw.gradient(g, left + (right - left) / 2, y - 1, (right - left) / 2, 2, 1, Draw.alpha(heat, .95f), Draw.alpha(hot, .2f), false);
        if (Theme.decorative()) {
            int span = right - left, band = Math.min(60, span / 3);
            int bx = left + (int) ((time * 18) % (span + band)) - band;
            int from = Math.max(left, bx), to = Math.min(right, bx + band);
            if (to > from) Draw.rect(g, from, y - 1, to - from, 1, Draw.alpha(core, .55f));
        }
        for (int i = 0, dx = left + 16; dx + 6 < right; i++, dx += 33 + (i * 17) % 21) {
            float edge = Math.min(1f, Math.min(dx - left, right - dx) / 40f);
            // Each drop swells and sags on its own slow beat, as if about to fall.
            double beat = Theme.decorative() ? Math.sin(time * .9 + i * 2.3) : 0;
            int len = BLOBS[i % BLOBS.length] + (int) Math.round(beat * 1.5);
            int body = Draw.alpha(Draw.lerp(hot, heat, .35f), .9f * edge);
            Draw.roundedRect(g, dx + 1, y - 1, 4, len + 2, 2, body);
            // The bead at the end is hotter than the neck, and glows.
            int tip = Draw.alpha(Draw.lerp(heat, core, .45f + .25f * (float) beat), .95f * edge);
            Draw.roundedRect(g, dx - 1, y + len - 1, 8, 8, 4, Draw.alpha(heat, .18f * edge));
            Draw.roundedRect(g, dx, y + len, 6, 5, 3, tip);
            Draw.rect(g, dx + 2, y + len + 1, 1, 1, Draw.alpha(core, edge));
        }
        if (!Theme.decorative()) return;
        // Embers: rise off the rim, drift sideways, and cool as they go.
        for (int i = 0, dx = left + 9; dx < right; i++, dx += 27 + (i * 13) % 19) {
            double phase = (time * (.28 + (i % 4) * .07) + i * .41) % 1.0;
            int ex = dx + (int) Math.round(Math.sin(phase * 6.28 + i) * 2);
            int ey = y - 3 - (int) Math.round(phase * 11);
            float a = (float) (1 - phase) * Math.min(1f, Math.min(dx - left, right - dx) / 40f);
            int c = Draw.lerp(core, hot, (float) phase);
            Draw.rect(g, ex, ey, i % 3 == 0 ? 2 : 1, i % 3 == 0 ? 2 : 1, Draw.alpha(c, .9f * a));
        }
    }

    private static final int[] SHARDS = {9, 5, 12, 6, 8, 4, 10, 7};

    /**
     * Blue Crystal's edge: shards of ice hanging from the rim, each a narrowing column with
     * a lit left facet and a shaded right one, so they read as cut stone rather than drips.
     * Every few seconds a glint runs along the edge and catches each shard as it passes.
     * Still (no glint) when animations are reduced or off.
     */
    private static void crystals(GuiGraphicsExtractor g, int left, int right, int y, double time) {
        int ice = Theme.accent(), deep = Theme.accent2(), frost = Theme.crown();
        Draw.gradient(g, left, y - 1, right - left, 2, 1, Draw.alpha(deep, .15f), Draw.alpha(ice, .85f), false);
        Draw.gradient(g, left + (right - left) / 2, y - 1, (right - left) / 2, 2, 1, Draw.alpha(ice, .85f), Draw.alpha(deep, .2f), false);
        // Where the glint is along the edge, 0..1, once every ~3.5 seconds; negative when idle.
        double sweep = Theme.decorative() ? (time / 3.5) % 1.0 * 1.6 - .3 : -10;
        int span = Math.max(1, right - left);
        for (int i = 0, dx = left + 12; dx + 7 < right; i++, dx += 29 + (i * 11) % 17) {
            int len = SHARDS[i % SHARDS.length];
            int w = len >= 9 ? 7 : 5;
            float edge = Math.min(1f, Math.min(dx - left, right - dx) / 40f);
            float glint = (float) Math.max(0, 1 - Math.abs((dx - left) / (double) span - sweep) * 9);
            int body = Draw.alpha(Draw.lerp(deep, ice, .55f), .85f * edge);
            int lit = Draw.alpha(Draw.lerp(ice, frost, .35f + .65f * glint), .95f * edge);
            int shade = Draw.alpha(Draw.lerp(deep, 0xFF000000, .25f), .8f * edge);
            // Columns narrow toward the point: full width for the top half, then a step in
            // every two rows, which at GUI scale reads as a clean taper.
            int top = len / 2, halfW = w / 2;
            // The straight upper half is three rectangles, not one per row.
            Draw.rect(g, dx, y, halfW, top, lit);
            Draw.rect(g, dx + halfW, y, w - halfW, top, shade);
            Draw.rect(g, dx + halfW - 1, y, 1, top, body);
            for (int row = top; row < len; row++) {
                int inset = Math.min(w / 2, (row - top) / 2 + 1);
                int cw = w - inset * 2;
                if (cw <= 0) break;
                int rx = dx + inset, ry = y + row;
                int half = Math.max(1, cw / 2);
                Draw.rect(g, rx, ry, half, 1, lit);
                Draw.rect(g, rx + half, ry, cw - half, 1, cw > 1 ? shade : lit);
                if (cw >= 5) Draw.rect(g, rx + half - 1, ry, 1, 1, body);
            }
            // A pinprick of light at the tip while the glint is over it.
            if (glint > .05f) {
                int tip = y + len;
                Draw.rect(g, dx + w / 2, tip, 1, 1, Draw.alpha(frost, glint * edge));
                Draw.rect(g, dx + w / 2 - 1, tip - 2, 3, 1, Draw.alpha(frost, .5f * glint * edge));
            }
        }
    }
}
