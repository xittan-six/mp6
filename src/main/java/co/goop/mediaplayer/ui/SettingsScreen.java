package co.goop.mediaplayer.ui;

import co.goop.mediaplayer.Config;
import co.goop.mediaplayer.Keys;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;

/** Every setting in one scrolling list, with its control on the right. */
public final class SettingsScreen extends Screen {
    private static final int HEADER = 56, PAD = 12, CONTROL = 118, PICKER = 46;
    private static final int CHIP_H = 18, CHIP_COLS = 3;

    /** A setting laid out: where it is in the list, its wrapped description, its animation. */
    private static final class Row {
        final Setting setting;
        final Anim knob = new Anim(), hover = new Anim();
        List<String> text = List.of();
        int y, h;
        Row(Setting setting) { this.setting = setting; }
    }

    private final Screen parent;
    private final List<Row> rows = new ArrayList<>();
    private final Anim scroll = new Anim(0f);
    private float target;
    private int content;
    /** The slider being dragged, or the colour whose bar (0 hue, 1 saturation, 2 brightness) is. */
    private Row dragging;
    private int bar;
    private Row picking;
    private float[] hsv = new float[3];
    private boolean draggingScroll;
    private int scrollGrab;
    /** The key waiting for a press. */
    private String binding;

    public SettingsScreen(Screen parent) {
        super(Component.literal("MP6"));
        this.parent = parent;
        fill();
    }

    /** The page last looked at, so the menu opens where it was left. */
    private static String tab = "Player";
    private static final List<String> TABS = List.copyOf(Config.tabs().keySet());

    private void fill() {
        rows.clear();
        for (Setting s : Config.tabs().get(tab)) rows.add(new Row(s));
        picking = null;
        binding = null;
        target = 0;
        scroll.set(0);
    }

    private void open(String name) {
        tab = name;
        fill();
        layout();
    }

    private int tabW() { return (w() - PAD * 2 - (TABS.size() - 1) * 3) / TABS.size(); }
    private int tabX(int i) { return left() + PAD + i * (tabW() + 3); }

    private int w() { return Math.min(440, width - 24); }
    private int h() { return Math.min(420, height - 24); }
    private int left() { return (width - w()) / 2; }
    private int top() { return (height - h()) / 2; }
    private int listTop() { return top() + HEADER; }
    private int listH() { return h() - HEADER - 6; }
    private int maxScroll() { return Math.max(0, content - listH()); }
    private int right() { return left() + w() - PAD - 6; }

    @Override
    protected void init() { layout(); }

    private void layout() {
        int y = 0, textW = right() - left() - PAD - CONTROL - 10;
        for (Row r : rows) {
            r.y = y;
            if (r.setting instanceof Setting.Section) {
                r.h = 24;
            } else {
                r.text = Draw.wrap(font, r.setting.description(), textW, 4);
                r.h = 18 + r.text.size() * 10 + (r == picking ? PICKER : 0) + (themes(r) ? chipsH() : 0);
            }
            y += r.h + 3;
        }
        content = y;
        target = Math.max(0, Math.min(maxScroll(), target));
    }

    private static boolean themes(Row r) { return r.setting.label().equals(Config.THEME); }
    private static int chipsH() { return (Palette.all().size() + CHIP_COLS - 1) / CHIP_COLS * (CHIP_H + 3) + 4; }

    /** {x, y, width} of a theme's chip, for a Theme row whose top is at y. */
    private int[] chip(Row r, int y, int i) {
        int x = left() + PAD, w = (right() - x - (CHIP_COLS - 1) * 4) / CHIP_COLS;
        return new int[]{x + i % CHIP_COLS * (w + 4), y + r.h - chipsH() + i / CHIP_COLS * (CHIP_H + 3), w};
    }

    /** Each theme in its own colours: its ground, its accent and its name. */
    private void chips(GuiGraphicsExtractor g, Row r, int y, int mx, int my) {
        List<Palette> all = Palette.all();
        for (int i = 0; i < all.size(); i++) {
            Palette p = all.get(i);
            int[] c = chip(r, y, i);
            boolean on = p.name().equals(Theme.palette().name()), hot = over(mx, my, c[0], c[1], c[2], CHIP_H);
            Draw.box(g, c[0], c[1], c[2], CHIP_H, Theme.RADIUS_SM, p.ground(), on || hot ? p.accentColor() : p.line());
            Draw.gradient(g, c[0] + 5, c[1] + 5, 8, 8, 3, p.accentColor(), p.accent2Color(), true);
            Draw.text(g, font, Draw.fit(font, p.name(), c[2] - (on ? 32 : 22)), c[0] + 18, c[1] + 5, p.textColor());
            if (on) Draw.check(g, c[0] + c[2] - 12, c[1] + 5, p.accentColor());
        }
    }

    // -- drawing ---------------------------------------------------------------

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
        Draw.textBold(g, font, "MP6", x + PAD, y + 13, Theme.text());
        button(g, moveX(), y + 9, 92, "Move on screen", over(mx, my, moveX(), y + 9, 92, 16));
        Draw.textCentered(g, font, Config.notice(), x + w / 2, y + 13, Theme.accent());
        for (int i = 0; i < TABS.size(); i++) {
            boolean here = TABS.get(i).equals(tab), hot = over(mx, my, tabX(i), y + 32, tabW(), 16);
            if (here || hot) Draw.roundedRect(g, tabX(i), y + 32, tabW(), 16, Theme.RADIUS_SM, here ? Theme.accentSoft() : Theme.raised());
            Draw.textCentered(g, font, TABS.get(i), tabX(i) + tabW() / 2, y + 36, here ? Theme.accent() : hot ? Theme.text() : Theme.muted());
        }
        Draw.rect(g, x + PAD, y + HEADER - 4, w - PAD * 2, 1, Draw.alpha(Theme.line(), .6f));

        int at = Math.round(scroll.glide(target, Theme.GLIDE_MS));
        g.enableScissor(x, listTop(), x + w, listTop() + listH());
        boolean inList = my >= listTop() && my < listTop() + listH();
        for (Row r : rows) {
            int ry = listTop() + r.y - at;
            if (ry + r.h < listTop() || ry > listTop() + listH()) continue;
            boolean hot = inList && mx >= x + 6 && mx < right() + 4 && my >= ry && my < ry + r.h;
            row(g, r, ry, mx, my, r.hover.to(hot ? 1f : 0f, Theme.EASE_FAST));
        }
        g.disableScissor();
        if (maxScroll() > 0) Draw.scrollbar(g, x + w - 9, listTop(), listH(), maxScroll(), at, draggingScroll ? 1f : .3f);
    }

    private int moveX() { return left() + w() - PAD - 92; }

    private void row(GuiGraphicsExtractor g, Row r, int y, int mx, int my, float hover) {
        int x = left() + PAD, right = right();
        if (r.setting instanceof Setting.Section) {
            Draw.textBold(g, font, r.setting.label(), x, y + 11, Theme.accent());
            return;
        }
        if (hover > .01f) Draw.roundedRect(g, x - 6, y, right - x + 10, r.h, Theme.RADIUS_SM, Draw.alpha(Theme.hover(), .55f * hover));
        Draw.text(g, font, r.setting.label(), x, y + 5, Theme.text());
        for (int i = 0; i < r.text.size(); i++) Draw.text(g, font, r.text.get(i), x, y + 16 + i * 10, Theme.muted());
        int cy = y + 5;
        switch (r.setting) {
            case Setting.Toggle t -> Draw.toggle(g, right - Draw.TOGGLE_W, cy, r.knob.to(t.get().getAsBoolean() ? 1f : 0f, Theme.EASE_FAST), hover);
            case Setting.Slider s -> {
                Draw.textRight(g, font, s.display(), right, cy, Theme.text());
                slider(g, right - CONTROL, cy + 14, CONTROL, (float) s.fraction());
            }
            case Setting.Choice c when themes(r) -> chips(g, r, y, mx, my);
            case Setting.Choice c -> button(g, right - CONTROL, cy - 2, CONTROL, c.get().get(), over(mx, my, right - CONTROL, cy - 2, CONTROL, 16));
            case Setting.Color c -> {
                int v = c.get().getAsInt();
                Draw.textRight(g, font, v == Setting.Color.CHROMA ? "Chroma" : Setting.Color.hex(v), right - 22, cy, Theme.text());
                Draw.box(g, right - 16, cy - 2, 16, 12, 3, Setting.Color.live(v), Theme.border());
                if (r == picking) picker(g, x, y + r.h - PICKER, right - x);
            }
            case Setting.Action a -> button(g, right - 70, cy - 2, 70, a.button(), over(mx, my, right - 70, cy - 2, 70, 16));
            case Setting.KeyAction k -> {
                boolean waiting = k.id().equals(binding);
                button(g, right - CONTROL, cy - 2, 60, waiting ? "Press..." : Keys.name(k.id()), waiting || over(mx, my, right - CONTROL, cy - 2, 60, 16));
                button(g, right - 54, cy - 2, 54, k.button(), over(mx, my, right - 54, cy - 2, 54, 16));
            }
            default -> { }
        }
    }

    private void button(GuiGraphicsExtractor g, int x, int y, int w, String text, boolean hot) { button(g, font, x, y, w, text, hot); }

    static void button(GuiGraphicsExtractor g, net.minecraft.client.gui.Font font, int x, int y, int w, String text, boolean hot) {
        Draw.box(g, x, y, w, 16, Theme.RADIUS_SM, hot ? Theme.hover() : Theme.raised(), hot ? Theme.accent() : Theme.border());
        Draw.textCentered(g, font, Draw.fit(font, text, w - 6), x + w / 2, y + 4, Theme.text());
    }

    private void slider(GuiGraphicsExtractor g, int x, int y, int w, float f) {
        Draw.roundedRect(g, x, y, w, 4, 2, Theme.input());
        Draw.accentFill(g, x, y, Math.max(4, Math.round(w * f)), 4, 2, 1f);
        Draw.roundedRect(g, x + Math.round((w - 8) * f), y - 2, 8, 8, 4, Theme.text());
    }

    /** Hue, saturation and brightness bars, and a button for chroma. */
    private void picker(GuiGraphicsExtractor g, int x, int y, int w) {
        int bw = w - 70;
        for (int i = 0; i < 6; i++) {
            int a = x + bw * i / 6, b = x + bw * (i + 1) / 6;
            Draw.gradient(g, a, y + 2, b - a, 8, 0, hue(i / 6f), hue((i + 1) / 6f), false);
        }
        Draw.gradient(g, x, y + 16, bw, 8, 0, rgb(hsv[0], 0, hsv[2]), rgb(hsv[0], 1, hsv[2]), false);
        Draw.gradient(g, x, y + 30, bw, 8, 0, 0xFF000000, rgb(hsv[0], hsv[1], 1), false);
        for (int i = 0; i < 3; i++) Draw.box(g, x + Math.round((bw - 4) * hsv[i]), y + i * 14, 4, 12, 1, 0xFFFFFFFF, 0xFF000000);
        button(g, x + w - 60, y + 11, 60, "Chroma", false);
    }

    private static int hue(float h) { return rgb(h, 1, 1); }
    private static int rgb(float h, float s, float v) { return 0xFF000000 | Mth.hsvToRgb(Math.min(h, .9999f), s, v) & 0xFFFFFF; }

    static boolean over(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    // -- input -----------------------------------------------------------------

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y();
        if (binding != null) {
            Keys.bind(binding, InputConstants.Type.MOUSE.getOrCreate(event.button()));
            binding = null;
            return true;
        }
        boolean back = event.button() == InputConstants.MOUSE_BUTTON_RIGHT;
        if (!back && event.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;
        if (over(mx, my, moveX(), top() + 9, 92, 16)) { minecraft.gui.setScreen(new EditHudScreen(this)); return true; }
        for (int i = 0; i < TABS.size(); i++) if (over(mx, my, tabX(i), top() + 32, tabW(), 16)) { open(TABS.get(i)); return true; }
        if (my < listTop() || my >= listTop() + listH()) return super.mouseClicked(event, doubleClick);
        int at = Math.round(scroll.value());
        if (maxScroll() > 0 && over(mx, my, left() + w() - 12, listTop(), 12, listH())) {
            int thumb = Draw.scrollbar(null, 0, listTop(), listH(), maxScroll(), at, 0);
            int size = Draw.scrollThumb(listH(), maxScroll());
            scrollGrab = my >= thumb && my < thumb + size ? (int) my - thumb : size / 2;
            draggingScroll = true;
            dragScroll(my);
            return true;
        }
        for (Row r : rows) {
            int y = listTop() + r.y - at;
            if (over(mx, my, left() + 6, y, right() - left() - 2, r.h)) return press(r, y, mx, my, back);
        }
        return super.mouseClicked(event, doubleClick);
    }

    private boolean press(Row r, int y, double mx, double my, boolean back) {
        int x = left() + PAD, right = right(), cy = y + 5;
        switch (r.setting) {
            case Setting.Toggle t -> t.set().accept(!t.get().getAsBoolean());
            case Setting.Slider s -> {
                if (mx < right - CONTROL - 4) return false;
                dragging = r;
                drag(mx);
            }
            case Setting.Choice c when themes(r) -> {
                for (int i = 0; i < Palette.all().size(); i++) {
                    int[] b = chip(r, y, i);
                    if (over(mx, my, b[0], b[1], b[2], CHIP_H)) c.set().accept(Palette.all().get(i).name());
                }
            }
            case Setting.Choice c -> { if (mx >= right - CONTROL) c.next(back ? -1 : 1); }
            case Setting.Color c -> {
                int py = y + r.h - PICKER, w = right - x;
                if (r == picking && my >= py) {
                    if (over(mx, my, x + w - 60, py + 11, 60, 16)) {
                        c.set().accept(c.get().getAsInt() == Setting.Color.CHROMA ? rgb(hsv[0], hsv[1], hsv[2]) : Setting.Color.CHROMA);
                    } else if (mx < x + w - 66) {
                        dragging = r;
                        bar = Math.max(0, Math.min(2, (int) (my - py) / 14));
                        drag(mx);
                    }
                    return true;
                }
                picking = r == picking ? null : r;
                int v = Setting.Color.live(c.get().getAsInt());
                hsv = java.awt.Color.RGBtoHSB(v >> 16 & 255, v >> 8 & 255, v & 255, null);
                layout();
            }
            case Setting.Action a -> { if (mx >= right - 70) a.run().run(); }
            case Setting.KeyAction k -> {
                if (over(mx, my, right - CONTROL, cy - 2, 60, 16)) binding = k.id();
                else if (mx >= right - 54) k.run().run();
            }
            default -> { return false; }
        }
        return true;
    }

    private void drag(double mx) {
        int right = right(), x = left() + PAD;
        if (dragging.setting instanceof Setting.Slider s) {
            double f = Math.max(0, Math.min(1, (mx - (right - CONTROL) - 4) / (CONTROL - 8)));
            s.set().accept(s.clamp(s.min() + f * (s.max() - s.min())));
        } else if (dragging.setting instanceof Setting.Color c) {
            hsv[bar] = (float) Math.max(0, Math.min(1, (mx - x) / (right - x - 70)));
            c.set().accept(rgb(hsv[0], hsv[1], hsv[2]));
        }
    }

    private void dragScroll(double my) {
        target = Draw.scrollFromThumb(listTop(), listH(), maxScroll(), (int) my, scrollGrab);
        scroll.set(target);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (draggingScroll) { dragScroll(event.y()); return true; }
        if (dragging == null) return super.mouseDragged(event, dx, dy);
        drag(event.x());
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        dragging = null;
        draggingScroll = false;
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        target = Math.max(0, Math.min(maxScroll(), target - (float) dy * 34));
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (binding == null) return super.keyPressed(event);
        // Escape takes the key off.
        Keys.bind(binding, event.isEscape() ? InputConstants.UNKNOWN : InputConstants.getKey(event));
        binding = null;
        return true;
    }

    @Override public void onClose() { minecraft.gui.setScreen(parent); }
    @Override public void removed() { Config.save(); }
    @Override public boolean isPauseScreen() { return false; }
}