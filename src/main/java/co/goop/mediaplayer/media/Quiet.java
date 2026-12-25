package co.goop.mediaplayer.media;

import co.goop.mediaplayer.ui.Setting;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ChatType;

import java.util.List;
import java.util.regex.Pattern;

/** Turns the music down for a moment when something needs your ears, then back up. */
final class Quiet {
    private Quiet() { }

    static boolean lowHealth, messages;
    private static double hearts = 3, volume = 30, seconds = 4;
    private static long until;
    private static int sent = 100;
    private static final Pattern WHISPER = Pattern.compile("(?i)^(?:from .{1,60}?: |\\S+ whispers to you: )");

    static List<Setting> settings() {
        return List.of(
                new Setting.Section("Quieter when it matters"),
                new Setting.Toggle("Quieter on low health", "Turns your music down while you are low on health.", () -> lowHealth, v -> lowHealth = v),
                new Setting.Slider("Low health", "Counts as low at this many hearts or fewer.", .5, 10, .5, () -> hearts, v -> hearts = v, " hearts"),
                new Setting.Toggle("Quieter on messages", "Turns your music down for a moment when someone messages you or says your name.",
                        () -> messages, v -> messages = v),
                new Setting.Slider("Message quiet time", "How long the music stays down after a message.", 1, 15, 1, () -> seconds, v -> seconds = v, "s"),
                new Setting.Slider("Quiet volume", "How loud the music stays while it is turned down.", 0, 90, 5, () -> volume, v -> volume = v, "%"));
    }

    static void init() {
        ClientReceiveMessageEvents.CHAT.register((message, signed, sender, type, at) -> {
            Minecraft mc = Minecraft.getInstance();
            if (sender != null && mc.player != null && sender.id().equals(mc.player.getUUID())) return;
            if (type.chatType().is(ChatType.MSG_COMMAND_INCOMING) || says(message.getString(), mc.getUser().getName())) heard();
        });
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay && forYou(message.getString(), Minecraft.getInstance().getUser().getName())) heard();
        });
    }

    private static void heard() {
        if (messages) until = System.currentTimeMillis() + (long) (seconds * 1000);
    }

    private static boolean says(String text, String name) {
        return Pattern.compile("(?i)(?<!\\w)" + Pattern.quote(name) + "(?!\\w)").matcher(text).find();
    }

    /** Many servers send chat as plain system text: a whisper, or "someone: ... your name ...". */
    static boolean forYou(String raw, String name) {
        String s = raw.replaceAll("\u00a7.", "").trim();
        if (WHISPER.matcher(s).find()) return true;
        int colon = s.indexOf(": ");
        return colon > 0 && !says(s.substring(0, colon), name) && says(s.substring(colon), name);
    }

    static void tick(Minecraft mc) {
        boolean low = lowHealth && mc.player != null && mc.player.getHealth() > 0 && mc.player.getHealth() <= hearts * 2;
        boolean quiet = MediaPlayer.enabled() && (low || messages && System.currentTimeMillis() < until);
        int want = quiet ? (int) volume : 100;
        if (want == sent) return;
        sent = want;
        MediaSource.command("duck " + want);
    }

    /** A fresh reader starts at full volume, so it has to be told again. */
    static void restarted() { sent = 100; }
}
