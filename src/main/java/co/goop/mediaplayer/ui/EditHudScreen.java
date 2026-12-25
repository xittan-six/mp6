package co.goop.mediaplayer.ui;

import co.goop.mediaplayer.Config;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.List;

/** Drag to move, scroll to resize, right click to put back. */
public final class EditHudScreen extends Screen {
    private final Screen parent;
    private String dragging;
    private double grabX, grabY;

    public EditHudScreen(Screen parent) {
        super(Component.literal("Move MP6"));
        this.parent = parent;
    }

    private List<String> shown() { return HudLayout.used(); }

    private String at(double mx, double my) {
        String hit = null;
        for (String id : shown()) {
            int[] b = HudLayout.bounds(id, font, true);
            if (mx >= b[0] && mx < b[0] + b[2] && my >= b[1] && my < b[1] + b[3]) hit = id;
        }
        return hit;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float delta) {
        g.fill(0, 0, width, height, 0x70000000);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
        super.extractRenderState(g, mx, my, delta);
        String hot = dragging != null ? dragging : at(mx, my);
        for (String id : shown()) {
            HudLayout.draw(id, g, font, true);
            int[] b = HudLayout.bounds(id, font, true);
            Draw.roundedRing(g, b[0] - 2, b[1] - 2, b[2] + 4, b[3] + 4, Theme.RADIUS,
                    Draw.alpha(Theme.accent(), id.equals(hot) ? 1f : .35f));
            if (id.equals(hot)) {
                String s = HudLayout.label(id) + "  " + Math.round(HudLayout.scale(id) * 100) + "%";
                int ty = b[1] >= 14 ? b[1] - 13 : b[1] + b[3] + 5;
                int tx = Math.max(2, Math.min(width - font.width(s) - 2, b[0]));
                Draw.text(g, font, s, tx, ty, Theme.accent());
            }
        }
        String help = "Drag to move  \u00b7  Scroll to resize  \u00b7  Right click to reset  \u00b7  Esc when done";
        int w = font.width(help) + 16;
        Draw.box(g, (width - w) / 2, height - 24, w, 18, Theme.RADIUS_SM, Draw.alpha(Theme.bg(), .9f), Theme.border());
        Draw.textCentered(g, font, help, width / 2, height - 19, Theme.text());
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        String id = at(event.x(), event.y());
        if (id == null) return super.mouseClicked(event, doubleClick);
        if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) { HudLayout.reset(id); return true; }
        int[] b = HudLayout.bounds(id, font, true);
        dragging = id;
        grabX = event.x() - b[0];
        grabY = event.y() - b[1];
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (dragging == null) return super.mouseDragged(event, dx, dy);
        int[] b = HudLayout.bounds(dragging, font, true);
        HudLayout.place(dragging, (float) ((event.x() - grabX) / Math.max(1, width - b[2])),
                (float) ((event.y() - grabY) / Math.max(1, height - b[3])));
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        dragging = null;
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        String id = at(mx, my);
        if (id != null) HudLayout.setScale(id, HudLayout.scale(id) + (float) Math.signum(dy) * .05f);
        return true;
    }

    @Override public void onClose() { minecraft.gui.setScreen(parent); }
    @Override public void removed() { Config.save(); }
    @Override public boolean isPauseScreen() { return false; }
}