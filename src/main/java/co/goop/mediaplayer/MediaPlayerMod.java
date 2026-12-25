package co.goop.mediaplayer;

import co.goop.mediaplayer.media.MediaPlayer;
import co.goop.mediaplayer.ui.HistoryScreen;
import co.goop.mediaplayer.ui.MyTheme;
import co.goop.mediaplayer.ui.SettingsScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

public final class MediaPlayerMod implements ClientModInitializer {
    private static boolean open;

    /** Opened on the next tick: a command runs while chat is still closing itself. */
    static void openMenu() { open = true; }

    @Override
    public void onInitializeClient() {
        MediaPlayer.init();
        Keys.init();
        Config.load();
        Updater.start();
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            Keys.tick();
            MyTheme.tick();
            Updater.tick(mc);
            if (open) {
                open = false;
                mc.gui.setScreen(new SettingsScreen(null));
            } else if (MediaPlayer.takeHistory()) {
                mc.gui.setScreen(new HistoryScreen(mc.gui.screen()));
            }
        });
        // /mediaplayer was the command before the mod was called MP6.
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> {
            for (String name : new String[]{"mp6", "mediaplayer"})
                dispatcher.register(ClientCommands.literal(name).executes(c -> { openMenu(); return 1; }));
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> Config.save());
    }
}