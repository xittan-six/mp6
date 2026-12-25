package co.goop.mediaplayer;

import co.goop.mediaplayer.media.MediaPlayer;
import co.goop.mediaplayer.ui.HudLayout;
import co.goop.mediaplayer.ui.MyTheme;
import co.goop.mediaplayer.ui.Palette;
import co.goop.mediaplayer.ui.Setting;
import co.goop.mediaplayer.ui.Theme;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Stream;

/** Everything the menu holds, in config/mediaplayer.properties, under each setting's own name. */
public final class Config {
    private Config() { }

    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("mediaplayer.properties");

    /** The menu shows this one as a grid of every theme. */
    public static final String THEME = "Theme";

    /** The look of the mod itself, ahead of the player's own settings. */
    private static List<Setting> look() {
        return List.of(
                new Setting.Section("Theme and motion"),
                new Setting.Choice(THEME, "The colours of the player and this menu.",
                        Palette.all().stream().map(Palette::name).toList(), () -> Theme.palette().name(), Config::theme),
                new Setting.Choice("Animations", "How much things move.", Theme.MOTION_STYLES, Theme::motion, Theme::motion));
    }

    private static void theme(String name) {
        for (Palette p : Palette.all()) if (p.name().equals(name)) Theme.set(p);
    }

    /** The menu's pages, in order. */
    public static Map<String, List<Setting>> tabs() {
        Map<String, List<Setting>> m = new LinkedHashMap<>(MediaPlayer.tabs());
        m.put("Look", Stream.concat(look().stream(), MyTheme.settings().stream()).toList());
        m.put("Extras", Stream.concat(MediaPlayer.extras().stream(), Updater.settings().stream()).toList());
        return m;
    }

    public static List<Setting> all() { return tabs().values().stream().flatMap(List::stream).toList(); }

    private static boolean loading;
    /** Settings are being read from the file, not changed by the player. */
    public static boolean loading() { return loading; }

    private static String notice = "";
    private static long noticeAt;
    /** A few words at the top of the menu for a moment. */
    public static void notice(String s) { notice = s; noticeAt = System.currentTimeMillis(); }
    public static String notice() { return System.currentTimeMillis() - noticeAt < 2500 ? notice : ""; }

    static void load() {
        loading = true;
        try { read(); } finally { loading = false; }
    }

    private static void read() {
        if (!Files.exists(FILE)) return;
        Properties p = new Properties();
        try (Reader in = Files.newBufferedReader(FILE)) {
            p.load(in);
        } catch (IOException | IllegalArgumentException e) {
            System.err.println("[MP6] could not read settings: " + e);
            return;
        }
        for (Setting s : all()) {
            String v = p.getProperty(s.label());
            if (v == null) continue;
            try {
                switch (s) {
                    case Setting.Toggle t -> t.set().accept(Boolean.parseBoolean(v));
                    case Setting.Slider t -> { double d = Double.parseDouble(v); if (Double.isFinite(d)) t.set().accept(t.typed(d)); }
                    case Setting.Choice t -> { if (t.options().contains(v) || t.label().equals(MediaPlayer.MUSIC_APP)) t.set().accept(v); }
                    case Setting.Color t -> { int c = Setting.Color.parse(v); if (c != Setting.Color.INVALID) t.set().accept(c); }
                    default -> { }
                }
            } catch (NumberFormatException bad) {
                System.err.println("[MP6] ignoring bad value for " + s.label());
            }
        }
        for (String id : HudLayout.ids()) {
            try {
                HudLayout.place(id, Float.parseFloat(p.getProperty(id + ".x", "" + HudLayout.fx(id))),
                        Float.parseFloat(p.getProperty(id + ".y", "" + HudLayout.fy(id))));
                HudLayout.setScale(id, Float.parseFloat(p.getProperty(id + ".scale", "1")));
            } catch (NumberFormatException bad) {
                HudLayout.reset(id);
            }
        }
    }

    public static void save() {
        Properties p = new Properties();
        for (Setting s : all()) {
            switch (s) {
                case Setting.Toggle t -> p.setProperty(s.label(), "" + t.get().getAsBoolean());
                case Setting.Slider t -> p.setProperty(s.label(), "" + t.get().getAsDouble());
                case Setting.Choice t -> p.setProperty(s.label(), t.get().get());
                case Setting.Color t -> p.setProperty(s.label(), Setting.Color.hex(t.get().getAsInt()));
                default -> { }
            }
        }
        for (String id : HudLayout.ids()) {
            p.setProperty(id + ".x", "" + HudLayout.fx(id));
            p.setProperty(id + ".y", "" + HudLayout.fy(id));
            p.setProperty(id + ".scale", "" + HudLayout.scale(id));
        }
        try {
            // Written beside and swapped in, so a crash mid-write cannot lose the settings.
            Path tmp = FILE.resolveSibling(FILE.getFileName() + ".tmp");
            try (Writer out = Files.newBufferedWriter(tmp)) { p.store(out, "MP6"); }
            Files.move(tmp, FILE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            System.err.println("[MP6] could not save settings: " + e);
        }
    }
}