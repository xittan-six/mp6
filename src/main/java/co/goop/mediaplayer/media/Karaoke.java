package co.goop.mediaplayer.media;

import co.goop.mediaplayer.ui.Anim;
import co.goop.mediaplayer.ui.Draw;
import co.goop.mediaplayer.ui.HudLayout;
import co.goop.mediaplayer.ui.Setting;
import co.goop.mediaplayer.ui.Theme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.List;

/** The line being sung, big, filling with the theme's colours, with the next one waiting under it. */
final class Karaoke {
    private Karaoke() { }

    static final String ID = "media.karaoke";
    private static final int W = 340, BIG = 24, SMALL = 15;
    static boolean on;
    private static boolean next = true, backing;
    private static final Anim scroll = new Anim();
    private static String scrollKey = "";

    static List<Setting> settings() {
        return List.of(
                new Setting.Section("Karaoke"),
                new Setting.Toggle("Karaoke mode", "Big lyrics on screen that fill as they are sung. Uses LRCLIB too. Place and resize them with Move on screen.",
                        () -> on, v -> on = v),
                new Setting.Toggle("Next line", "Show the next line under the one being sung.", () -> next, v -> next = v),
                new Setting.Toggle("Karaoke backing", "A dark strip behind the words.", () -> backing, v -> backing = v),
                new Setting.KeyAction("media.karaoke", "Karaoke key", "Turn karaoke mode on or off.", "On/Off", () -> on = !on));
    }

    static void init() { HudLayout.register(ID, "Karaoke", .5f, .74f, () -> on, Karaoke::draw); }

    static boolean showing() {
        MediaSource.Now n = MediaSource.now();
        return on && MediaPlayer.enabled() && n != null && n.playing() && !n.title().isBlank();
    }

    private static int[] draw(GuiGraphicsExtractor g, Font font, int x, int y, boolean sample) {
        int h = BIG + (next ? SMALL : 0) + 4;
        if (g == null) return new int[]{W, h};
        MediaPlayer.Song s = MediaPlayer.song(sample, true);
        if (s == null || s.lyrics() == null || s.lyrics().state() != Lyrics.State.FOUND) return new int[]{W, h};
        List<Lyrics.Line> lines = s.lyrics().lines();
        long pos = s.lyricPos();
        int cur = Lyrics.index(lines, pos);
        if (!s.key().equals(scrollKey) || Math.abs(scroll.value() - cur) > 2) { scroll.set(cur); scrollKey = s.key(); }
        float at = scroll.to(cur, Theme.EASE_FAST * .7f);
        if (backing) Draw.roundedRect(g, x, y, W, h, Theme.RADIUS, Draw.alpha(Theme.bg(), .6f));
        float old = Draw.opacity();
        for (int i = Math.max(0, cur - 1); i <= Math.min(lines.size() - 1, cur + 2); i++) {
            float d = i - at;
            float show = d < 0 ? 1 + d : d > 1 ? 2 - d : 1;
            if (!next && d > 0) show = 1 - d;
            if (show <= .02f) continue;
            String text = lines.get(i).text().isEmpty() ? "\u266a" : lines.get(i).text();
            float big = Math.max(0, 1 - Math.abs(d));
            // Big for the line being sung, ordinary for the next; either shrinks to fit rather than lose words.
            float scale = Math.min(1f + .8f * big, (W - 12f) / Math.max(1, font.width(text)));
            float ly = y + 2 + BIG / 2f + (d < 0 ? d * 14 : d * (BIG + SMALL) / 2f);
            var pose = g.pose();
            pose.pushMatrix();
            pose.translate(x + W / 2f, ly);
            pose.scale(scale, scale);
            Draw.opacity(old * Math.min(1f, show) * (.6f + .4f * big));
            if (i <= cur) MediaPlayer.fill(g, font, text, i < cur ? text.length() : Lyrics.sung(lines, i, pos), Theme.text(), Theme.accent(), Theme.accent2());
            else Draw.textCentered(g, font, text, 0, -4, Theme.text());
            pose.popMatrix();
        }
        Draw.opacity(old);
        return new int[]{W, h};
    }
}
