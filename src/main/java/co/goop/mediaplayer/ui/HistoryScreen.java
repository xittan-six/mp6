package co.goop.mediaplayer.ui;

import co.goop.mediaplayer.media.Songs;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.List;

/** What you have listened to: this session, and your most played songs of all time. */
public final class HistoryScreen extends Screen {
    private static final int HEADER = 58, ROW = 24, PAD = 12;
    private static final List<String> TABS = List.of("This session", "Top songs");

    private final Screen parent;
    private int tab;
    private float target;
    private final Anim scroll = new Anim(0f);
    private boolean sure;

    public HistoryScreen(Screen parent) {
        super(Component.literal("Song history"));
        this.parent = parent;
    }

    private int w() { return Math.min(360, width - 24); }
    private int h() { return Math.min(340, height - 24); }
    private int left() { return (width - w()) / 2; }
    private int top() { return (height - h()) / 2; }
    private int listH() { return h() - HEADER - 8; }
    private List<Songs.Entry> songs() { return tab == 0 ? Songs.session() : Songs.top(); }
    private int maxScroll() { return Math.max(0, songs().size() * ROW - listH()); }

    static String time(long ms) {
        long m = ms / 60_000;
        if (m == 0) return ms / 1000 + " s";
        return m < 60 ? m + " min" : m / 60 + " h " + m % 60 + " min";
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float delta) {
        g.fill(0, 0, width, height, 0x60000000);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
        super.extractRenderState(g, mx, my, delta);
        int x = left(), y = top(), w = w(), h = h();
        Draw.shadow(g, x, y, w, h, Theme.RADIUS_LG, 1f);
        Draw.box(g, x, y, w, h, Theme.RADIUS_LG, Theme.panel(), Theme.border());
        Motif.draw(g, x, y, w, Theme.RADIUS_LG);
        Draw.textBold(g, font, "Song history", x + PAD, y + 13, Theme.text());
        Draw.textRight(g, font, "Session " + time(Songs.sessionMs()) + "  \u00b7  All time " + time(Songs.totalMs()), x + w - PAD, y + 13, Theme.muted());
        for (int i = 0; i < TABS.size(); i++)
            SettingsScreen.button(g, font, x + PAD + i * 84, y + 32, 80, TABS.get(i), i == tab || SettingsScreen.over(mx, my, x + PAD + i * 84, y + 32, 80, 16));
        SettingsScreen.button(g, font, x + w - PAD - 64, y + 32, 64, sure ? "Really?" : "Clear all", SettingsScreen.over(mx, my, x + w - PAD - 64, y + 32, 64, 16));

        List<Songs.Entry> songs = songs();
        int lt = y + HEADER, at = Math.round(scroll.glide(Math.min(target, maxScroll()), Theme.GLIDE_MS));
        if (songs.isEmpty()) Draw.textCentered(g, font, "Nothing yet. A song counts after 30 seconds.", x + w / 2, lt + 24, Theme.muted());
        g.enableScissor(x, lt, x + w, lt + listH());
        for (int i = 0; i < songs.size(); i++) {
            int ry = lt + i * ROW - at;
            if (ry + ROW < lt || ry > lt + listH()) continue;
            Songs.Entry e = songs.get(i);
            Draw.text(g, font, String.valueOf(i + 1), x + PAD, ry + 7, Theme.accent());
            String side = e.plays + (e.plays == 1 ? " play" : " plays") + "  \u00b7  " + time(e.ms);
            int room = w - PAD * 2 - 24 - font.width(side) - 14;
            Draw.text(g, font, Draw.fit(font, e.title, room), x + PAD + 24, ry + 2, Theme.text());
            Draw.text(g, font, Draw.fit(font, e.artist, room), x + PAD + 24, ry + 12, Theme.muted());
            Draw.textRight(g, font, side, x + w - PAD - 6, ry + 7, Theme.muted());
        }
        g.disableScissor();
        if (maxScroll() > 0) Draw.scrollbar(g, x + w - 9, lt, listH(), maxScroll(), at, .3f);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y();
        int x = left(), y = top() + 32;
        for (int i = 0; i < TABS.size(); i++)
            if (SettingsScreen.over(mx, my, x + PAD + i * 84, y, 80, 16)) { tab = i; target = 0; scroll.set(0); return true; }
        if (SettingsScreen.over(mx, my, x + w() - PAD - 64, y, 64, 16)) {
            if (sure) Songs.clear();
            sure = !sure;
            return true;
        }
        sure = false;
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        target = Math.max(0, Math.min(maxScroll(), target - (float) dy * 34));
        return true;
    }

    @Override public void onClose() { minecraft.gui.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }
}
