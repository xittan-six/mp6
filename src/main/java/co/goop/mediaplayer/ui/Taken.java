package co.goop.mediaplayer.ui;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.resources.Identifier;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Which parts of the screen the game's own HUD is using right now.
 *
 * Nothing here works out where the player list or the scoreboard should be: it watches what each
 * one really draws and keeps the box around it, so it stays right for any server's header, any
 * number of players and any mod that restyles them.
 */
public final class Taken {
    private Taken() { }

    /**
     * BASE: the crosshair, and what is always along the bottom or close to it. PANEL: comes and stays a while. BRIEF: up for a
     * moment, over whatever is there. OPEN_CHAT: only while typing.
     */
    public enum Kind { BASE, PANEL, BRIEF, OPEN_CHAT }

    /** x1 and y1 are just past the box. */
    public record Box(Kind kind, int x0, int y0, int x1, int y1) {
        public boolean hits(int x, int y, int w, int h) { return x < x1 && x + w > x0 && y < y1 && y + h > y0; }
    }

    private record Seen(Box box, long frame) { }

    private static final Map<String, Seen> SEEN = new HashMap<>();
    private static long frame;
    private static String watching;
    private static int x0, y0, x1, y1;

    public static void init() {
        HudElementRegistry.addFirst(Identifier.fromNamespaceAndPath("mediaplayer", "frame"), (g, delta) -> frame++);
        for (Identifier id : List.of(VanillaHudElements.CROSSHAIR, VanillaHudElements.HOTBAR, VanillaHudElements.SPECTATOR_MENU, VanillaHudElements.ARMOR_BAR,
                VanillaHudElements.HEALTH_BAR, VanillaHudElements.FOOD_BAR, VanillaHudElements.AIR_BAR, VanillaHudElements.MOUNT_HEALTH,
                VanillaHudElements.INFO_BAR, VanillaHudElements.EXPERIENCE_LEVEL, VanillaHudElements.INFO_BAR_FOREGROUND,
                VanillaHudElements.HELD_ITEM_TOOLTIP, VanillaHudElements.SPECTATOR_TOOLTIP, VanillaHudElements.OVERLAY_MESSAGE)) watch(id, Kind.BASE);
        for (Identifier id : List.of(VanillaHudElements.SCOREBOARD, VanillaHudElements.BOSS_BAR, VanillaHudElements.MOB_EFFECTS,
                VanillaHudElements.DEMO_TIMER)) watch(id, Kind.PANEL);
        for (Identifier id : List.of(VanillaHudElements.PLAYER_LIST, VanillaHudElements.TITLE_AND_SUBTITLE)) watch(id, Kind.BRIEF);
        // Chat, toasts, subtitles and F3 can draw outside the HUD's own pass: the mixins watch those.
    }

    private static void watch(Identifier id, Kind kind) {
        String name = id.toString();
        HudElementRegistry.replaceElement(id, was -> (g, delta) -> {
            begin(name);
            try { was.extractRenderState(g, delta); } finally { end(kind); }
        });
    }

    public static void begin(String name) {
        watching = name;
        SEEN.remove(name);
        x0 = y0 = Integer.MAX_VALUE;
        x1 = y1 = Integer.MIN_VALUE;
    }

    /** Something was drawn: part of whatever is being watched. */
    public static void drew(ScreenRectangle r) {
        if (watching == null || r == null || r.width() <= 0 || r.height() <= 0) return;
        x0 = Math.min(x0, r.left());
        y0 = Math.min(y0, r.top());
        x1 = Math.max(x1, r.right());
        y1 = Math.max(y1, r.bottom());
    }

    public static void end(Kind kind) {
        if (watching != null && x1 > x0) SEEN.put(watching, new Seen(new Box(kind, x0, y0, x1, y1), frame));
        watching = null;
    }

    /** Toasts slide in from the right: the box is where they come to rest, so nothing has to dodge them twice. */
    public static void endToasts(int screenWidth) {
        if (x1 > x0) x0 = Math.min(x0, screenWidth - (x1 - x0));
        end(Kind.PANEL);
    }

    /** What is up now. Things drawn after the HUD are a frame old here, which is as new as they can be. */
    public static List<Box> boxes() {
        SEEN.values().removeIf(s -> s.frame < frame - 1);
        return SEEN.values().stream().map(Seen::box).toList();
    }
}
