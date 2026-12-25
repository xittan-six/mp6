package co.goop.mediaplayer.ui;

import co.goop.mediaplayer.Config;
import net.minecraft.client.Minecraft;

import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/** The theme you make yourself: four colours and a top edge, shared as a short code. */
public final class MyTheme {
    private MyTheme() { }

    public static final String NAME = "My theme";
    private static int main = 0xFFFF5C8A, second = 0xFF7A6BFF, back = 0xFF1A1030, text = 0xFFF6F0FF;
    private static Palette.Motif motif = Palette.Motif.VOID;
    private static Palette built;

    private static final List<Palette.Motif> MOTIFS = List.of(Palette.Motif.values());
    private static final List<String> EDGES = List.of("Goo", "Bubbles", "Crystals", "Lava", "Void", "Gold", "Waves",
            "Leaves", "Snow", "Sunset", "Blossom", "Candy", "None");

    public static Palette palette() {
        if (built == null) built = Palette.custom(NAME, live(main), live(second), live(back), live(text), motif);
        return built;
    }

    private static int live(int c) { return Setting.Color.live(c) & 0xFFFFFF; }
    private static boolean active() { return Theme.palette().name().equals(NAME); }

    /** Changing any part of it puts the theme on, so the change can be seen. */
    private static void changed() {
        built = null;
        if (active()) Theme.apply(palette());
        else if (!Config.loading()) Theme.set(palette());
    }

    /** Chroma colours keep moving. */
    public static void tick() {
        if (active() && Stream.of(main, second, back, text).anyMatch(c -> c == Setting.Color.CHROMA)) {
            built = null;
            Theme.apply(palette());
        }
    }

    public static List<Setting> settings() {
        return List.of(
                new Setting.Section(NAME),
                new Setting.Color("My main colour", "Switches, bars and highlights.", () -> main, v -> { main = v; changed(); }),
                new Setting.Color("My second colour", "The other end of every gradient.", () -> second, v -> { second = v; changed(); }),
                new Setting.Color("My background", "The tint of the panels. It is darkened so text stays readable.", () -> back, v -> { back = v; changed(); }),
                new Setting.Color("My text colour", "Titles and lyrics.", () -> text, v -> { text = v; changed(); }),
                new Setting.Choice("My top edge", "The decoration along the top.", EDGES,
                        () -> EDGES.get(motif.ordinal()), v -> { motif = MOTIFS.get(EDGES.indexOf(v)); changed(); }),
                new Setting.Action("Share my theme", "Copies a code to send to a friend.", "Copy", MyTheme::copy),
                new Setting.Action("Use a friend's theme", "Copy their code first, then click. It replaces My theme.", "Paste", MyTheme::paste));
    }

    static String code() {
        return "MP6-" + part(main) + "-" + part(second) + "-" + part(back) + "-" + part(text) + "-" + motif.name();
    }

    private static String part(int c) { return Setting.Color.hex(c).replace("#", "").toUpperCase(Locale.ROOT); }

    /** Takes a code apart; false, changing nothing, if any piece of it is wrong. */
    static boolean use(String code) {
        String[] p = code == null ? new String[0] : code.trim().split("-");
        if (p.length != 6 || !p[0].equalsIgnoreCase("MP6")) return false;
        int[] c = new int[4];
        for (int i = 0; i < 4; i++) if ((c[i] = Setting.Color.parse(p[i + 1])) == Setting.Color.INVALID) return false;
        for (Palette.Motif m : MOTIFS) {
            if (!m.name().equalsIgnoreCase(p[5])) continue;
            main = c[0]; second = c[1]; back = c[2]; text = c[3]; motif = m;
            changed();
            return true;
        }
        return false;
    }

    private static void copy() {
        Minecraft.getInstance().keyboardHandler.setClipboard(code());
        Config.notice("Theme code copied");
    }

    private static void paste() {
        Config.notice(use(Minecraft.getInstance().keyboardHandler.getClipboard()) ? "Theme added" : "No theme code copied");
    }
}
