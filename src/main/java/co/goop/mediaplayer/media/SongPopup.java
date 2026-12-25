package co.goop.mediaplayer.media;

import co.goop.mediaplayer.ui.Anim;
import co.goop.mediaplayer.ui.Draw;
import co.goop.mediaplayer.ui.HudLayout;
import co.goop.mediaplayer.ui.Motif;
import co.goop.mediaplayer.ui.Setting;
import co.goop.mediaplayer.ui.Theme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.List;

/** A small card that slides in when a new song starts, then leaves. */
final class SongPopup {
    private SongPopup() { }

    static final String ID = "media.popup";
    private static final int H = 40, ART = 28, SLIDE = 350;
    static boolean on, alone;
    private static double seconds = 4;
    private static String last = "";
    private static long changedAt, shownAt;

    static List<Setting> settings() {
        return List.of(
                new Setting.Section("Song pop-up"),
                new Setting.Toggle("Song pop-up", "The cover and title slide in when a new song starts.", () -> on, v -> on = v),
                new Setting.Slider("Pop-up time", "How long it stays.", 2, 12, 1, () -> seconds, v -> seconds = v, "s"),
                new Setting.Toggle("Only the pop-up", "Hides the player the rest of the time. Opening chat brings it back.", () -> alone, v -> alone = v));
    }

    static void init() { HudLayout.register(ID, "Song pop-up", .5f, .05f, () -> on, SongPopup::draw); }

    static void tick(MediaSource.Now n) {
        if (n == null || !n.playing() || n.title().isBlank()) return;
        long t = System.currentTimeMillis();
        if (!n.key().equals(last)) {
            last = n.key();
            changedAt = t;
        }
        // Apps often send the cover a moment after the title: wait for it, but not for long.
        if (changedAt > 0 && (!n.art().isEmpty() || t - changedAt > 1500)) {
            changedAt = 0;
            shownAt = t;
        }
    }

    static boolean showing() {
        return on && MediaPlayer.enabled() && MediaSource.now() != null && System.currentTimeMillis() - shownAt < seconds * 1000 + SLIDE * 2;
    }

    private static int[] draw(GuiGraphicsExtractor g, Font font, int x, int y, boolean sample) {
        MediaPlayer.Song s = MediaPlayer.song(sample, false);
        if (s == null) return new int[]{160, H};
        int w = Math.max(130, Math.min(230, ART + 24 + Math.max(Draw.boldWidth(font, s.title()), font.width(s.artist()))));
        if (g == null) return new int[]{w, H};
        float p = 1;
        if (!sample) {
            long t = System.currentTimeMillis() - shownAt, end = (long) (seconds * 1000) + SLIDE;
            p = t < end ? Anim.outQuint(t / (float) SLIDE) : 1 - Anim.outCubic((t - end) / (float) SLIDE);
            if (Theme.motionScale() <= 0) p = 1;
        }
        float old = Draw.opacity(Draw.opacity() * p);
        // Moved to keep clear of something, it only fades: sliding in would cross it.
        if (sample || !HudLayout.moved(ID)) y -= Math.round((1 - p) * 24);
        Draw.roundedRect(g, x, y, w, H, Theme.RADIUS, Draw.alpha(Theme.bg(), .85f));
        Draw.gradient(g, x, y, w, H, Theme.RADIUS, Draw.alpha(MediaPlayer.wash(s), .22f), Draw.alpha(Theme.accent2(), .06f), false);
        Draw.roundedRing(g, x, y, w, H, Theme.RADIUS, Draw.alpha(Theme.line(), .6f));
        if (MediaPlayer.edge()) Motif.draw(g, x, y, w, Theme.RADIUS);
        MediaPlayer.cover(g, font, x + 6, y + 6, ART, Theme.RADIUS_SM, s.sample());
        int tx = x + ART + 13, room = w - ART - 20;
        Draw.text(g, font, "Now playing", tx, y + 5, Theme.accent());
        Draw.textBold(g, font, Draw.fitBold(font, s.title(), room), tx, y + 16, Theme.text());
        Draw.text(g, font, Draw.fit(font, s.artist(), room), tx, y + 27, Theme.muted());
        Draw.opacity(old);
        return new int[]{w, H};
    }
}
